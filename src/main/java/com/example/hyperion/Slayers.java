package com.example.hyperion;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Runs slayer quests: counting kills, spawning the boss, and rewards. */
public final class Slayers {
    private static final int[] KILLS = {5, 8, 12, 16};
    private static final int[] HITS = {5, 7, 10, 12};
    private static final int SPAWN_DELAY = 40;        // 2 seconds
    private static final int TIME_LIMIT = 20 * 180;   // 3 minutes
    private static final float RARE_CHANCE = 0.01f;

    private static final class Quest {
        final SlayerType type;
        final int tier;
        int kills;
        int spawnTimer = -1;
        int timeLeft;
        int hits;
        ServerLevel level;
        Vec3 spawnAt;
        Mob boss;

        Quest(SlayerType type, int tier) {
            this.type = type;
            this.tier = tier;
        }
    }

    // Quests are not saved: leaving the game fails the quest
    private static final Map<UUID, Quest> QUESTS = new HashMap<>();
    private static boolean reapplyingDamage;

    public static boolean active(UUID player) {
        return QUESTS.containsKey(player);
    }

    public static void start(ServerPlayer player, SlayerType type, int tier) {
        if (QUESTS.containsKey(player.getUUID()) || tier > SlayerData.beaten(player, type) + 1) return;
        QUESTS.put(player.getUUID(), new Quest(type, tier));
        player.sendSystemMessage(Component.literal("Slayer quest started: kill " + KILLS[tier - 1] + " "
                + type.title + " mobs").withStyle(ChatFormatting.GOLD));
    }

    public static void cancel(ServerPlayer player) {
        Quest quest = QUESTS.remove(player.getUUID());
        if (quest != null && quest.boss != null) quest.boss.discard();
    }

    public static void initialize() {
        ServerLivingEntityEvents.AFTER_DEATH.register(Slayers::onDeath);
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(Slayers::allowDamage);
        ServerTickEvents.END_SERVER_TICK.register(Slayers::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            QUESTS.values().forEach(quest -> {
                if (quest.boss != null) quest.boss.discard();
            });
            QUESTS.clear();
        });
    }

    private static Map.Entry<UUID, Quest> questOfBoss(Entity entity) {
        for (var entry : QUESTS.entrySet()) {
            if (entry.getValue().boss == entity) return entry;
        }
        return null;
    }

    private static void onDeath(LivingEntity dead, DamageSource source) {
        if (!(dead.level() instanceof ServerLevel level)) return;

        var owner = questOfBoss(dead);
        if (owner != null) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner.getKey());
            QUESTS.remove(owner.getKey());
            if (player != null) reward(level, player, owner.getValue(), dead);
            return;
        }

        if (dead instanceof ServerPlayer player && QUESTS.containsKey(player.getUUID())) {
            fail(player, "you died");
            return;
        }

        if (!(source.getEntity() instanceof ServerPlayer player)) return;
        Quest quest = QUESTS.get(player.getUUID());
        if (quest == null || quest.kills >= KILLS[quest.tier - 1]) return;
        String mob = BuiltInRegistries.ENTITY_TYPE.getKey(dead.getType()).getPath();
        if (!quest.type.countedMobs.contains(mob)) return;

        quest.kills++;
        player.sendOverlayMessage(Component.literal(quest.type.title + " quest: " + quest.kills + "/"
                + KILLS[quest.tier - 1]));
        if (quest.kills == KILLS[quest.tier - 1]) {
            quest.level = level;
            quest.spawnAt = dead.position();
            quest.spawnTimer = SPAWN_DELAY;
            burst(level, quest.spawnAt);
        }
    }

    private static void burst(ServerLevel level, Vec3 pos) {
        level.sendParticles(ParticleTypes.EXPLOSION, pos.x, pos.y + 1, pos.z, 6, 0.6, 0.6, 0.6, 0);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y + 1, pos.z, 80, 0.3, 0.6, 0.3, 0.15);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.WITHER_SHOOT, SoundSource.HOSTILE, 1.0f, 0.5f);
    }

    private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
        if (source.is(DamageTypes.GENERIC_KILL)) return true;

        // Bosses only take damage from players, so sun, water and falls don't matter
        var owner = questOfBoss(victim);
        if (owner != null) {
            if (!(source.getEntity() instanceof ServerPlayer player)) return false;
            Quest quest = owner.getValue();
            if (quest.hits > 0) {
                quest.hits--;
                player.sendOverlayMessage(Component.literal(quest.hits == 0 ? "Hit shield broken!"
                        : "Hit shield: " + quest.hits + " hits left"));
                return false;
            }
            return true;
        }

        // Give boss attacks, arrows and fireballs included, the damage listed for the tier
        Entity attacker = source.getEntity();
        if (!reapplyingDamage && attacker != null && victim instanceof ServerPlayer
                && victim.level() instanceof ServerLevel level) {
            var boss = questOfBoss(attacker);
            if (boss != null) {
                Quest quest = boss.getValue();
                reapplyingDamage = true;
                victim.hurtServer(level, level.damageSources().mobAttack(quest.boss),
                        quest.type.damage[quest.tier - 1] * 2);
                reapplyingDamage = false;
                return false;
            }
        }
        return true;
    }

    private static void spawn(Quest quest, ServerPlayer player) {
        Entity entity = BuiltInRegistries.ENTITY_TYPE
                .getValue(Identifier.fromNamespaceAndPath("minecraft", quest.type.entity))
                .create(quest.level, EntitySpawnReason.MOB_SUMMONED);
        if (!(entity instanceof Mob mob)) {
            fail(player, "the boss could not spawn");
            return;
        }
        float health = quest.type.hearts[quest.tier - 1] * 2;
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        mob.setHealth(health);
        mob.setPos(quest.spawnAt.x, quest.spawnAt.y, quest.spawnAt.z);
        mob.setBaby(false);
        mob.setPersistenceRequired();
        mob.setCustomName(Component.literal(quest.type.title + " Boss " + "I II III IV".split(" ")[quest.tier - 1])
                .withStyle(ChatFormatting.RED));
        mob.setCustomNameVisible(true);
        if (quest.type == SlayerType.SKELETON) mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        if (quest.type == SlayerType.ENDERMAN) quest.hits = HITS[quest.tier - 1];
        quest.boss = mob;
        quest.timeLeft = TIME_LIMIT;
        quest.level.addFreshEntity(mob);
        mob.setTarget(player);
    }

    private static void tick(MinecraftServer server) {
        for (UUID id : QUESTS.keySet().toArray(new UUID[0])) {
            Quest quest = QUESTS.get(id);
            if (quest == null) continue;
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                if (quest.boss != null) quest.boss.discard();
                QUESTS.remove(id);
                continue;
            }
            if (quest.spawnAt == null) continue;
            if (player.level() != quest.level) {
                fail(player, "you left the dimension");
            } else if (quest.spawnTimer > 0) {
                if (--quest.spawnTimer == 0) spawn(quest, player);
            } else if (quest.boss != null) {
                tickBoss(quest, player);
            }
        }
    }

    private static void tickBoss(Quest quest, ServerPlayer player) {
        Mob boss = quest.boss;
        if (boss.isRemoved()) {
            fail(player, "the boss was lost");
            return;
        }
        if (--quest.timeLeft <= 0) {
            fail(player, "time ran out");
            return;
        }
        boss.setTarget(player);
        // Endermen blink to the player every 5 seconds; other bosses only if left far behind
        boolean blink = quest.type == SlayerType.ENDERMAN && quest.timeLeft % 100 == 0;
        if (blink || boss.distanceToSqr(player) > 24 * 24) {
            boss.teleportTo(player.getX() + 1.5, player.getY(), player.getZ() + 1.5);
        }
        if (quest.timeLeft % 20 == 0) {
            int seconds = quest.timeLeft / 20;
            player.sendOverlayMessage(Component.literal(quest.type.title + " Boss: " + (seconds / 60) + ":"
                    + String.format("%02d", seconds % 60) + " left"));
        }
    }

    private static void fail(ServerPlayer player, String reason) {
        cancel(player);
        player.sendSystemMessage(Component.literal("Slayer quest failed: " + reason).withStyle(ChatFormatting.RED));
    }

    private static void reward(ServerLevel level, ServerPlayer player, Quest quest, LivingEntity boss) {
        for (String entry : quest.type.drops[quest.tier - 1]) {
            String[] parts = entry.split(":");
            String namespace = parts.length == 3 ? parts[0] : "minecraft";
            drop(level, boss, namespace, parts[parts.length - 2], Integer.parseInt(parts[parts.length - 1]));
        }
        // The loot pools will be added later. Only the Tier 4 rare drop exists so far
        if (quest.tier == 4 && level.getRandom().nextFloat() < RARE_CHANCE) {
            drop(level, boss, HyperionMod.MOD_ID, quest.type.rareDrop, 1);
            player.sendSystemMessage(Component.literal("RARE DROP!").withStyle(ChatFormatting.GOLD));
        }
        SlayerData.recordKill(player, quest.type, quest.tier);
        player.sendSystemMessage(Component.literal("Slayer quest complete! +" + SlayerData.TIER_XP[quest.tier - 1]
                + " " + quest.type.title + " XP. " + SlayerData.progress(SlayerData.xp(player, quest.type)))
                .withStyle(ChatFormatting.GREEN));
    }

    private static void drop(ServerLevel level, Entity at, String namespace, String name, int count) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(
                Identifier.fromNamespaceAndPath(namespace, name)), count);
        level.addFreshEntity(new ItemEntity(level, at.getX(), at.getY() + 0.5, at.getZ(), stack));
    }
}

package com.example.hyperion;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/** A chest screen used as buttons. Nothing in it can be taken out. */
public class SlayerMenu extends ChestMenu {
    private final Container icons;
    private SlayerType type;       // null on the front page
    private boolean lootPage;

    public SlayerMenu(int id, Inventory inventory) {
        this(id, inventory, new SimpleContainer(27));
    }

    private SlayerMenu(int id, Inventory inventory, Container icons) {
        super(MenuType.GENERIC_9x3, id, inventory, icons, 3);
        this.icons = icons;
        draw(inventory.player);
    }

    private static ItemStack icon(String item, String name, ChatFormatting color, String... lines) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(item)));
        stack.set(DataComponents.CUSTOM_NAME,
                Component.literal(name).withStyle(style -> style.withColor(color).withItalic(false)));
        List<Component> lore = new ArrayList<>();
        for (String line : lines) {
            lore.add(Component.literal(line)
                    .withStyle(style -> style.withColor(ChatFormatting.GRAY).withItalic(false)));
        }
        stack.set(DataComponents.LORE, new ItemLore(lore));
        return stack;
    }

    private void draw(Player player) {
        icons.clearContent();
        if (type == null) {
            for (SlayerType each : SlayerType.values()) {
                int xp = SlayerData.xp(player, each);
                icons.setItem(11 + each.ordinal(), icon(each.icon, each.title + " Slayer", ChatFormatting.GOLD,
                        "Level " + SlayerData.level(xp), SlayerData.progress(xp), "Click to open"));
            }
            if (Slayers.active(player.getUUID())) {
                icons.setItem(22, icon("barrier", "Cancel current quest", ChatFormatting.RED));
            }
            return;
        }
        icons.setItem(18, icon("arrow", "Back", ChatFormatting.WHITE));
        if (lootPage) {
            for (int tier = 1; tier <= 4; tier++) {
                List<String> lines = new ArrayList<>();
                for (String entry : type.drops[tier - 1]) {
                    String[] parts = entry.split(":");
                    lines.add(parts[parts.length - 1] + "x " + parts[parts.length - 2].replace('_', ' '));
                }
                if (tier == 4) lines.add("1%: " + type.rareDrop.replace('_', ' '));
                lines.add("Loot pool: coming later");
                icons.setItem(10 + tier * 1, icon(type.icon, "Tier " + tier + " loot", ChatFormatting.AQUA,
                        lines.toArray(new String[0])));
            }
            return;
        }
        int beaten = SlayerData.beaten(player, type);
        int xp = SlayerData.xp(player, type);
        icons.setItem(4, icon(type.icon, type.title + " Slayer " + SlayerData.level(xp), ChatFormatting.GOLD,
                SlayerData.progress(xp)));
        for (int tier = 1; tier <= 4; tier++) {
            boolean open = tier <= beaten + 1;
            icons.setItem(10 + tier, icon(open ? "lime_dye" : "gray_dye", "Tier " + tier,
                    open ? ChatFormatting.GREEN : ChatFormatting.RED,
                    type.hearts[tier - 1] + " hearts, " + type.damage[tier - 1] + " damage",
                    "Reward: " + SlayerData.TIER_XP[tier - 1] + " slayer XP",
                    open ? "Click to start" : "Beat Tier " + (tier - 1) + " first"));
        }
        icons.setItem(26, icon("chest", "Loot pool", ChatFormatting.AQUA));
    }

    @Override
    public void clicked(int slot, int button, ContainerInput input, Player player) {
        if (player instanceof ServerPlayer server && slot >= 0 && slot < 27 && !icons.getItem(slot).isEmpty()) {
            if (type == null) {
                if (slot >= 11 && slot <= 15) type = SlayerType.values()[slot - 11];
                else if (slot == 22) Slayers.cancel(server);
            } else if (slot == 18) {
                if (lootPage) lootPage = false;
                else type = null;
            } else if (!lootPage && slot == 26) {
                lootPage = true;
            } else if (!lootPage && slot >= 11 && slot <= 14) {
                Slayers.start(server, type, slot - 10);
                if (Slayers.active(server.getUUID())) {
                    server.closeContainer();
                    return;
                }
            }
            draw(player);
        }
        // Undo anything the client predicted
        sendAllDataToRemote();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }
}

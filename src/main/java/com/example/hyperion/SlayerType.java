package com.example.hyperion;

/** The five slayers. Health and damage are in hearts, one entry per tier. */
public enum SlayerType {
    ZOMBIE("Zombie", "zombie", "zombie_head", new int[] {30, 45, 65, 90}, new float[] {3, 4.5f, 5, 6.5f},
            "wretched_brain", new String[][] {{"rotten_flesh:5"}, {"rotten_flesh:10"}, {"rotten_flesh:20"},
                    {"hyperion:enchanted_rotten_flesh:1"}}, "zombie", "husk", "drowned", "zombie_villager"),
    SPIDER("Spider", "spider", "spider_eye", new int[] {25, 40, 55, 75}, new float[] {3.5f, 5, 5.5f, 7},
            "primordial_eye", new String[][] {{"string:5"}, {"string:10", "spider_eye:3"},
                    {"string:20", "spider_eye:6"}, {"string:30", "spider_eye:10"}}, "spider", "cave_spider"),
    SKELETON("Skeleton", "skeleton", "skeleton_skull", new int[] {25, 40, 50, 75}, new float[] {2.5f, 3, 5, 6},
            "everbone_marrow", new String[][] {{"bone:5"}, {"bone:10"}, {"bone:20"},
                    {"hyperion:enchanted_bone:1"}}, "skeleton", "stray", "bogged", "parched"),
    ENDERMAN("Enderman", "enderman", "ender_pearl", new int[] {35, 50, 75, 100}, new float[] {2, 2.5f, 4, 5.5f},
            "alien_core", new String[][] {{"ender_pearl:5"}, {"ender_pearl:10"}, {"ender_pearl:20"},
                    {"hyperion:enchanted_ender_pearl:1"}}, "enderman"),
    BLAZE("Blaze", "blaze", "blaze_powder", new int[] {30, 55, 70, 90}, new float[] {2.5f, 3.5f, 5, 8},
            "the_inferno", new String[][] {{"blaze_rod:5"}, {"blaze_rod:10"}, {"blaze_rod:20"},
                    {"hyperion:enchanted_blaze_rod:1"}}, "blaze");

    public final String title;
    public final String entity;
    public final String icon;
    public final int[] hearts;
    public final float[] damage;
    public final String rareDrop;
    public final String[][] drops;
    public final java.util.List<String> countedMobs;

    SlayerType(String title, String entity, String icon, int[] hearts, float[] damage, String rareDrop,
               String[][] drops, String... countedMobs) {
        this.title = title;
        this.entity = entity;
        this.icon = icon;
        this.hearts = hearts;
        this.damage = damage;
        this.rareDrop = rareDrop;
        this.drops = drops;
        this.countedMobs = java.util.List.of(countedMobs);
    }
}

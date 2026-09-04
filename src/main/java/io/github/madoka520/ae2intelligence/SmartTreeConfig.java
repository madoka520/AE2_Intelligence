package io.github.madoka520.ae2intelligence;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

/**
 * 模组配置（config/ae2intelligence-common.toml）。
 * <p>
 * 玩家可手动编辑；游戏内智能树的 Shift+右键模组屏蔽也会写入此处（单一数据源）。
 * 预设屏蔽了主流"变体生成器"模组——它们为同一方块生成海量装饰变体，
 * 会严重污染合成树（如凿子一个方块几十种变体）。
 */
public final class SmartTreeConfig {

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    /** 预设：变体生成器模组 */
    private static final List<String> DEFAULT_BANNED_MODS = List.of(
            "chisel",     // 凿子：经典装饰变体模组
            "chipped"     // Chipped：每个方块 40+ 变体
    );

    public static final ModConfigSpec.ConfigValue<List<? extends String>> BANNED_MODS = BUILDER
            .comment("Banned mods: items from these mods (namespace) will never be used",
                    "in recipe trees, neither as intermediates nor as recipe inputs.",
                    "Preset with common decorative-variant generator mods; edit freely.",
                    "In-game: shift + right-click a tree node adds the mod here.")
            .defineListAllowEmpty("bannedMods", DEFAULT_BANNED_MODS,
                    () -> "", o -> o instanceof String s && s.matches("[a-z0-9_-]+"));

    /** AE2 装饰性赛特斯石英变体（切制/雕纹/砖纹/柱状/光滑及其台阶楼梯墙） */
    private static final List<String> DEFAULT_BANNED_ITEMS = List.of(
            "ae2:cut_quartz_block",
            "ae2:chiseled_quartz_block",
            "ae2:smooth_quartz_block",
            "ae2:quartz_bricks",
            "ae2:quartz_pillar",
            "ae2:cut_quartz_slab",
            "ae2:cut_quartz_stairs",
            "ae2:cut_quartz_wall",
            "ae2:chiseled_quartz_slab",
            "ae2:chiseled_quartz_stairs",
            "ae2:chiseled_quartz_wall",
            "ae2:quartz_brick_slab",
            "ae2:quartz_brick_stairs",
            "ae2:quartz_brick_wall",
            "ae2:quartz_pillar_slab",
            "ae2:quartz_pillar_stairs",
            "ae2:quartz_pillar_wall",
            "ae2:smooth_quartz_slab",
            "ae2:smooth_quartz_stairs",
            "ae2:smooth_quartz_wall"
    );

    public static final ModConfigSpec.ConfigValue<List<? extends String>> BANNED_ITEMS = BUILDER
            .comment("Banned items (full id like 'ae2:chiseled_quartz_block'):",
                    "treated like the per-terminal blacklist, but global.",
                    "Preset with AE2 decorative quartz variants; edit freely.")
            .defineListAllowEmpty("bannedItems", DEFAULT_BANNED_ITEMS,
                    () -> "", o -> o instanceof String s && s.contains(":"));

    public static final ModConfigSpec.BooleanValue ALLOW_TAG_SUBSTITUTION = BUILDER
            .comment("Allow ore-dictionary/tag substitution by default when encoding patterns:",
                    "ingredients defined by tags (e.g. any planks) accept any matching item.",
                    "Tree rows show such ingredients as 任意<物品>.")
            .define("allowTagSubstitution", true);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private SmartTreeConfig() {
    }

    /** 运行时切换模组屏蔽并保存配置 */
    public static void toggleBannedMod(String modId) {
        java.util.List<String> current = new java.util.ArrayList<>(BANNED_MODS.get());
        if (current.contains(modId)) {
            current.remove(modId);
        } else {
            current.add(modId);
        }
        BANNED_MODS.set(current);
        SPEC.save();
    }

    /** 运行时切换物品屏蔽并保存配置 */
    public static void toggleBannedItem(String itemId) {
        java.util.List<String> current = new java.util.ArrayList<>(BANNED_ITEMS.get());
        if (current.contains(itemId)) {
            current.remove(itemId);
        } else {
            current.add(itemId);
        }
        BANNED_ITEMS.set(current);
        SPEC.save();
    }

    /** 全局屏蔽物品集合（配置） */
    public static java.util.Set<String> bannedItemSet() {
        return new java.util.HashSet<>(BANNED_ITEMS.get());
    }

    /** 全局屏蔽模组集合（配置） */
    public static java.util.Set<String> bannedModSet() {
        return new java.util.HashSet<>(BANNED_MODS.get());
    }
}

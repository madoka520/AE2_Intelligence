package io.github.madoka520.ae2intelligence.config;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
                    "Preset with common decorative-variant generator mods; edit freely.")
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
                    "Tree rows show the vanilla member of such tags as the representative.")
            .define("allowTagSubstitution", true);

    /**
     * 杂物存储元件的默认数量阈值：物品的网络总量低于阈值视为"杂物"（新类型自动收入、
     * IO 端口搬入搬出的判定线）。新元件未显式设置阈值时取此默认，手持右键可逐个调整。
     */
    public static final ModConfigSpec.IntValue MISC_CELL_DEFAULT_THRESHOLD = BUILDER
            .comment("Default quantity threshold for the misc storage cell:",
                    "items whose network-wide total is below this count as 'misc'",
                    "(auto-captured when new to the network; moved in/out via the ME IO Port).",
                    "Per-cell adjustable by right-clicking the cell item.")
            .defineInRange("miscCellDefaultThreshold", 1000, 1, 1_000_000_000);

    /**
     * 收割类别黑名单：命中 id（前缀匹配）或本地化标题（包含匹配）的查看器类别整类跳过——
     * 用于"从任务获取"这类任务奖励伪配方（任务模组的 EMI/JEI 集成把任务奖励登记成
     * "配方"，会被收割进合成树成假分支；2026-09-14 生产环境实锤）。大小写不敏感。
     */
    public static final ModConfigSpec.ConfigValue<List<? extends String>> HARVEST_CATEGORY_BLACKLIST = BUILDER
            .comment("Harvest category blacklist: viewer categories matching any entry (id prefix OR localized title contains, case-insensitive) are skipped entirely, e.g. quest-reward pseudo recipes.")
            .defineListAllowEmpty("harvestCategoryBlacklist",
                    java.util.List.of("ftbquests", "heracles", "betterquesting", "quest", "任务"),
                    o -> o instanceof String);

    /**
     * 合成树的自动展开层数（TREE_SPEC S-58 未加载节点）：换目标后，目标往下这么多层自动算出来
     * （一层 = 一个物品/材料节点连同它的配方行）；更深的节点先显示成"未加载"（橙色），左键再
     * 加载。这不是上限——只是"先看这么多"，节点/行预算耗尽的节点同样是未加载、同样可加载。
     * 上限 8 层 = 引擎的深度硬上限（物品层每级占 2 深度），再大没有意义
     */
    public static final ModConfigSpec.IntValue AUTO_EXPAND_LAYERS = BUILDER
            .comment("Crafting tree auto-expand layers (unloaded nodes, S-58):",
                    "after the target changes, this many layers below it are resolved up front",
                    "(one layer = an item/material node together with its recipe rows);",
                    "deeper nodes show as 'unloaded' and load on left-click.",
                    "Not a cap: nodes that hit the node/row budget are 'unloaded' too and load the same way.")
            .defineInRange("autoExpandLayers", 3, 1, 8);

    public static final ModConfigSpec SPEC = BUILDER.build();

    /** 工具类只放静态成员，禁止实例化 */
    private SmartTreeConfig() {
    }

    /** 列表配置转集合（屏蔽判定的成员查询用） */
    private static Set<String> toSet(ModConfigSpec.ConfigValue<List<? extends String>> list) {
        return new HashSet<>(list.get());
    }

    /** 全局屏蔽物品集合（配置） */
    public static Set<String> bannedItemSet() {
        return toSet(BANNED_ITEMS);
    }

    /** 全局屏蔽模组集合（配置） */
    public static Set<String> bannedModSet() {
        return toSet(BANNED_MODS);
    }
}

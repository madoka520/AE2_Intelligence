package io.github.madoka520.ae2intelligence.client.gui.tree.records;

import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.crafting.TreeData;

/**
 * 树节点种类：判定顺序与状态色的单一权威。
 * 判定在 {@link io.github.madoka520.ae2intelligence.client.gui.tree.TreeEntries} 组装时完成（行数据 + 选择记忆 + 子行结构），
 * 结果随 {@link SmartNodeData#kind()} 供绘制取色与悬停提示共用同一份。
 */
public enum NodeKind {
    /** 截断：金 */
    TRUNCATED(UiStyle::truncated),
    /** 黑名单：深红（树上不会出现，仅语义完整） */
    BLACKLISTED(UiStyle::blacklisted),
    /** 网络已有样板：绿 */
    PATTERN(UiStyle::pattern),
    /** 环（上层已出现）：蓝 */
    CYCLE(UiStyle::cycle),
    /** 函数引用（同类型物品折叠，子树在首次出现处的定义框展开）：品红 */
    FUNCTION(UiStyle::function),
    /** 展开更多配方（S-52 分页：分支超上限时挂载，左键再放 5 条）：深青 */
    EXPAND(UiStyle::line),
    /** 未加载节点（S-58：自动深度/预算到线，子树没算，左键加载）：橙——与"无配方"的灰分开 */
    UNLOADED(UiStyle::unloaded),
    /** 配方/方式节点（机器行）：蓝灰 */
    MACHINE(UiStyle::machine),
    /** 已锁定配方：紫（主题色） */
    LOCKED(UiStyle::flux),
    /** 多配方 hub：黄 */
    HUB(UiStyle::hub),
    /** 普通配方物品：青 */
    RECIPE(UiStyle::recipe),
    /** 原料：灰 */
    RAW(UiStyle::raw);

    /** 该种类的状态色取值（节点方框底/描边，与屏幕图例共用同一色板）。存的是取值方法
     *  而不是色值：枚举常量在类加载期构造，存色值会把当时那一套配色主题焊死 */
    private final java.util.function.IntSupplier color;

    NodeKind(java.util.function.IntSupplier color) {
        this.color = color;
    }

    /** 该种类当前配色主题下的状态色（每次绘制现取，随全息/仿 AE 主题切换） */
    public int color() {
        return this.color.getAsInt();
    }

    /**
     * 判定节点种类（顺序即优先级：截断 > 黑名单 > 样板 > 环 > 函数引用 > 展开节点 >
     * 未加载 > 机器 > 锁定 > hub > 配方/原料）。
     *
     * @param selectionLocked 本行物品/材料已锁定配方（选择记忆命中，组装时判定）
     * @param hasChildren     本行是否有子行（DFS 序下一行深度 +1 即有子行 → 多配方展开中 = hub）
     */
    public static NodeKind of(TreeData.Row e, boolean selectionLocked, boolean hasChildren) {
        if (e.truncated()) {
            return TRUNCATED;
        }
        if (e.blacklisted()) {
            return BLACKLISTED;
        }
        if (e.patternCovered()) {
            return PATTERN;
        }
        if (e.cycle()) {
            return CYCLE;
        }
        if ("r".equals(e.fn())) {
            return FUNCTION;
        }
        if ("x".equals(e.fn())) {
            return EXPAND;
        }
        if ("f".equals(e.fn())) {
            return UNLOADED;
        }
        if (!e.label().isEmpty() && e.recipeId() != null) {
            return MACHINE;
        }
        if (selectionLocked) {
            return LOCKED;
        }
        if (e.recipeId() == null && hasChildren) {
            return HUB;
        }
        return e.recipeId() != null ? RECIPE : RAW;
    }
}

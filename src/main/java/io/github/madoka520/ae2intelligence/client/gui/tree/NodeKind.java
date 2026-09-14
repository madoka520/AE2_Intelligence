package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.crafting.TreeData;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData;

/**
 * 树节点种类：判定顺序与状态色的单一权威。
 * 判定在 {@link TreeEntries} 组装时完成（行数据 + 选择记忆 + 子行结构），
 * 结果随 {@link SmartNodeData#kind()} 供绘制取色与悬停提示共用同一份。
 */
public enum NodeKind {
    /** 截断：金 */
    TRUNCATED(UiStyle.TRUNCATED),
    /** 黑名单：深红（树上不会出现，仅语义完整） */
    BLACKLISTED(UiStyle.BLACKLISTED),
    /** 网络已有样板：绿 */
    PATTERN(UiStyle.PATTERN),
    /** 环（上层已出现）：蓝 */
    CYCLE(UiStyle.CYCLE),
    /** 函数引用（同类型物品折叠，子树在首次出现处的定义框展开）：品红 */
    FUNCTION(UiStyle.FUNCTION),
    /** 展开更多配方（S-52 分页：分支超上限时挂载，左键再放 5 条）：深青 */
    EXPAND(UiStyle.LINE),
    /** 配方/方式节点（机器行）：蓝灰 */
    MACHINE(UiStyle.MACHINE),
    /** 已锁定配方：紫（主题色） */
    LOCKED(UiStyle.FLUIX),
    /** 多配方 hub：黄 */
    HUB(UiStyle.HUB),
    /** 普通配方物品：青 */
    RECIPE(UiStyle.RECIPE),
    /** 原料：灰 */
    RAW(UiStyle.RAW);

    /** 该种类的状态色（节点方框底/描边，与屏幕图例共用同一色板） */
    final int color;

    NodeKind(int color) {
        this.color = color;
    }

    /**
     * 判定节点种类（顺序即优先级：截断 > 黑名单 > 样板 > 环 > 机器 > 锁定 > hub > 配方/原料）。
     *
     * @param selectionLocked 本行物品/材料已锁定配方（选择记忆命中，组装时判定）
     * @param hasChildren     本行是否有子行（DFS 序下一行深度 +1 即有子行 → 多配方展开中 = hub）
     */
    static NodeKind of(TreeData.Row e, boolean selectionLocked, boolean hasChildren) {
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

package io.github.madoka520.ae2intelligence.client.gui;

/**
 * 树节点种类（从 TreeGraphComponent 抽出）：判定顺序与状态色的单一权威。
 * 此前取色链与提示链各算一遍、顺序还略有出入；现在绘制取色
 * （{@code drawNode}）与悬停状态行（{@link NodeTooltip}）共用这一份判定。
 */
enum NodeKind {
    /** 截断：金 */
    TRUNCATED(UiStyle.TRUNCATED),
    /** 黑名单：深红（树上不会出现，仅语义完整） */
    BLACKLISTED(UiStyle.BLACKLISTED),
    /** 网络已有样板：绿 */
    PATTERN(UiStyle.PATTERN),
    /** 环（上层已出现）：蓝 */
    CYCLE(UiStyle.CYCLE),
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

    /** 判定节点种类（顺序即优先级：截断 > 黑名单 > 样板 > 环 > 机器 > 锁定 > hub > 配方/原料） */
    static NodeKind of(Node node) {
        var e = node.entry;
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
        if (!e.label().isEmpty() && e.recipeId() != null) {
            return MACHINE;
        }
        if (e.selectionLocked()) {
            return LOCKED;
        }
        if (e.recipeId() == null && !node.children.isEmpty()) {
            return HUB;
        }
        return e.recipeId() != null ? RECIPE : RAW;
    }
}

package io.github.madoka520.ae2intelligence.client.gui;

/**
 * 界面视觉常量（单一权威）：主题色板、树节点状态色、连线/悬停色。
 * 此前这些值散落在 TreeGraphComponent 的取色表、SmartTreeScreen 的图例、
 * BlacklistPanel/按钮样式等处各写一遍，改主题要满文件追。
 */
public final class UiStyle {

    /** 工具类只放静态成员，禁止实例化 */
    private UiStyle() {
    }

    // ---------- 主题色板 ----------

    /** 主题紫（福鲁伊克斯色）：已锁定配方 / 已选用机器 / 标题强调 */
    public static final int FLUIX = 0xFFE2A3E3;
    /** 面板底色（半透明深蓝黑） */
    public static final int PANEL_BG = 0xCC0C101A;
    /** 面板/按钮描边紫（比主题紫亮一档，用于边框） */
    public static final int PANEL_BORDER = 0xFFB48CFF;
    /** 弹窗内容底色（比面板更不透明） */
    public static final int POPUP_BG = 0xF00C0E14;
    /** 全屏遮罩 */
    public static final int OVERLAY_DIM = 0x90000000;
    /** 弱化文字 */
    public static final int DIM_TEXT = 0x9E9E9E;

    // ---------- 树：连线与悬停 ----------

    /** 连线颜色（灰蓝） */
    public static final int LINE = 0xFF6B6A77;
    /** 节点/机器槽悬停高亮（半透明紫） */
    public static final int HOVER_TINT = 0x405A479E;
    /** 状态色半透明底的 alpha 前缀 */
    public static final int STATUS_ALPHA = 0x30000000;

    // ---------- 树：节点状态色（取色表与图例共用；EMI 风格低饱和，弱化描边存在感） ----------

    /** 原料（无配方）：灰 */
    public static final int RAW = 0xFF9A9A9A;
    /** 普通配方物品：青 */
    public static final int RECIPE = 0xFF5FBFC9;
    /** 配方/方式节点（机器行）：蓝灰 */
    public static final int MACHINE = 0xFF9BB0C9;
    /** 多配方 hub：黄 */
    public static final int HUB = 0xFFE3C46A;
    /** 截断：金 */
    public static final int TRUNCATED = 0xFFD9B26E;
    /** 网络已有样板：绿 */
    public static final int PATTERN = 0xFF66C489;
    /** 环（上层已出现）：蓝 */
    public static final int CYCLE = 0xFF8282D9;
    /** 黑名单：深红（树上不会出现，仅语义完整） */
    public static final int BLACKLISTED = 0xFFAA0000;

    // ---------- 交互 ----------

    /** 双击判定窗口（毫秒）：同节点连点间隔小于此值视为双击 */
    public static final long DOUBLE_CLICK_MS = 400;
    /** 水流体的展示数量（1 桶 = 1000mB，与 AE2 样板的流体标记一致） */
    public static final int WATER_MB = 1000;
}

package io.github.madoka520.ae2intelligence.client.ui;

/**
 * 界面视觉常量（单一权威）：主题色板、树节点状态色、连线/悬停色。
 * 此前这些值散落在树组件的取色表、SmartTreeScreen 的图例、
 * BlacklistPanel/按钮样式等处各写一遍，改主题要满文件追。
 */
public final class UiStyle {

    /** 工具类只放静态成员，禁止实例化 */
    private UiStyle() {
    }

    // ---------- 主题色板 ----------

    // ---------- 主题层（全息青，2026-09-13 科幻化改版；节点状态色是信息层不动） ----------

    /** 主题青（全息主色）：已锁定配方 / 已选用机器 / 标题强调 */
    public static final int FLUIX = 0xFF00E5D0;
    /** 面板底色（深空近实底——半透明底在全息风里可读性差） */
    public static final int PANEL_BG = 0xF00A0E14;
    /** 面板/按钮描边（青暗常态；悬停发光由组件双层描边模拟） */
    public static final int PANEL_BORDER = 0xFF0E7A72;
    /** 弹窗内容底色 */
    public static final int POPUP_BG = 0xF00A0E14;
    /** 全屏遮罩 */
    public static final int OVERLAY_DIM = 0x90000000;
    /** 屏幕背景纵向渐变（上/下——三个终端屏幕共用，2026-09-18 从三处重复字面量收敛） */
    public static final int SCREEN_BG_TOP = 0x900A0A14;
    public static final int SCREEN_BG_BOTTOM = 0xB80A0A14;
    /** 弱化文字（青灰） */
    public static final int DIM_TEXT = 0xFF8A9BA8;

    // ---------- 树：连线与悬停 ----------

    /** 连线颜色（青暗，低亮度不与内容争抢） */
    public static final int LINE = 0xFF1B6E68;
    /** 加载指示连线（中青）：加载动画是瞬时焦点元素，连线比树连线(LINE)亮一档、仍弱于主色 */
    public static final int LOADING_LINE = 0xFF2E9C93;
    /** 节点/机器槽悬停高亮（半透明青） */
    public static final int HOVER_TINT = 0x4000E5D0;
    /** 状态色半透明底的 alpha 前缀 */
    public static final int STATUS_ALPHA = 0x30000000;
    /** 未选分支机器行的遮罩（面板底色近六成不透明：盖住行内图标——照常展开看得见
     *  有哪些机器，但不可交互；点击遮罩任意位置=选用该分支，TREE_SPEC S-43） */
    public static final int OPTION_MASK = 0x960A0E14;

    // ---------- 树：节点状态色（取色表与图例共用；EMI 风格低饱和，弱化描边存在感） ----------

    /** 原料（无配方）：灰 */
    public static final int RAW = 0xFF9A9A9A;
    /** 普通配方物品：青 */
    public static final int RECIPE = 0xFF5FBFC9;
    /** 配方/方式节点（机器行）：蓝灰 */
    public static final int MACHINE = 0xFF9BB0C9;
    /** 多配方 hub：黄 */
    public static final int HUB = 0xFFE3C46A;
    /** 多配方书签竖条（2026-10-18 定稿）：琥珀——与各状态色并行可辨，不占 HUB 黄 */
    public static final int MULTI_RECIPE_MARK = 0xFFF0A83C;
    /** 截断：金 */
    public static final int TRUNCATED = 0xFFD9B26E;
    /** 网络已有样板：绿 */
    public static final int PATTERN = 0xFF66C489;
    /** 环（上层已出现）：蓝 */
    public static final int CYCLE = 0xFF8282D9;
    /** 黑名单：深红（树上不会出现，仅语义完整） */
    public static final int BLACKLISTED = 0xFFAA0000;
    /** 函数引用（同类型物品折叠为函数，指向首次出现处的定义框）：品红 */
    public static final int FUNCTION = 0xFFE058C8;

    // ---------- 交互 ----------

    // 注：双击判定窗口（400ms）在通用树组件 TreeGraph.DOUBLE_CLICK_MS（输入机制归组件）
}

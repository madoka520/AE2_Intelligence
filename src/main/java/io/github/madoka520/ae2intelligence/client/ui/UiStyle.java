package io.github.madoka520.ae2intelligence.client.ui;

import io.github.madoka520.ae2intelligence.ClientConfig;

/**
 * 界面视觉常量（单一权威）：主题色板、树节点状态色、连线/悬停色。
 * 此前这些值散落在树组件的取色表、SmartTreeScreen 的图例、
 * BlacklistPanel/按钮样式等处各写一遍，改主题要满文件追。
 * <p>
 * <b>两套色板</b>：默认 = 全息青（深色底，2026-09-13 科幻化改版）；客户端配置
 * {@code aeStyleBackground} 打开后换成白色仿 AE 风格——色值直接取 AE2 终端的调色板
 * （底色 #CBCCD4 / 文字 #413F54 / 弱化 #878FA5 / 选中 #ACE9FF，来自 AE2 的
 * palette.json 与 terminal.png，不自创颜色）。
 * <p>
 * 取色全部是<b>实时求值</b>的方法而不是常量：配置一变下一帧就换色。任何地方
 * NEVER 把取色结果缓存成 static final（枚举构造参数、静态 Style 之类会在类加载期
 * 把当时那一套色板焊死）。
 */
public final class UiStyle {

    /** 工具类只放静态成员，禁止实例化 */
    private UiStyle() {
    }

    /** 是否使用白色仿 AE 风格色板（读客户端配置；配置未加载 = 否） */
    public static boolean aeStyle() {
        return ClientConfig.aeStyleBackground();
    }

    // ---------- 主题层（节点状态色是信息层，只按明暗换深浅档、不换语义） ----------

    /** 主色/强调色：已锁定配方 / 已选用机器 / 标题强调 / 悬停描边 */
    public static int flux() {
        return aeStyle() ? 0xFF413F54 : 0xFF00E5D0;
    }

    /** 面板底色（全息 = 深空近实底——半透明底在全息风里可读性差） */
    public static int panelBg() {
        return aeStyle() ? 0xFFCBCCD4 : 0xF00A0E14;
    }

    /** 面板/按钮描边（悬停发光由组件双层描边模拟） */
    public static int panelBorder() {
        return aeStyle() ? 0xFF9A9FB4 : 0xFF0E7A72;
    }

    /** 弹窗内容底色 */
    public static int popupBg() {
        return aeStyle() ? 0xFFCBCCD4 : 0xF00A0E14;
    }

    /** 全屏遮罩 */
    public static int overlayDim() {
        return 0x90000000;
    }

    /** 屏幕背景纵向渐变（上/下——终端屏幕共用；仿 AE = 原版容器屏同款暗化） */
    public static int screenBgTop() {
        return aeStyle() ? 0xC0101010 : 0x900A0A14;
    }

    public static int screenBgBottom() {
        return aeStyle() ? 0xD0101010 : 0xB80A0A14;
    }

    /** 正文文字色（全息 = 白；仿 AE = AE2 的 DEFAULT_TEXT_COLOR）——面板内文字、数量角标 */
    public static int text() {
        return aeStyle() ? 0xFF413F54 : 0xFFFFFFFF;
    }

    /** 弱化文字（全息 = 青灰；仿 AE = AE2 的 MUTED_TEXT_COLOR） */
    public static int dimText() {
        return aeStyle() ? 0xFF878FA5 : 0xFF8A9BA8;
    }

    /** 物品格悬停高亮（全息 = 半透明白；仿 AE = AE2 选中色） */
    public static int slotHoverTint() {
        return aeStyle() ? 0x60ACE9FF : 0x40FFFFFF;
    }

    // ---------- 树：连线与悬停 ----------

    /** 连线颜色（低亮度不与内容争抢） */
    public static int line() {
        return aeStyle() ? 0xFF8A90A6 : 0xFF1B6E68;
    }

    /** 加载指示连线：比树连线(line)亮/深一档、仍弱于主色 */
    public static int loadingLine() {
        return aeStyle() ? 0xFF5F6680 : 0xFF2E9C93;
    }

    /** 节点/机器槽悬停高亮 */
    public static int hoverTint() {
        return aeStyle() ? 0x40ACE9FF : 0x4000E5D0;
    }

    /** 状态色半透明底的 alpha 前缀 */
    public static int statusAlpha() {
        return 0x30000000;
    }

    // ---------- 树：节点状态色（取色表与图例共用；仿 AE 用同色相的深色档，白底上才看得清） ----------

    /** 原料（无配方）：灰 */
    public static int raw() {
        return aeStyle() ? 0xFF6E6E6E : 0xFF9A9A9A;
    }

    /** 普通配方物品：青 */
    public static int recipe() {
        return aeStyle() ? 0xFF2E8A93 : 0xFF5FBFC9;
    }

    /** 配方/方式节点（机器行）：蓝灰 */
    public static int machine() {
        return aeStyle() ? 0xFF5C7799 : 0xFF9BB0C9;
    }

    /** 多配方 hub：黄 */
    public static int hub() {
        return aeStyle() ? 0xFFB08A10 : 0xFFE3C46A;
    }

    /** 多配方取景刻线：琥珀——与各状态色并行可辨，不占 HUB 黄 */
    public static int multiRecipeMark() {
        return aeStyle() ? 0xFFC97A12 : 0xFFF0A83C;
    }

    /** 截断：金 */
    public static int truncated() {
        return aeStyle() ? 0xFFA87A2A : 0xFFD9B26E;
    }

    /** 网络已有样板：绿 */
    public static int pattern() {
        return aeStyle() ? 0xFF2F9457 : 0xFF66C489;
    }

    /** 环（上层已出现）：蓝 */
    public static int cycle() {
        return aeStyle() ? 0xFF5A5AC2 : 0xFF8282D9;
    }

    /** 黑名单：深红（树上不会出现，仅语义完整） */
    public static int blacklisted() {
        return 0xFFAA0000;
    }

    /** 函数引用（同类型物品折叠为函数，指向首次出现处的定义框）：品红 */
    public static int function() {
        return aeStyle() ? 0xFFB5329C : 0xFFE058C8;
    }

    // ---------- 交互 ----------

    // 注：双击判定窗口（400ms）在通用树组件 TreeGraph.DOUBLE_CLICK_MS（输入机制归组件）
}

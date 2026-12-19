package io.github.madoka520.ae2intelligence.client.ui;

import io.github.madoka520.ae2intelligence.ClientConfig;

/**
 * 界面视觉常量（单一权威）：主题色板、树节点状态色、连线/悬停色。
 * 此前这些值散落在树组件的取色表、SmartTreeScreen 的图例、
 * BlacklistPanel/按钮样式等处各写一遍，改主题要满文件追。
 * <p>
 * <b>一套主题 = 一份不可变的色板对象</b>（{@link Palette}）：默认 = 全息青（深色底，
 * 2026-09-13 科幻化改版，{@link #HOLO}）；客户端配置 {@code aeStyleBackground} 打开 =
 * 白色仿 AE 风格（{@link #AE_STYLE}，色值直接取 AE2 终端的调色板：底色 #CBCCD4 /
 * 文字 #413F54 / 弱化 #878FA5 / 选中 #ACE9FF，来自 AE2 的 palette.json 与
 * terminal.png，不自创颜色）。
 * <p>
 * 对外的取色方法（{@link #flux()} 等）全部<b>实时</b>从当前色板取——配置一变下一帧就
 * 换色；方法名就是颜色名，调用方不感知主题。<b>随主题变的颜色只许住在色板里</b>：
 * 组件 NEVER 自己写 {@code aeStyle() ? A : B} 的分叉或塞色值字面量（同一个值在几个
 * 文件里各写一遍，改主题必漏）——record 的字段表就是一套主题必须交齐的颜色清单，
 * 新增主题少写任何一个字段都编译不过。NEVER 把取色结果缓存成 static final
 * （枚举构造参数、静态 Style 之类会在类加载期把当时那一套色板焊死）。
 */
public final class UiStyle {

    /**
     * 一套配色的全部颜色（不可变）。按用途分三组，免得几十个同类型的 int 挨个位置
     * 传参传串行：{@link Chrome} 底色/文字/树线、{@link Node} 节点状态色、
     * {@link Widget} 自绘控件的自有色。{@code holoDecor} = 这套主题画不画全息网格装饰
     * （风格属性也归色板管——新增主题时同样被编译器逼着表态）。
     */
    public record Palette(Chrome chrome, Node node, Widget widget, boolean holoDecor) {
    }

    /** 底色/文字/树线：面板、弹窗、屏幕背景、正文与弱化文字、槽位悬停、树连线 */
    public record Chrome(
            int flux,
            int panelBg,
            int panelBorder,
            int popupBg,
            int screenBgTop,
            int screenBgBottom,
            int text,
            int dimText,
            int slotHoverTint,
            int line,
            int loadingLine,
            int hoverTint) {
    }

    /** 节点状态色（取色表与图例共用；是信息层——换主题只换同色相的深浅档，不换语义） */
    public record Node(
            int raw,
            int recipe,
            int machine,
            int hub,
            int multiRecipeMark,
            int truncated,
            int pattern,
            int cycle,
            int blacklisted,
            int function,
            /** 样板管理总览的节点悬停高亮（与合成树的 hoverTint 不同值） */
            int patternHoverTint) {
    }

    /** 自绘控件的自有色——只收随主题变的那些；两套主题通用的中性色留在各控件自己那里 */
    public record Widget(
            /** 加载指示的彗尾体色与头点色（RGB，透明度由控件另叠） */
            int loadingTrail,
            int loadingHead,
            /** 滚动条轨道 */
            int scrollTrack,
            /** 检查卡参数标注的三档文字：暗标签 / 亮值 / 次级值 */
            int inspectorLabel,
            int inspectorValue,
            int inspectorValueMuted) {
    }

    /** 全息青（默认主题）：深色底，带全息网格装饰 */
    public static final Palette HOLO = new Palette(
            new Chrome(
                    0xFF00E5D0,   // flux
                    0xF00A0E14,   // panelBg
                    0xFF0E7A72,   // panelBorder
                    0xF00A0E14,   // popupBg
                    0x900A0A14,   // screenBgTop
                    0xB80A0A14,   // screenBgBottom
                    0xFFFFFFFF,   // text
                    0xFF8A9BA8,   // dimText
                    0x40FFFFFF,   // slotHoverTint
                    0xFF1B6E68,   // line
                    0xFF2E9C93,   // loadingLine
                    0x4000E5D0),  // hoverTint
            new Node(
                    0xFF9A9A9A,   // raw
                    0xFF5FBFC9,   // recipe
                    0xFF9BB0C9,   // machine
                    0xFFE3C46A,   // hub
                    0xFFF0A83C,   // multiRecipeMark
                    0xFFD9B26E,   // truncated
                    0xFF66C489,   // pattern
                    0xFF8282D9,   // cycle
                    0xFFAA0000,   // blacklisted
                    0xFFE058C8,   // function
                    0x30FFFFFF),  // patternHoverTint
            new Widget(
                    0x00E5D0,     // loadingTrail
                    0xBFFFF6,     // loadingHead
                    0x50FFFFFF,   // scrollTrack
                    0xFF5F7480,   // inspectorLabel
                    0xFFF2F8FA,   // inspectorValue
                    0xFF9FB4BE),  // inspectorValueMuted
            true);                // holoDecor

    /** 白色仿 AE 风格：色值取 AE2 终端调色板，节点状态色取同色相的深色档；AE2 终端是素底，不画网格 */
    public static final Palette AE_STYLE = new Palette(
            new Chrome(
                    0xFF413F54,   // flux
                    0xFFCBCCD4,   // panelBg
                    0xFF9A9FB4,   // panelBorder
                    0xFFCBCCD4,   // popupBg
                    0xC0101010,   // screenBgTop
                    0xD0101010,   // screenBgBottom
                    0xFF413F54,   // text
                    0xFF878FA5,   // dimText
                    0x60ACE9FF,   // slotHoverTint
                    0xFF8A90A6,   // line
                    0xFF5F6680,   // loadingLine
                    0x40ACE9FF),  // hoverTint
            new Node(
                    0xFF6E6E6E,   // raw
                    0xFF2E8A93,   // recipe
                    0xFF5C7799,   // machine
                    0xFFB08A10,   // hub
                    0xFFC97A12,   // multiRecipeMark
                    0xFFA87A2A,   // truncated
                    0xFF2F9457,   // pattern
                    0xFF5A5AC2,   // cycle
                    0xFFAA0000,   // blacklisted
                    0xFFB5329C,   // function
                    0x60ACE9FF),  // patternHoverTint
            new Widget(
                    0x00413F54,   // loadingTrail
                    0x001E1D2A,   // loadingHead
                    0x50413F54,   // scrollTrack
                    0xFF6F7792,   // inspectorLabel
                    0xFF413F54,   // inspectorValue
                    0xFF5F6A85),  // inspectorValueMuted
            false);               // holoDecor

    /** 工具类只放静态成员，禁止实例化 */
    private UiStyle() {
    }

    /** 当前生效的色板（读客户端配置；配置未加载 = 全息） */
    public static Palette palette() {
        return aeStyle() ? AE_STYLE : HOLO;
    }

    /** 是否使用白色仿 AE 风格（读客户端配置；配置未加载 = 否） */
    public static boolean aeStyle() {
        return ClientConfig.aeStyleBackground();
    }

    // ---------- 以下取色方法名 = 颜色名，实时取自当前色板；新增随主题变的颜色 =
    //            先给 Palette 的对应分组加字段（两套色板都会被编译器逼着交齐）再在这里加取色方法 ----------

    // ---------- Chrome：底色 / 文字 / 树线 ----------

    /** 主色/强调色：已锁定配方 / 已选用机器 / 标题强调 / 悬停描边 */
    public static int flux() {
        return palette().chrome().flux();
    }

    /** 面板底色（全息 = 深空近实底——半透明底在全息风里可读性差） */
    public static int panelBg() {
        return palette().chrome().panelBg();
    }

    /** 面板/按钮描边（悬停发光由组件双层描边模拟） */
    public static int panelBorder() {
        return palette().chrome().panelBorder();
    }

    /** 弹窗内容底色 */
    public static int popupBg() {
        return palette().chrome().popupBg();
    }

    /** 屏幕背景纵向渐变（上/下——终端屏幕共用；仿 AE = 原版容器屏同款暗化） */
    public static int screenBgTop() {
        return palette().chrome().screenBgTop();
    }

    public static int screenBgBottom() {
        return palette().chrome().screenBgBottom();
    }

    /** 正文文字色（全息 = 白；仿 AE = AE2 的 DEFAULT_TEXT_COLOR）——面板内文字、数量角标 */
    public static int text() {
        return palette().chrome().text();
    }

    /** 弱化文字（全息 = 青灰；仿 AE = AE2 的 MUTED_TEXT_COLOR） */
    public static int dimText() {
        return palette().chrome().dimText();
    }

    /** 物品格悬停高亮（全息 = 半透明白；仿 AE = AE2 选中色） */
    public static int slotHoverTint() {
        return palette().chrome().slotHoverTint();
    }

    /** 连线颜色（低亮度不与内容争抢） */
    public static int line() {
        return palette().chrome().line();
    }

    /** 加载指示连线：比树连线(line)亮/深一档、仍弱于主色 */
    public static int loadingLine() {
        return palette().chrome().loadingLine();
    }

    /** 合成树的节点/机器槽悬停高亮 */
    public static int hoverTint() {
        return palette().chrome().hoverTint();
    }

    // ---------- Node：节点状态色 ----------

    /** 原料（无配方）：灰 */
    public static int raw() {
        return palette().node().raw();
    }

    /** 普通配方物品：青 */
    public static int recipe() {
        return palette().node().recipe();
    }

    /** 配方/方式节点（机器行）：蓝灰 */
    public static int machine() {
        return palette().node().machine();
    }

    /** 多配方 hub：黄 */
    public static int hub() {
        return palette().node().hub();
    }

    /** 多配方取景刻线：琥珀——与各状态色并行可辨，不占 HUB 黄 */
    public static int multiRecipeMark() {
        return palette().node().multiRecipeMark();
    }

    /** 截断：金 */
    public static int truncated() {
        return palette().node().truncated();
    }

    /** 网络已有样板：绿 */
    public static int pattern() {
        return palette().node().pattern();
    }

    /** 环（上层已出现）：蓝 */
    public static int cycle() {
        return palette().node().cycle();
    }

    /** 黑名单：深红（树上不会出现，仅语义完整） */
    public static int blacklisted() {
        return palette().node().blacklisted();
    }

    /** 函数引用（同类型物品折叠为函数，指向首次出现处的定义框）：品红 */
    public static int function() {
        return palette().node().function();
    }

    /** 样板管理总览的节点悬停高亮 */
    public static int patternHoverTint() {
        return palette().node().patternHoverTint();
    }

    // ---------- Widget：自绘控件的自有色 ----------

    /** 加载指示的彗尾体色（RGB）：全息 = 主题青；仿 AE = AE2 正文色（浅底上看得清） */
    public static int loadingTrail() {
        return palette().widget().loadingTrail();
    }

    /** 加载指示的头点色（RGB）：全息 = 青白；仿 AE = 近黑 */
    public static int loadingHead() {
        return palette().widget().loadingHead();
    }

    /** 滚动条轨道（全息 = 白 31% 透明；仿 AE = 正文色 31% 透明——浅底上白轨道看不见） */
    public static int scrollTrack() {
        return palette().widget().scrollTrack();
    }

    /** 检查卡参数标注的暗标签（仿 AE 深一档，浅底上才读得出） */
    public static int inspectorLabel() {
        return palette().widget().inspectorLabel();
    }

    /** 检查卡参数值的亮色（全息 = 近白；仿 AE = 正文色） */
    public static int inspectorValue() {
        return palette().widget().inspectorValue();
    }

    /** 检查卡参数值的次级色（灰蓝；仿 AE = 深灰蓝） */
    public static int inspectorValueMuted() {
        return palette().widget().inspectorValueMuted();
    }

    // ---------- 与主题无关的固定值 ----------

    /** 全屏遮罩 */
    public static int overlayDim() {
        return 0x90000000;
    }

    /** 状态色半透明底的 alpha 前缀 */
    public static int statusAlpha() {
        return 0x30000000;
    }

    // ---------- 交互 ----------

    // 注：双击判定窗口（400ms）在通用树组件 TreeGraph.DOUBLE_CLICK_MS（输入机制归组件）
}

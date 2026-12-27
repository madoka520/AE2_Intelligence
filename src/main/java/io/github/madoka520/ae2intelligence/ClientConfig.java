package io.github.madoka520.ae2intelligence;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 客户端界面配置（config/ae2intelligence-client.toml）：只放玩家自己的观感偏好，
 * 游戏内经终端顶部的界面设置弹窗切换（{@code client/gui/UiSettingsPanel}）。
 * 两项<b>默认全关</b>——默认观感 = 原来的深色全息主题 + 方形物品框。
 */
public final class ClientConfig {

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    /** 合成树的物品节点画菱形外框（机器行恒矩形）；关 = 方形框 */
    public static final ForgeConfigSpec.BooleanValue DIAMOND_ITEM_FRAMES = BUILDER
            .comment("Draw item nodes of the crafting tree with a diamond frame",
                    "(machine rows stay rectangular). Off = square frames.")
            .define("diamondItemFrames", false);

    /** 白色仿 AE 风格背景（AE2 终端调色板）取代深色全息主题 */
    public static final ForgeConfigSpec.BooleanValue AE_STYLE_BACKGROUND = BUILDER
            .comment("Use the light AE2-style palette (light grey background, dark text)",
                    "instead of the dark holographic theme.")
            .define("aeStyleBackground", false);

    public static final ForgeConfigSpec SPEC = BUILDER.build();

    /** 工具类只放静态成员，禁止实例化 */
    private ClientConfig() {
    }

    /** 菱形物品框开关（配置未加载时 = 默认值关；绘制路径每帧读，单测环境也安全） */
    public static boolean diamondItemFrames() {
        return read(DIAMOND_ITEM_FRAMES);
    }

    /** 白色仿 AE 风格背景开关（同上） */
    public static boolean aeStyleBackground() {
        return read(AE_STYLE_BACKGROUND);
    }

    /** 写入一个开关并立即落盘（弹窗关闭时调用）；配置未加载 = 无处可写，忽略 */
    public static void set(ForgeConfigSpec.BooleanValue value, boolean on) {
        if (SPEC.isLoaded()) {
            value.set(on);
            SPEC.save();
        }
    }

    private static boolean read(ForgeConfigSpec.BooleanValue value) {
        return SPEC.isLoaded() && value.get();
    }
}

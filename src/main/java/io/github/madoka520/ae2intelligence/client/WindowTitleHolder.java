package io.github.madoka520.ae2intelligence.client;

import io.github.madoka520.ae2intelligence.SmartTreeConfig;
import net.minecraft.client.Minecraft;

/**
 * 自定义窗口标题的单一数据源：{@code MinecraftMixin} 读这里，
 * 客户端 tick 等配置加载完成后写入并触发一次 {@code updateTitle}。
 * <p>
 * 首次 {@code createTitle} 发生在窗口创建期，早于配置加载——
 * 所以不能在 mixin 里直接读配置（未加载抛 IllegalStateException），
 * 必须由 tick 侧等 {@code SPEC.isLoaded()} 后中转。
 */
public final class WindowTitleHolder {

    private static volatile String title;
    private static boolean settled;

    private WindowTitleHolder() {
    }

    /** mixin 读取入口；null/空白 = 不定制，原版标题 */
    public static String get() {
        return title;
    }

    /** 客户端 tick：配置加载完成前跳过；加载后一次性应用（或明确确认不定制） */
    public static void tick(Minecraft minecraft) {
        if (settled || !SmartTreeConfig.SPEC.isLoaded()) {
            return;
        }
        String value = SmartTreeConfig.WINDOW_TITLE.get();
        if (value != null && !value.isBlank()) {
            title = value;
            minecraft.updateTitle();
        }
        settled = true;
    }

    /** 配置热重载：重新结算（值可能已改） */
    public static void onConfigReload() {
        settled = false;
    }
}

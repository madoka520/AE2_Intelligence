package io.github.madoka520.ae2intelligence.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * AE2 StackSizeRenderer 的精确复刻：右下角数量标签。
 * <p>
 * 直接调用 AE2 自带的 {@code StackSizeRenderer.renderSizeLabel}（编译期可用、运行时存在），
 * 保证与 AE2 终端的格子数字像素级一致，包括大字体模式、K/M 缩写格式由调用方处理。
 */
public final class StackSizeRenderer {

    private StackSizeRenderer() {
    }

    /**
     * AE2 同源公式：右下角锚点 + 0.666x 缩放 + 白字/深底阴影。
     * 与 {@code appeng.client.gui.me.common.StackSizeRenderer#renderSizeLabel} 完全一致。
     */
    public static void render(GuiGraphics guiGraphics, Font font, int slotX, int slotY, String text) {
        // 直接调用 AE2 的实现
        appeng.client.gui.me.common.StackSizeRenderer.renderSizeLabel(
                guiGraphics, font, slotX, slotY, text, false);
    }

    /** 大字体模式 */
    public static void renderLarge(GuiGraphics guiGraphics, Font font, int slotX, int slotY, String text) {
        appeng.client.gui.me.common.StackSizeRenderer.renderSizeLabel(
                guiGraphics, font, slotX, slotY, text, true);
    }

    /** 便捷方法：count ≤ 1 不渲染 */
    public static void renderCount(GuiGraphics guiGraphics, Font font, int slotX, int slotY, int count) {
        if (count > 1) {
            render(guiGraphics, font, slotX, slotY, String.valueOf(count));
        }
    }

    /** 便捷方法：带额外缩放（用于树图节点） */
    public static void renderCountScaled(GuiGraphics guiGraphics, Font font,
                                          int slotX, int slotY, int count, double zoom) {
        if (count <= 1) {
            return;
        }
        // 在缩放后的格子内直接调用 AE2 原生绘制（slotX/slotY 已经是缩放后的屏幕坐标）
        render(guiGraphics, font, slotX, slotY, String.valueOf(count));
    }
}

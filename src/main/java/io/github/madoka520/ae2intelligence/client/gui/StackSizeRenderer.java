package io.github.madoka520.ae2intelligence.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * AE2 风格的数量标签：白字 + 深底阴影，右下角绝对定位，字号随方框尺寸等比缩放。
 * <p>
 * 缩放逻辑：标准 18px 格子用 0.666 倍字号；方框变大/变小时字号按 frameSize/18 比例联动。
 * 间距也等比（内缩量 = frameSize / 18，即缩放 1x 时 1px）。
 */
public final class StackSizeRenderer {

    private static final float BASE_SCALE = 0.666f;
    private static final int BASE_FRAME = 18;
    private static final int SHADOW = 0x413F54;
    private static final int WHITE = 0xFFFFFF;

    private StackSizeRenderer() {
    }

    /**
     * 在方框右下角画数量标签（字号和间距随方框尺寸等比缩放）。
     *
     * @param g       GuiGraphics
     * @param font    字体
     * @param frameX  方框左上角 x（屏幕坐标）
     * @param frameY  方框左上角 y（屏幕坐标）
     * @param frameW  方框宽度（像素）
     * @param frameH  方框高度（像素）
     * @param count   数量（≤1 不画）
     */
    public static void renderAtFrame(GuiGraphics g, Font font,
                                      int frameX, int frameY, int frameW, int frameH, int count) {
        if (count <= 1) {
            return;
        }
        String text = String.valueOf(count);

        // 等比缩放：字号 = 基准缩放 × (方框尺寸 / 基准方框尺寸)
        float zoom = (float) frameW / BASE_FRAME;
        float scale = BASE_SCALE * zoom;

        // 间距也等比
        int inset = Math.max(1, Math.round(1 * zoom));

        int tw = font.width(text);
        int textW = (int) Math.ceil(tw * scale);
        int textH = (int) Math.ceil(9 * scale);

        // 右下角锚点
        int tx = frameX + frameW - inset - textW;
        int ty = frameY + frameH - inset - textH;

        var pose = g.pose();
        pose.pushPose();
        pose.translate(tx, ty, 200);
        pose.scale(scale, scale, 1);

        // 阴影偏移也等比
        int shadowOffset = Math.max(1, Math.round(1 * zoom));
        g.drawString(font, text, shadowOffset, shadowOffset, SHADOW, false);
        g.drawString(font, text, 0, 0, WHITE, false);
        pose.popPose();
    }

    /** 标准格子（18px）的便捷方法 */
    public static void render(GuiGraphics g, Font font, int x, int y, int count) {
        renderAtFrame(g, font, x, y, SlotComponent.SIZE, SlotComponent.SIZE, count);
    }
}

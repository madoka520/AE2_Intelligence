package io.github.madoka520.ae2intelligence.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * AE2 风格的数量标签：白字 + 深底阴影，右下角绝对定位。
 * <p>
 * 不直接调用 AE2 的 StackSizeRenderer（其内部假设 16px 格子且用 drawInBatch，
 * 在 owo 渲染管线中可能不刷新）。改为用 drawString 自绘，锚点参数化以适配任意尺寸的方框。
 */
public final class StackSizeRenderer {

    private static final float SCALE = 0.666f;
    private static final int SHADOW = 0x413F54;
    private static final int WHITE = 0xFFFFFF;

    private StackSizeRenderer() {
    }

    /**
     * 在方框右下角画数量标签。
     *
     * @param g       GuiGraphics
     * @param font    字体
     * @param frameX  方框左上角 x（屏幕坐标）
     * @param frameY  方框左上角 y（屏幕坐标）
     * @param frameW  方框宽度（像素，含描边）
     * @param frameH  方框高度（像素，含描边）
     * @param count   数量（≤1 不画）
     */
    public static void renderAtFrame(GuiGraphics g, Font font,
                                      int frameX, int frameY, int frameW, int frameH, int count) {
        if (count <= 1) {
            return;
        }
        String text = String.valueOf(count);
        int tw = font.width(text);

        // 缩放后的文字尺寸
        int textW = (int) Math.ceil(tw * SCALE);
        int textH = (int) Math.ceil(9 * SCALE);

        // 右下角锚点：文字右缘贴方框右沿内 1px，底缘贴方框底沿内 1px
        int tx = frameX + frameW - 1 - textW;
        int ty = frameY + frameH - 1 - textH;

        var pose = g.pose();
        pose.pushPose();
        pose.translate(tx, ty, 200);
        pose.scale(SCALE, SCALE, 1);
        g.drawString(font, text, 1, 1, SHADOW, false); // 阴影偏移 1px
        g.drawString(font, text, 0, 0, WHITE, false);
        pose.popPose();
    }

    /** 标准格子（18px）的便捷方法 */
    public static void render(GuiGraphics g, Font font, int x, int y, int count) {
        renderAtFrame(g, font, x, y, SlotComponent.SIZE, SlotComponent.SIZE, count);
    }
}

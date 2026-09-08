package io.github.madoka520.ae2intelligence.client.gui.widget;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 数量标签（通用）：白字，右下角绝对定位，字号/间距随方框尺寸等比缩放。
 * <p>
 * 不画阴影层（干净的白字，MC 原版物品栏数量就是纯白字无阴影）。
 */
public final class StackSizeRenderer {

    private static final float BASE_SCALE = 0.666f;
    private static final int BASE_FRAME = 18;
    /** 标准格子（18px），供 {@link #render} 的固定尺寸调用方 */
    private static final int SLOT = 18;

    /** 工具类只放静态成员，禁止实例化 */
    private StackSizeRenderer() {
    }

    /**
     * 在方框右下角画数量（字号和间距随方框尺寸等比缩放）。
     */
    public static void renderAtFrame(GuiGraphics g, Font font,
                                      int frameX, int frameY, int frameW, int frameH, int count) {
        if (count <= 1) {
            return;
        }
        String text = String.valueOf(count);

        // 等比：字号和间距都按 frameW/18 缩放
        float zoom = (float) frameW / BASE_FRAME;
        float scale = BASE_SCALE * zoom;

        int tw = font.width(text);
        int textW = (int) Math.ceil(tw * scale);
        int textH = (int) Math.ceil(8 * scale); // MC 字高 ≈ 8px

        // 右下角锚点：间距 = frameW * 0.05（18px 时约 1px），不设下限
        int inset = Math.round(frameW * 0.055f);

        int tx = frameX + frameW - inset - textW;
        int ty = frameY + frameH - inset - textH;

        var pose = g.pose();
        pose.pushPose();
        pose.translate(tx, ty, 200);
        pose.scale(scale, scale, 1);
        // 纯白字，无阴影
        g.drawString(font, text, 0, 0, 0xFFFFFF, false);
        pose.popPose();
    }

    /** 标准格子（18px） */
    public static void render(GuiGraphics g, Font font, int x, int y, int count) {
        renderAtFrame(g, font, x, y, SLOT, SLOT, count);
    }
}

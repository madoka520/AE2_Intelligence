package io.github.madoka520.ae2intelligence.client.ui.widget;

import appeng.util.ReadableNumberConverter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 数量标签（通用）：右下角绝对定位（菱形节点贴斜边外侧、左上角定位，见
 * {@link #renderAt}），字号/间距随方框尺寸等比缩放。文字色由调用方给
 * （深色面板 = 白字，浅色面板 = 深字——配色主题切换，NEVER 写死白色）。
 * <p>
 * 数字超宽走 AE2 终端同款缩写（{@link ReadableNumberConverter#format(long, int)}
 * 宽度 4，与 AE2 槽位口径一致：装得下显原数，装不下缩写为 "12.3K"/"123K"/"10M"）——
 * 原先直印整数的版本在 5 位数以上会向左溢出格子、被右邻格的底色盖住，看起来像
 * "只能看到 9999"（2026-10-23 用户实锤）。
 * <p>
 * 不画阴影层（干净的字，MC 原版物品栏数量就是无阴影观感）。
 */
public final class StackSizeRenderer {

    private static final float BASE_SCALE = 0.666f;
    private static final int BASE_FRAME = 18;
    /** 标准格子（18px），供 {@link #render} 的固定尺寸调用方 */
    private static final int SLOT = 18;
    /** 缩写宽度（字符数）——AE2 槽位口径（AEKeyType.SLOT → formatShortAmount(amount, 4)） */
    private static final int ABBREV_WIDTH = 4;

    /** 工具类只放静态成员，禁止实例化 */
    private StackSizeRenderer() {
    }

    /**
     * 在方框右下角画数量（字号和间距随方框尺寸等比缩放）。
     *
     * @param textColor 文字色（ARGB）
     */
    public static void renderAtFrame(GuiGraphics g, Font font,
                                      int frameX, int frameY, int frameW, int frameH, int count, int textColor) {
        if (count <= 1) {
            return;
        }
        // 等比：字号和间距都按 frameW/18 缩放
        float scale = BASE_SCALE * (float) frameW / BASE_FRAME;
        Label label = Label.of(font, scale, count);

        // 右下角锚点：间距 = frameW * 0.05（18px 时约 1px），不设下限
        int inset = Math.round(frameW * 0.055f);

        label.draw(g, font, frameX + frameW - inset - label.w(), frameY + frameH - inset - label.h(), scale, textColor);
    }

    /**
     * 在给定<b>左上角</b>画数量，字号随 unit 等比缩放（口径同 {@link #renderAtFrame}）。
     * 菱形节点的角标用：右下角是斜边，角标贴在斜边外侧，位置由调用方按几何给出
     * （SPEC S-55）。
     */
    public static void renderAt(GuiGraphics g, Font font, int x, int y, int unit, int count, int textColor) {
        if (count <= 1) {
            return;
        }
        float scale = BASE_SCALE * (float) unit / BASE_FRAME;
        Label.of(font, scale, count).draw(g, font, x, y, scale, textColor);
    }

    /** 一段数量文字 + 缩放后的整像素尺寸 */
    private record Label(String text, int w, int h) {

        static Label of(Font font, float scale, int count) {
            String text = ReadableNumberConverter.format(count, ABBREV_WIDTH);
            return new Label(text, (int) Math.ceil(font.width(text) * scale), (int) Math.ceil(8 * scale)); // MC 字高 ≈ 8px
        }

        /** 无阴影，画在数量角标层（z=200，压在节点描边之上） */
        void draw(GuiGraphics g, Font font, int x, int y, float scale, int textColor) {
            var pose = g.pose();
            pose.pushPose();
            pose.translate(x, y, 200);
            pose.scale(scale, scale, 1);
            g.drawString(font, this.text, 0, 0, textColor, false);
            pose.popPose();
        }
    }

    /** 标准格子（18px） */
    public static void render(GuiGraphics g, Font font, int x, int y, int count, int textColor) {
        renderAtFrame(g, font, x, y, SLOT, SLOT, count, textColor);
    }
}

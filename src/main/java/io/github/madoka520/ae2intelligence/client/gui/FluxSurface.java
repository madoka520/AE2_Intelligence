package io.github.madoka520.ae2intelligence.client.gui;

import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.ParentComponent;
import io.wispforest.owo.ui.core.Surface;

/**
 * 仿通量网络（Flux Networks / ModernUI）风格的面板表面：
 * 半透明深色圆角底 + 主题色圆角细描边。
 * <p>
 * 用纯 fill() 实现（四角为阶梯近似的圆弧），不依赖外部 UI 库。
 */
public class FluxSurface implements Surface {

    private final int fillColor;
    private final int strokeColor;
    private final int radius;

    public FluxSurface(int fillColor, int strokeColor, int radius) {
        this.fillColor = fillColor;
        this.strokeColor = strokeColor;
        this.radius = radius;
    }

    @Override
    public void draw(OwoUIDrawContext context, ParentComponent component) {
        int x = component.x();
        int y = component.y();
        int w = component.width();
        int h = component.height();
        roundFill(context, x, y, w, h, this.fillColor, this.radius);
        roundStroke(context, x, y, w, h, this.strokeColor, this.radius);
    }

    /** 弧线内缩量：edge 为到角区边缘的行距（0..r） */
    private static int arcInset(int r, int edge) {
        double d = Math.min(edge, r - 0.001);
        return Math.max(0, Math.min(r, r - (int) Math.round(Math.sqrt(r * r - d * d))));
    }

    /** 圆角填充：三条矩形带 + 四角阶梯弧 */
    public static void roundFill(net.minecraft.client.gui.GuiGraphics g,
                                 int x, int y, int w, int h, int color, int r) {
        r = Math.min(r, Math.min(w, h) / 2);
        g.fill(x + r, y, x + w - r, y + h, color);
        g.fill(x, y + r, x + r, y + h - r, color);
        g.fill(x + w - r, y + r, x + w, y + h - r, color);
        for (int i = 0; i < r; i++) {
            int a1 = arcInset(r, i);
            int a2 = Math.min(r, arcInset(r, i + 1));
            // 左上 / 右上
            g.fill(x + a1, y + i, x + r, y + i + 1, color);
            g.fill(x + w - r, y + i, x + w - a1, y + i + 1, color);
            // 左下 / 右下
            g.fill(x + a1, y + h - i - 1, x + r, y + h - i, color);
            g.fill(x + w - r, y + h - i - 1, x + w - a1, y + h - i, color);
        }
    }

    /** 圆角描边：四边线 + 四角弧线像素 */
    public static void roundStroke(net.minecraft.client.gui.GuiGraphics g,
                                   int x, int y, int w, int h, int color, int r) {
        r = Math.min(r, Math.min(w, h) / 2);
        g.fill(x + r, y, x + w - r, y + 1, color);
        g.fill(x + r, y + h - 1, x + w - r, y + h, color);
        g.fill(x, y + r, x + 1, y + h - r, color);
        g.fill(x + w - 1, y + r, x + w, y + h - r, color);
        for (int i = 0; i < r; i++) {
            int a1 = arcInset(r, i);
            int a2 = Math.min(r, arcInset(r, i + 1));
            // 左上角（横 + 竖）
            g.fill(x + a1, y + i, x + a2 + 1, y + i + 1, color);
            g.fill(x + i, y + a1, x + i + 1, y + a2 + 1, color);
            // 右上角
            g.fill(x + w - a2 - 1, y + i, x + w - a1, y + i + 1, color);
            g.fill(x + w - i - 1, y + a1, x + w - i, y + a2 + 1, color);
            // 左下角
            g.fill(x + a1, y + h - i - 1, x + a2 + 1, y + h - i, color);
            g.fill(x + i, y + h - a2 - 1, x + i + 1, y + h - a1, color);
            // 右下角
            g.fill(x + w - a2 - 1, y + h - i - 1, x + w - a1, y + h - i, color);
            g.fill(x + w - i - 1, y + h - a2 - 1, x + w - i, y + h - a1, color);
        }
    }
}

package io.github.madoka520.ae2intelligence.client.ui;

import io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIDrawContext;

/**
 * 像素图元（Bresenham 线/圆/描圈、矩形与菱形描边）单一权威：{@code fill} 步进逐像素画。
 * 曾经 LoadingIndicator / InspectorCard / GlyphSlotButton 各持一份私有副本
 * （"同源勿合并"的旧顾虑是防 widget→业务反向依赖；本类只依赖 MC/owo，
 * 各方共用无此问题——2026-09-18 收敛）。像素画法的修正
 * （如半透明角部双重混合）只改这一处。
 */
public final class PixelShapes {

    /** 工具类只放静态成员，禁止实例化 */
    private PixelShapes() {
    }

    /** 1px 矩形描边（四条 fill，边界半开区间 x..x+w / y..y+h）。参数收 GuiGraphics
     *  （OwoUIDrawContext 的父类）——owo Surface 路径与 vanilla 容器屏直调一份两用，
     *  同 HoloPanelDecor.paint 手法。槽位框/面板框的共用图元 */
    public static void outline(net.minecraft.client.gui.GuiGraphics context, int x, int y, int w, int h,
                               int color) {
        context.fill(x, y, x + w, y + 1, color);
        context.fill(x, y + h - 1, x + w, y + h, color);
        context.fill(x, y, x + 1, y + h, color);
        context.fill(x + w - 1, y, x + w, y + h, color);
    }

    /** 1px 直线（Bresenham） */
    public static void line(OwoUIDrawContext context, int x0, int y0, int x1, int y1, int color) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        int x = x0;
        int y = y0;
        while (true) {
            context.fill(x, y, x + 1, y + 1, color);
            if (x == x1 && y == y1) {
                break;
            }
            int e2 = 2 * err;
            if (e2 > -dy) {
                err -= dy;
                x += sx;
            }
            if (e2 < dx) {
                err += dx;
                y += sy;
            }
        }
    }

    /** 1px 圆（Bresenham 八分对称） */
    public static void circle(OwoUIDrawContext context, int cx, int cy, int r, int color) {
        int x = r;
        int y = 0;
        int err = 1 - r;
        while (x >= y) {
            context.fill(cx + x, cy + y, cx + x + 1, cy + y + 1, color);
            context.fill(cx + y, cy + x, cx + y + 1, cy + x + 1, color);
            context.fill(cx - y, cy + x, cx - y + 1, cy + x + 1, color);
            context.fill(cx - x, cy + y, cx - x + 1, cy + y + 1, color);
            context.fill(cx - x, cy - y, cx - x + 1, cy - y + 1, color);
            context.fill(cx - y, cy - x, cx - y + 1, cy - x + 1, color);
            context.fill(cx + y, cy - x, cx + y + 1, cy - x + 1, color);
            context.fill(cx + x, cy - y, cx + x + 1, cy - y + 1, color);
            y++;
            if (err < 0) {
                err += 2 * y + 1;
            } else {
                x--;
                err += 2 * (y - x) + 1;
            }
        }
    }

    /** 1px 菱形描边：逐行画 {@link DiamondSpan#edge} 的左右两颗像素。(cx, cy) = 中心的
     *  像素角点，r = 中心到顶点的像素数（外接框 2r×2r，四个顶点各 2px 宽）——
     *  行跨度与填充共用 {@link DiamondSpan}，两者内沿严格贴合 */
    public static void diamond(net.minecraft.client.gui.GuiGraphics context, int cx, int cy, int r, int color) {
        for (int dy = -r; dy < r; dy++) {
            int[] s = DiamondSpan.edge(r, dy);
            context.fill(cx + s[0], cy + dy, cx + s[1], cy + dy + 1, color);
            context.fill(cx + s[2], cy + dy, cx + s[3], cy + dy + 1, color);
        }
    }

    /** 菱形内部填充（逐行 fill，与 {@link #diamond} 的描边内沿贴合不留缝） */
    public static void fillDiamond(net.minecraft.client.gui.GuiGraphics context, int cx, int cy, int r, int color) {
        for (int dy = -r + 1; dy < r - 1; dy++) {
            int[] s = DiamondSpan.fill(r, dy);
            context.fill(cx + s[0], cy + dy, cx + s[1], cy + dy + 1, color);
        }
    }
}

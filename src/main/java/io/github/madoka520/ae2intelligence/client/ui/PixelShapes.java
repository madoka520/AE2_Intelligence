package io.github.madoka520.ae2intelligence.client.ui;

import io.wispforest.owo.ui.core.OwoUIDrawContext;

/**
 * 像素图元（Bresenham 线/圆/描圈）单一权威：{@code fill} 步进逐像素画。
 * 曾经 LoadingIndicator / InspectorCard / GlyphSlotButton 各持一份私有副本
 * （"同源勿合并"的旧顾虑是防 widget→业务反向依赖；本类只依赖 MC/owo，
 * 各方共用无此问题——2026-09-18 收敛）。像素画法的修正（厚度扩展方向、
 * 半透明角部双重混合等）只改这一处。
 */
public final class PixelShapes {

    /** 工具类只放静态成员，禁止实例化 */
    private PixelShapes() {
    }

    /** 1px 直线（Bresenham） */
    public static void line(OwoUIDrawContext context, int x0, int y0, int x1, int y1, int color) {
        line(context, x0, y0, x1, y1, color, 1);
    }

    /** 直线（Bresenham）；thickness>1 时向下/右扩一格 */
    public static void line(OwoUIDrawContext context, int x0, int y0, int x1, int y1, int color, int thickness) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        int x = x0;
        int y = y0;
        while (true) {
            if (thickness <= 1) {
                context.fill(x, y, x + 1, y + 1, color);
            } else {
                context.fill(x, y, x + thickness, y + thickness, color);
            }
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
        circle(context, cx, cy, r, color, 1);
    }

    /** 圆（Bresenham 八分对称）；thickness>1 时同时画 r-1 圈 */
    public static void circle(OwoUIDrawContext context, int cx, int cy, int r, int color, int thickness) {
        for (int dr = 0; dr < Math.max(1, thickness); dr++) {
            int rr = r - dr;
            if (rr < 1) {
                break;
            }
            int x = rr;
            int y = 0;
            int err = 1 - rr;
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
    }

    /** 描圈动画：从 startDeg 起（顺时针，角度增）扫描 fraction 比例圆周（1px 细线） */
    public static void traceCircle(OwoUIDrawContext context, int cx, int cy, int r, float startDeg,
                                   float fraction, int color) {
        if (r < 1 || fraction <= 0) {
            return;
        }
        float stepDeg = 57.3f / r;
        int n = Math.max(1, Math.round(360 * fraction / stepDeg));
        for (int k = 0; k <= n; k++) {
            double a = Math.toRadians(startDeg + 360 * fraction * k / n);
            int px = cx + (int) Math.round(r * Math.cos(a));
            int py = cy + (int) Math.round(r * Math.sin(a));
            context.fill(px, py, px + 1, py + 1, color);
        }
    }
}

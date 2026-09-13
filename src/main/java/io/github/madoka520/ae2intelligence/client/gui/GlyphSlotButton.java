package io.github.madoka520.ae2intelligence.client.gui;

import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;

/**
 * 槽位图标按钮（"收"/"禁"，2026-09-13 文字换<b>矢量图标</b>——用户定稿）：18×18 槽位
 * 观感 + 自绘居中像素图标（实心三角=折叠向上 / 圆环斜杠=禁示），无子件。
 * <p>
 * <b>为什么不用"容器装子件"结构（两次实锤的教训）</b>：owo 的悬停判定只认
 * {@code childAt(x,y)} 命中的最深层组件——容器仅在鼠标落在<b>无子件覆盖的区域</b>
 * 才算 hovered（BaseComponent 字节码实证），子件会把悬停整个吃掉；文字/图标位置
 * 也必须显式坐标控制。本组件悬停状态是自己的，底/描边/图标换肤全在 draw 显式画，
 * 与 owo 布局完全解耦。
 */
public class GlyphSlotButton extends BaseComponent {

    public static final int SIZE = 18;

    /** 图标画师：在按钮中心 (cx,cy) 以指定颜色画图标 */
    public interface IconPainter {
        void paint(OwoUIDrawContext context, int cx, int cy, int color);
    }

    /** 收起图标：轮廓折叠箭头 ∧（1px 细线，顶点 2px 双臂逐行外扩——线框风格与
     *  全息装饰统一；实心像素三角版被用户实锤"太丑"已弃） */
    public static final IconPainter CHEVRON_UP = (context, cx, cy, color) -> {
        context.fill(cx, cy - 2, cx + 2, cy - 1, color);   // 顶点（2px）
        for (int i = 1; i <= 4; i++) {
            context.fill(cx - 1 - i, cy - 2 + i, cx - i, cy - 1 + i, color);     // 左臂
            context.fill(cx + 1 + i, cy - 2 + i, cx + 2 + i, cy - 1 + i, color); // 右臂
        }
    };

    /** 禁示图标：圆环 + 45° 斜杠（🚫 黑名单语义） */
    public static final IconPainter PROHIBIT = (context, cx, cy, color) -> {
        drawCircle(context, cx, cy, 5, color);
        drawLine(context, cx - 3, cy - 3, cx + 3, cy + 3, color);
    };

    private final IconPainter icon;
    private int iconColor;
    private final int hoverIconColor;
    private final int baseBg;
    private final int baseOutline;
    private final int hoverBg;
    private final int hoverOutline;
    private boolean hovering;

    /**
     * @param icon       居中图标画师（CHEVRON_UP / PROHIBIT）
     * @param iconColor 底态图标色（ARGB）
     * @param hoverIconColor 悬停图标色（ARGB）
     * @param baseBg    底态底色（ARGB）
     * @param baseOutline 底态描边（ARGB）
     * @param hoverBg   悬停底色（ARGB）
     * @param hoverOutline 悬停描边（ARGB）
     */
    public GlyphSlotButton(IconPainter icon, int iconColor, int hoverIconColor,
                           int baseBg, int baseOutline, int hoverBg, int hoverOutline) {
        this.icon = icon;
        this.iconColor = iconColor;
        this.hoverIconColor = hoverIconColor;
        this.baseBg = baseBg;
        this.baseOutline = baseOutline;
        this.hoverBg = hoverBg;
        this.hoverOutline = hoverOutline;
        this.sizing(Sizing.fixed(SIZE), Sizing.fixed(SIZE));
        this.mouseEnter().subscribe(() -> this.hovering = true);
        this.mouseLeave().subscribe(() -> this.hovering = false);
    }

    /** 自绘：底色/描边/居中矢量图标（与 owo 布局解耦） */
    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        int x = this.x;
        int y = this.y;
        int bg = this.hovering ? this.hoverBg : this.baseBg;
        int outline = this.hovering ? this.hoverOutline : this.baseOutline;
        // 槽位底 + 描边（ItemSlot 同款画法）
        context.fill(x, y, x + SIZE, y + SIZE, bg);
        context.fill(x, y, x + SIZE, y + 1, outline);
        context.fill(x, y + SIZE - 1, x + SIZE, y + SIZE, outline);
        context.fill(x, y, x + 1, y + SIZE, outline);
        context.fill(x + SIZE - 1, y, x + SIZE, y + SIZE, outline);
        // 居中矢量图标
        this.icon.paint(context, x + SIZE / 2, y + SIZE / 2,
                this.hovering ? this.hoverIconColor : this.iconColor);
    }

    /** 逐像素直线（Bresenham，1px 方块步进） */
    private static void drawLine(OwoUIDrawContext context, int x0, int y0, int x1, int y1, int color) {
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

    /** 逐像素圆（Bresenham 八分对称） */
    private static void drawCircle(OwoUIDrawContext context, int cx, int cy, int r, int color) {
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
}

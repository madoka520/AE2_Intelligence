package io.github.madoka520.ae2intelligence.client.ui;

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

    /** 禁示图标：圆环 + 45° 斜杠（🚫 黑名单语义）——像素图元经 {@link PixelShapes} 单一权威 */
    public static final IconPainter PROHIBIT = (context, cx, cy, color) -> {
        PixelShapes.circle(context, cx, cy, 5, color);
        PixelShapes.line(context, cx - 3, cy - 3, cx + 3, cy + 3, color);
    };

    /** 设置图标：齿轮 = 圆环 + 四正向 3px 齿 + 四角 1px 齿 + 轴心点（15px 见方，
     *  留 1px 不压 18px 槽位描边） */
    public static final IconPainter COG = (context, cx, cy, color) -> {
        PixelShapes.circle(context, cx, cy, 5, color);
        context.fill(cx - 1, cy - 7, cx + 2, cy - 5, color);   // 上齿
        context.fill(cx - 1, cy + 5, cx + 2, cy + 7, color);   // 下齿
        context.fill(cx - 7, cy - 1, cx - 5, cy + 2, color);   // 左齿
        context.fill(cx + 5, cy - 1, cx + 7, cy + 2, color);   // 右齿
        context.fill(cx + 4, cy - 5, cx + 5, cy - 4, color);   // 右上角齿
        context.fill(cx + 5, cy - 6, cx + 6, cy - 5, color);
        context.fill(cx - 5, cy - 5, cx - 4, cy - 4, color);   // 左上角齿
        context.fill(cx - 6, cy - 6, cx - 5, cy - 5, color);
        context.fill(cx - 5, cy + 4, cx - 4, cy + 5, color);   // 左下角齿
        context.fill(cx - 6, cy + 5, cx - 5, cy + 6, color);
        context.fill(cx + 4, cy + 4, cx + 5, cy + 5, color);   // 右下角齿
        context.fill(cx + 5, cy + 5, cx + 6, cy + 6, color);
        context.fill(cx, cy, cx + 1, cy + 1, color);           // 轴心
    };

    /** 勾选图标：2px 粗的勾（短撇 + 长捺，各由两条平行 1px 线加粗） */
    public static final IconPainter CHECK = (context, cx, cy, color) -> {
        PixelShapes.line(context, cx - 4, cy - 1, cx - 1, cy + 2, color);
        PixelShapes.line(context, cx - 4, cy, cx - 1, cy + 3, color);
        PixelShapes.line(context, cx - 1, cy + 3, cx + 4, cy - 4, color);
        PixelShapes.line(context, cx, cy + 3, cx + 5, cy - 4, color);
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
     * @param icon       居中图标画师（CHEVRON_UP / PROHIBIT / COG / CHECK）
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
        int frame = this.hovering ? this.hoverOutline : this.baseOutline;
        // 槽位底 + 描边（ItemSlot 同款画法）
        context.fill(x, y, x + SIZE, y + SIZE, bg);
        PixelShapes.outline(context, x, y, SIZE, SIZE, frame);
        // 居中矢量图标
        this.icon.paint(context, x + SIZE / 2, y + SIZE / 2,
                this.hovering ? this.hoverIconColor : this.iconColor);
    }
}

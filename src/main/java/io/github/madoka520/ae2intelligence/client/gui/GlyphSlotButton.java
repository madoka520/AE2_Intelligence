package io.github.madoka520.ae2intelligence.client.gui;

import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * 单字槽位按钮（"收"/"禁"）：18×18 槽位观感 + <b>自绘居中单字</b>，无子件。
 * <p>
 * <b>为什么不用"容器装 label"结构（两次实锤的教训）</b>：
 * <ul>
 * <li>悬停：owo 的悬停判定只认 {@code childAt(x,y)} 命中的最深层组件——容器仅在
 * 鼠标落在<b>无子件覆盖的区域</b>才算 hovered（BaseComponent 字节码实证）。等大于
 * 按钮的 label 子件会把悬停整个吃掉，容器的 mouseEnter 永不触发，高亮失效；
 * 内容尺寸的 label 也只剩绕字一圈能触发。</li>
 * <li>文字位置：label 的对齐/测量在本环境不可靠（实锤渲染偏到右下角）。</li>
 * </ul>
 * 正解＝本组件：悬停状态是自己的（无子件争抢），文字经 {@code drawText} 显式坐标
 * 居中画（与 owo 布局/对齐完全解耦）。底色/描边/悬停换肤按 {@link ItemSlot} 观感。
 */
public class GlyphSlotButton extends BaseComponent {

    public static final int SIZE = 18;

    private final Component glyph;
    private final String rawText;
    private int glyphColor;
    private final int hoverGlyphColor;
    private final int baseBg;
    private final int baseOutline;
    private final int hoverBg;
    private final int hoverOutline;
    private boolean hovering;

    /**
     * @param text      单字文案
     * @param glyphColor 底态文字色（ARGB）
     * @param hoverGlyphColor 悬停文字色（ARGB）
     * @param baseBg    底态底色（ARGB）
     * @param baseOutline 底态描边（ARGB）
     * @param hoverBg   悬停底色（ARGB）
     * @param hoverOutline 悬停描边（ARGB）
     */
    public GlyphSlotButton(String text, int glyphColor, int hoverGlyphColor,
                           int baseBg, int baseOutline, int hoverBg, int hoverOutline) {
        this.glyph = Component.literal(text);
        this.rawText = text;
        this.glyphColor = glyphColor;
        this.hoverGlyphColor = hoverGlyphColor;
        this.baseBg = baseBg;
        this.baseOutline = baseOutline;
        this.hoverBg = hoverBg;
        this.hoverOutline = hoverOutline;
        this.sizing(Sizing.fixed(SIZE), Sizing.fixed(SIZE));
        this.mouseEnter().subscribe(() -> this.hovering = true);
        this.mouseLeave().subscribe(() -> this.hovering = false);
    }

    /** 自绘：底色/描边/居中单字（drawText 墨迹补偿 +1，与 owo 布局解耦） */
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
        // 居中单字：按字格宽取中后 +1 墨迹补偿——CJK 字符的墨迹在 9px 字格里
        // 贴左上角（截图像素实测：GUI 缩放 3 下墨迹在 54px 框内 左13/右19/上13/下17，
        // 即整体偏左上 ~1 逻辑像素；纯字格取中且向下取整会永远落在同一偏移位——
        // "怎么改都不居中"的根因）。补偿后墨迹中心与按钮中心偏差 <0.2px
        var font = Minecraft.getInstance().font;
        int textW = font.width(this.rawText);
        int tx = x + (SIZE - textW + 1) / 2;
        int ty = y + (SIZE - font.lineHeight + 1) / 2;
        context.drawText(this.glyph, tx, ty, 1.0f,
                this.hovering ? this.hoverGlyphColor : this.glyphColor);
    }
}

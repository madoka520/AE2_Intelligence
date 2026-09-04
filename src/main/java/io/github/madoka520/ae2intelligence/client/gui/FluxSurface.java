package io.github.madoka520.ae2intelligence.client.gui;

import icyllis.modernui.mc.ExtendedGuiGraphics;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.ParentComponent;
import io.wispforest.owo.ui.core.Surface;

/**
 * 仿通量网络（Flux Networks）风格的面板表面：
 * 半透明深色圆角底 + 主题色圆角细描边。
 * <p>
 * 渲染基于 ModernUI 的 {@link ExtendedGuiGraphics}（真·抗锯齿圆角，
 * 与 Flux Networks 同源）。回滚到纯 fill() 版本：git 分支 backup/pre-mui-ui。
 */
public class FluxSurface implements Surface {

    private final int fillColor;
    private final int strokeColor;
    private final float radius;
    private final float strokeWidth;

    public FluxSurface(int fillColor, int strokeColor, int radius) {
        this(fillColor, strokeColor, radius, 1.5f);
    }

    public FluxSurface(int fillColor, int strokeColor, int radius, float strokeWidth) {
        this.fillColor = fillColor;
        this.strokeColor = strokeColor;
        this.radius = radius;
        this.strokeWidth = strokeWidth;
    }

    @Override
    public void draw(OwoUIDrawContext context, ParentComponent component) {
        float x = component.x();
        float y = component.y();
        float w = component.width();
        float h = component.height();
        var g = new ExtendedGuiGraphics(context);
        // 半透明深色圆角底
        g.setColor(this.fillColor);
        g.fillRoundRect(x, y, x + w, y + h, this.radius);
        // 主题色细描边
        g.setColor(this.strokeColor);
        g.setStrokeWidth(this.strokeWidth);
        g.strokeRoundRect(x, y, x + w, y + h, this.radius);
    }
}

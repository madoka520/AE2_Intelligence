package io.github.madoka520.ae2intelligence.client.gui;

import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.ParentComponent;
import io.wispforest.owo.ui.core.Surface;

/**
 * 仿通量网络（Flux Networks）风格的面板表面：
 * 半透明深色底 + 主题色细描边（纯 fill 渲染，MUI 版本见 git 分支 backup/pre-mui-ui）。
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
        int x = component.x();
        int y = component.y();
        int w = component.width();
        int h = component.height();
        // 纯 fill 渲染（不用 MUI ExtendedGuiGraphics 避免渲染状态残留影响后续 renderItem）
        context.fill(x, y, x + w, y + h, this.fillColor);
        context.fill(x, y, x + w, y + 1, this.strokeColor);
        context.fill(x, y + h - 1, x + w, y + h, this.strokeColor);
        context.fill(x, y, x + 1, y + h, this.strokeColor);
        context.fill(x + w - 1, y, x + w, y + h, this.strokeColor);
    }
}

package io.github.madoka520.ae2intelligence.client.ui.owo.core;

/** 容器表面：在子件之前画容器的底（纯色、描边、项目自己的全息装饰等），可用 {@link #and} 串起来 */
@FunctionalInterface
public interface Surface {

    /** 什么都不画 */
    Surface BLANK = (context, component) -> {
    };

    /** 纯色底 */
    static Surface flat(int color) {
        return (context, component) -> context.fill(
                component.x(), component.y(),
                component.x() + component.width(), component.y() + component.height(), color);
    }

    /** 1px 描边 */
    static Surface outline(int color) {
        return (context, component) -> context.drawRectOutline(
                component.x(), component.y(), component.width(), component.height(), color);
    }

    /** 串接两个表面：先画自己再画另一个 */
    default Surface and(Surface other) {
        return (context, component) -> {
            this.draw(context, component);
            other.draw(context, component);
        };
    }

    /** 画表面 */
    void draw(OwoUIDrawContext context, ParentComponent component);
}

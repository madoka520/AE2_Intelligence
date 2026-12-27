package io.github.madoka520.ae2intelligence.client.ui.owo.container;

import io.github.madoka520.ae2intelligence.client.ui.owo.core.Component;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;

/** 容器工厂（与 owo 同名） */
public final class Containers {

    /** 工具类只放静态成员，禁止实例化 */
    private Containers() {
    }

    /** 竖排：子件自上而下 */
    public static FlowLayout verticalFlow(Sizing horizontalSizing, Sizing verticalSizing) {
        return new FlowLayout(horizontalSizing, verticalSizing, FlowLayout.FlowDirection.VERTICAL);
    }

    /** 横排：子件自左而右 */
    public static FlowLayout horizontalFlow(Sizing horizontalSizing, Sizing verticalSizing) {
        return new FlowLayout(horizontalSizing, verticalSizing, FlowLayout.FlowDirection.HORIZONTAL);
    }

    /** 网格：rows 行 × columns 列 */
    public static GridLayout grid(Sizing horizontalSizing, Sizing verticalSizing, int rows, int columns) {
        return new GridLayout(horizontalSizing, verticalSizing, rows, columns);
    }

    /** 竖向滚动容器 */
    public static <C extends Component> ScrollContainer<C> verticalScroll(
            Sizing horizontalSizing, Sizing verticalSizing, C child) {
        return new ScrollContainer<>(ScrollContainer.ScrollDirection.VERTICAL, horizontalSizing, verticalSizing, child);
    }

    /** 覆盖层：铺满父件、子件居中 */
    public static <C extends Component> OverlayContainer<C> overlay(C child) {
        return new OverlayContainer<>(child);
    }
}

package io.github.madoka520.ae2intelligence.client.ui.owo.core.event;

/** 鼠标移出组件（被别的组件盖住 / 移出范围都算） */
@FunctionalInterface
public interface MouseLeave {

    boolean onMouseLeave();
}

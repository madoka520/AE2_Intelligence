package io.github.madoka520.ae2intelligence.client.ui.owo.util;

import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Component;

import javax.annotation.Nullable;

/** 界面树的焦点：同一时刻至多一个组件持有焦点（搜索框——键盘输入送到它那里） */
public final class FocusHandler {

    @Nullable
    private Component focused;

    /** 当前持有焦点的组件 */
    @Nullable
    public Component focused() {
        return this.focused;
    }

    /** 切换焦点（传 null = 清除；来源只供组件自己判断能不能被这样聚焦） */
    public void focus(@Nullable Component component, Component.FocusSource source) {
        if (this.focused == component) {
            return;
        }
        if (this.focused instanceof BaseComponent previous) {
            previous.setFocused(false);
        }
        this.focused = component;
        if (component instanceof BaseComponent next) {
            next.setFocused(true);
        }
    }
}

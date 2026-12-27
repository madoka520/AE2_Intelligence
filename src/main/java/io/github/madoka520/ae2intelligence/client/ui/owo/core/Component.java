package io.github.madoka520.ae2intelligence.client.ui.owo.core;

import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.event.MouseDown;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.event.MouseEnter;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.event.MouseLeave;
import io.github.madoka520.ae2intelligence.client.ui.owo.util.EventSource;
import io.github.madoka520.ae2intelligence.client.ui.owo.util.FocusHandler;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * 界面树的节点（与 owo 同名）。本项目所有组件都继承 {@code base.BaseComponent}，
 * 这里只声明业务代码会用到的读写面。
 */
public interface Component {

    /** 焦点来源 */
    enum FocusSource {
        MOUSE_CLICK, KEYBOARD_TRACE, PROGRAMMATIC
    }

    /** 卸载原因 */
    enum DismountReason {
        MOUSE_CLICK, API
    }

    /** 父容器（根为 null） */
    @Nullable
    ParentComponent parent();

    /** 整棵树共用的焦点管理器 */
    FocusHandler focusHandler();

    BaseComponent positioning(Positioning positioning);

    Positioning positioning();

    BaseComponent margins(Insets margins);

    Insets margins();

    Component horizontalSizing(Sizing sizing);

    Sizing horizontalSizing();

    Component verticalSizing(Sizing sizing);

    Sizing verticalSizing();

    /** 两轴同策略 */
    default Component sizing(Sizing horizontal, Sizing vertical) {
        this.horizontalSizing(horizontal);
        this.verticalSizing(vertical);
        return this;
    }

    /** 两轴同值 */
    default Component sizing(Sizing sizing) {
        return this.sizing(sizing, sizing);
    }

    String id();

    Component id(String id);

    /** 绘制层级：大的画在上面（同层按加入顺序） */
    int zIndex();

    Component zIndex(int zIndex);

    /** tooltip 文字行（空 = 无） */
    List<net.minecraft.network.chat.Component> tooltip();

    Component tooltip(List<net.minecraft.network.chat.Component> tooltip);

    /** tooltip 文字行（集合形式） */
    default Component tooltip(Collection<net.minecraft.network.chat.Component> tooltip) {
        return this.tooltip(List.copyOf(tooltip));
    }

    /** tooltip 文字行（可变参数） */
    default Component tooltip(net.minecraft.network.chat.Component... tooltip) {
        return this.tooltip(Arrays.asList(tooltip));
    }

    /** 点是否落在组件外框内 */
    default boolean isInBoundingBox(double x, double y) {
        return x >= this.x() && x < this.x() + this.width() && y >= this.y() && y < this.y() + this.height();
    }

    /** 鼠标按下事件 */
    EventSource<MouseDown> mouseDown();

    /** 鼠标移入事件 */
    EventSource<MouseEnter> mouseEnter();

    /** 鼠标移出事件 */
    EventSource<MouseLeave> mouseLeave();

    /** 画自己（不含 tooltip：适配器在整棵树画完后统一画） */
    void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTicks, float delta);

    /** 从父容器里摘掉自己 */
    default void remove() {
        if (this.parent() != null) {
            this.parent().removeChild(this);
        }
    }

    /** 点 (x, y) 上最深的后代（没有 = null）；容器覆写 */
    default Component childAt(int x, int y) {
        return null;
    }

    default boolean onMouseDown(double mouseX, double mouseY, int button) {
        return false;
    }

    default boolean onMouseScroll(double mouseX, double mouseY, double amount) {
        return false;
    }

    default boolean onMouseDrag(double mouseX, double mouseY, double dragX, double dragY, int button) {
        return false;
    }

    default boolean onMouseUp(double mouseX, double mouseY, int button) {
        return false;
    }

    default boolean onKeyPress(int keyCode, int scanCode, int modifiers) {
        return false;
    }

    default boolean onCharTyped(char codePoint, int modifiers) {
        return false;
    }

    /** 能否被这个来源聚焦（默认不能；搜索框等覆写） */
    default boolean canFocus(FocusSource source) {
        return false;
    }

    int x();

    int y();

    int width();

    int height();
}

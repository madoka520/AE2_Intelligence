package io.github.madoka520.ae2intelligence.client.ui.owo.core;

import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.component.ItemComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.util.FocusHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

/**
 * 界面树的宿主（与 owo 同名）：持着根容器，每帧"布局 → 更新悬停 → 逐帧更新 → 绘制 → 画 tooltip"，
 * 并把屏幕转来的鼠标 / 键盘事件沿着"最上层命中件 → 父件"的链派发。
 * <p>
 * 事件语义（与 owo 一致）：按下先派给命中的最深组件，没被处理再逐级向父件冒泡；
 * 每个被路过的组件都会通知自己的 {@code mouseDown} 监听器。点击时命中件能聚焦就聚焦它
 * （搜索框），否则清焦点。滚轮从命中件向上找第一个能滚的容器。
 */
public class OwoUIAdapter<R extends ParentComponent> {

    /** 根容器 */
    public final R rootComponent;

    /** 整棵树共用的焦点管理器 */
    protected final FocusHandler focusHandler = new FocusHandler();

    /** 本适配器自己的绘制上下文（与屏幕共享缓冲源） */
    private final OwoUIDrawContext context;

    /** 适配器占的屏幕区域 */
    protected int x;

    /** 适配器占的屏幕区域 */
    protected int y;

    /** 适配器占的屏幕区域 */
    protected int width;

    /** 适配器占的屏幕区域 */
    protected int height;

    /** 悬停链（最深 → 根方向；只在悬停目标变化时增删） */
    private final List<Component> hovered = new ArrayList<>();

    /** 上次按下时命中的组件（拖动 / 松开派发给它） */
    @Nullable
    private Component pressedTarget;

    protected OwoUIAdapter(int x, int y, int width, int height, R rootComponent) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.rootComponent = rootComponent;
        this.context = new OwoUIDrawContext(Minecraft.getInstance());
        base(rootComponent).rootFocusHandler(this.focusHandler);
    }

    /** 给屏幕建适配器：根容器占满整个屏幕 */
    public static <R extends ParentComponent> OwoUIAdapter<R> create(
            Screen screen, BiFunction<Sizing, Sizing, R> rootFactory) {
        return new OwoUIAdapter<>(0, 0, screen.width, screen.height,
                rootFactory.apply(Sizing.fill(100), Sizing.fill(100)));
    }

    /** 建好界面树之后调用：把根挂到区域左上角 */
    public void inflateAndMount() {
        base(this.rootComponent).mount(null, this.x, this.y);
    }

    /** 区域变了（窗口缩放） */
    public void moveAndResize(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        base(this.rootComponent).mount(null, x, y);
    }

    /** 屏幕关闭时调用 */
    public void dispose() {
        this.focusHandler.focus(null, Component.FocusSource.PROGRAMMATIC);
        this.hovered.clear();
        this.pressedTarget = null;
    }

    public int x() {
        return this.x;
    }

    public int y() {
        return this.y;
    }

    public int width() {
        return this.width;
    }

    public int height() {
        return this.height;
    }

    /** 整棵树共用的焦点管理器 */
    public FocusHandler focusHandler() {
        return this.focusHandler;
    }

    // ---------- 每帧 ----------

    /** 布局 → 悬停 → 更新 → 绘制 → tooltip */
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        this.context.reset();
        BaseComponent root = base(this.rootComponent);
        root.moveTo(this.x, this.y);
        root.layout(Size.of(this.width, this.height));
        this.updateHover(mouseX, mouseY);
        root.update(delta, mouseX, mouseY);
        root.draw(this.context, mouseX, mouseY, delta, delta);
        this.drawTooltips(mouseX, mouseY);
    }

    /** 悬停链变化时发移出 / 移入事件 */
    private void updateHover(double mouseX, double mouseY) {
        List<Component> chain = new ArrayList<>();
        for (Component component = this.target(mouseX, mouseY); component != null; component = component.parent()) {
            chain.add(component);
        }
        for (Component previous : this.hovered) {
            if (!chain.contains(previous)) {
                base(previous).emitMouseLeave();
            }
        }
        for (Component current : chain) {
            if (!this.hovered.contains(current)) {
                base(current).emitMouseEnter();
            }
        }
        this.hovered.clear();
        this.hovered.addAll(chain);
    }

    /** 悬停链上各组件的 tooltip 合起来画（最深的在前；物品格先刷新） */
    private void drawTooltips(int mouseX, int mouseY) {
        List<net.minecraft.network.chat.Component> lines = new ArrayList<>();
        for (int i = this.hovered.size() - 1; i >= 0; i--) {
            Component component = this.hovered.get(i);
            if (component instanceof ItemComponent item) {
                item.refreshTooltip();
            }
            lines.addAll(component.tooltip());
        }
        if (!lines.isEmpty()) {
            this.context.drawTooltip(lines, mouseX, mouseY);
        }
    }

    /** 点 (mouseX, mouseY) 上最深的组件（不在根的范围内 = null） */
    @Nullable
    protected Component target(double mouseX, double mouseY) {
        if (!this.rootComponent.isInBoundingBox(mouseX, mouseY)) {
            return null;
        }
        return this.rootComponent.childAt((int) mouseX, (int) mouseY);
    }

    private static BaseComponent base(Component component) {
        return (BaseComponent) component;
    }

    // ---------- 输入 ----------

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        Component target = this.target(mouseX, mouseY);
        this.focusHandler.focus(
                target != null && target.canFocus(Component.FocusSource.MOUSE_CLICK)
                        ? target : null,
                Component.FocusSource.MOUSE_CLICK);
        this.pressedTarget = target;
        boolean handled = false;
        for (Component component = target; component != null && !handled; component = component.parent()) {
            handled = component.onMouseDown(mouseX, mouseY, button);
        }
        return handled;
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        Component target = this.pressedTarget;
        this.pressedTarget = null;
        boolean handled = false;
        for (Component component = target; component != null && !handled; component = component.parent()) {
            handled = component.onMouseUp(mouseX, mouseY, button);
        }
        return handled;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        boolean handled = false;
        for (Component component = this.pressedTarget; component != null && !handled; component = component.parent()) {
            handled = component.onMouseDrag(mouseX, mouseY, dragX, dragY, button);
        }
        return handled;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        for (Component component = this.target(mouseX, mouseY); component != null; component = component.parent()) {
            if (component.onMouseScroll(mouseX, mouseY, scrollY)) {
                return true;
            }
        }
        return false;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        Component focused = this.focusHandler.focused();
        return focused != null && focused.onKeyPress(keyCode, scanCode, modifiers);
    }

    public boolean charTyped(char codePoint, int modifiers) {
        Component focused = this.focusHandler.focused();
        return focused != null && focused.onCharTyped(codePoint, modifiers);
    }
}

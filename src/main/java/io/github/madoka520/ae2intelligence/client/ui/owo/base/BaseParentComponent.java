package io.github.madoka520.ae2intelligence.client.ui.owo.base;

import io.github.madoka520.ae2intelligence.client.ui.owo.core.Component;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.HorizontalAlignment;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Insets;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIDrawContext;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.ParentComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Positioning;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Surface;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.VerticalAlignment;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 容器基类（与 owo 同名）：子件列表、内边距、表面、对齐、按 zIndex 排出来的绘制序，
 * 以及"从上往下找最上层命中件"的 {@link #childAt}。具体的摆放算法由
 * {@code FlowLayout} / {@code GridLayout} / {@code WrappingParentComponent} 各自实现。
 */
public abstract class BaseParentComponent extends BaseComponent implements ParentComponent {

    /** 子件（加入顺序） */
    protected final List<Component> children = new ArrayList<>();

    /** 内边距 */
    protected Insets padding = Insets.none();

    /** 表面（画在子件之前） */
    protected Surface surface = Surface.BLANK;

    /** 水平对齐（竖排容器用） */
    protected HorizontalAlignment horizontalAlignment = HorizontalAlignment.LEFT;

    /** 垂直对齐（横排容器用） */
    protected VerticalAlignment verticalAlignment = VerticalAlignment.TOP;

    /** 绘制序 = 子件按 zIndex 稳定排序（布局时刷新） */
    private List<Component> drawingOrder = List.of();

    /** 子件间隙（由具体布局解释） */
    protected int gap = 0;

    /** 本项目的组件全部继承 BaseComponent——布局代码要写 x / y 时经此转换 */
    protected static BaseComponent base(Component component) {
        return (BaseComponent) component;
    }

    /** 清空子件 */
    public BaseParentComponent clearChildren() {
        for (Component child : List.copyOf(this.children)) {
            this.forget(child);
        }
        return this;
    }

    /** 子件间隙 */
    public BaseParentComponent gap(int gap) {
        this.gap = gap;
        return this;
    }

    /** 子件间隙 */
    public int gap() {
        return this.gap;
    }

    /** 收下子件：挂到自己名下并加入列表末尾 */
    protected void adopt(Component child) {
        base(child).mount(this, this.x, this.y);
        this.children.add(child);
    }

    /** 收下子件：插到指定下标 */
    protected void adopt(int index, Component child) {
        base(child).mount(this, this.x, this.y);
        this.children.add(index, child);
    }

    /** 送走子件（在列表里才送） */
    protected void forget(Component child) {
        if (this.children.remove(child)) {
            base(child).dismount(DismountReason.API);
        }
    }

    /** 布局结束时刷新绘制序 */
    protected final void refreshDrawingOrder() {
        this.drawingOrder = this.children.stream().sorted(Comparator.comparingInt(Component::zIndex)).toList();
    }

    /** 绘制序（逆序 = 从最上层往下） */
    protected final List<Component> drawingOrder() {
        return this.drawingOrder;
    }

    @Override
    public BaseParentComponent positioning(Positioning positioning) {
        super.positioning(positioning);
        return this;
    }

    @Override
    public BaseParentComponent margins(Insets margins) {
        super.margins(margins);
        return this;
    }

    @Override
    public BaseParentComponent verticalAlignment(VerticalAlignment alignment) {
        this.verticalAlignment = alignment;
        return this;
    }

    @Override
    public VerticalAlignment verticalAlignment() {
        return this.verticalAlignment;
    }

    @Override
    public BaseParentComponent horizontalAlignment(HorizontalAlignment alignment) {
        this.horizontalAlignment = alignment;
        return this;
    }

    @Override
    public HorizontalAlignment horizontalAlignment() {
        return this.horizontalAlignment;
    }

    @Override
    public BaseParentComponent padding(Insets padding) {
        this.padding = padding;
        return this;
    }

    @Override
    public Insets padding() {
        return this.padding;
    }

    @Override
    public BaseParentComponent surface(Surface surface) {
        this.surface = surface;
        return this;
    }

    @Override
    public Surface surface() {
        return this.surface;
    }

    @Override
    public List<Component> children() {
        return this.children;
    }

    @Override
    public BaseParentComponent removeChild(Component child) {
        this.forget(child);
        return this;
    }

    @Override
    public void update(float delta, int mouseX, int mouseY) {
        for (Component child : this.children) {
            base(child).update(delta, mouseX, mouseY);
        }
    }

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTicks, float delta) {
        this.surface.draw(context, this);
        for (Component child : this.drawingOrder) {
            child.draw(context, mouseX, mouseY, partialTicks, delta);
        }
    }

    /** 从最上层往下找：命中子件后再往它的后代里找，返回最深的那一个 */
    @Override
    public Component childAt(int x, int y) {
        for (int i = this.drawingOrder.size() - 1; i >= 0; i--) {
            Component child = this.drawingOrder.get(i);
            if (!child.isInBoundingBox(x, y)) {
                continue;
            }
            Component deeper = child.childAt(x, y);
            return deeper != null ? deeper : child;
        }
        return null;
    }
}

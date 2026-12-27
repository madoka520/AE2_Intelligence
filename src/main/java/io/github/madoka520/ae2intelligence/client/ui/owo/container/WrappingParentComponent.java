package io.github.madoka520.ae2intelligence.client.ui.owo.container;

import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseParentComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Component;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Size;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;

import javax.annotation.Nullable;

/**
 * 只包一个子件的容器（与 owo 同名）：滚动容器和覆盖层的底座——自己负责尺寸策略，
 * 子件怎么摆（居中 / 随滚动偏移）交给子类。
 */
public class WrappingParentComponent<C extends Component> extends BaseParentComponent {

    /** 被包着的子件 */
    @Nullable
    protected C child;

    public WrappingParentComponent(Sizing horizontalSizing, Sizing verticalSizing, C child) {
        this.horizontalSizing = horizontalSizing;
        this.verticalSizing = verticalSizing;
        this.child(child);
    }

    /** 换子件 */
    public WrappingParentComponent<C> child(C child) {
        this.clearChildren();
        this.child = child;
        this.adopt(child);
        return this;
    }

    /** 被包着的子件 */
    public C child() {
        return this.child;
    }

    @Override
    protected int determineHorizontalContentSize(Sizing sizing) {
        return this.child == null ? 0 : base(this.child).measure().width() + this.padding.horizontal();
    }

    @Override
    protected int determineVerticalContentSize(Sizing sizing) {
        return this.child == null ? 0 : base(this.child).measure().height() + this.padding.vertical();
    }

    @Override
    public void layout(Size space) {
        super.layout(space);
        this.placeChild();
        this.refreshDrawingOrder();
    }

    /** 把子件摆进内容区（子类改写：居中 / 随滚动偏移 / 滚动轴上不限尺寸） */
    protected void placeChild() {
        if (this.child == null) {
            return;
        }
        BaseComponent component = base(this.child);
        component.layout(Size.of(
                Math.max(0, this.width - this.padding.horizontal()),
                Math.max(0, this.height - this.padding.vertical())));
        component.moveTo(this.childMountX(), this.childMountY());
    }

    /** 子件挂载点 x（子类改写：居中 / 滚动偏移） */
    protected int childMountX() {
        return this.x + this.padding.left;
    }

    /** 子件挂载点 y */
    protected int childMountY() {
        return this.y + this.padding.top;
    }

    @Override
    public BaseParentComponent removeChild(Component child) {
        if (child == this.child) {
            this.forget(child);
            this.child = null;
            return this;
        }
        return super.removeChild(child);
    }
}

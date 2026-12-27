package io.github.madoka520.ae2intelligence.client.ui.owo.container;

import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Component;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Insets;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIDrawContext;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Surface;

/**
 * 覆盖层（与 owo 同名）：铺满父组件整个外框、把唯一子件居中放；父件是流式布局时它不占流式空间，
 * 靠 zIndex 压在别的子件上面（默认最后加入 = 最上层）。遮罩底色由调用方经 {@code surface} 设置，
 * 点遮罩关闭 / 挡住点击由调用方订阅 {@code mouseDown} 决定。
 */
public class OverlayContainer<C extends Component> extends WrappingParentComponent<C> {

    /** 点击任意位置就把自己从父件上摘掉（默认 false：由调用方的按下监听器决定关不关） */
    protected boolean closeOnClick = false;

    public OverlayContainer(C child) {
        super(Sizing.fill(100), Sizing.fill(100), child);
    }

    /** 点击任意位置即关闭 */
    public OverlayContainer<C> closeOnClick(boolean closeOnClick) {
        this.closeOnClick = closeOnClick;
        return this;
    }

    public boolean closeOnClick() {
        return this.closeOnClick;
    }

    @Override
    public OverlayContainer<C> padding(Insets padding) {
        super.padding(padding);
        return this;
    }

    @Override
    public OverlayContainer<C> surface(Surface surface) {
        super.surface(surface);
        return this;
    }

    /** 子件居中（内容区内） */
    @Override
    protected int childMountX() {
        if (this.child == null) {
            return this.x;
        }
        return this.x + this.padding.left
                + Math.max(0, this.width - this.padding.horizontal() - this.child.width()) / 2;
    }

    @Override
    protected int childMountY() {
        if (this.child == null) {
            return this.y;
        }
        return this.y + this.padding.top
                + Math.max(0, this.height - this.padding.vertical() - this.child.height()) / 2;
    }

    /** 开了 closeOnClick：点哪儿都关（子件没先处理掉的话）；否则走默认的按下事件 */
    @Override
    public boolean onMouseDown(double mouseX, double mouseY, int button) {
        if (this.closeOnClick) {
            this.remove();
            return true;
        }
        return super.onMouseDown(mouseX, mouseY, button);
    }
}

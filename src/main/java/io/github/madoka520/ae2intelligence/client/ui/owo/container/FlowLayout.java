package io.github.madoka520.ae2intelligence.client.ui.owo.container;

import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseParentComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Component;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.HorizontalAlignment;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Insets;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Positioning;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Size;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Surface;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.VerticalAlignment;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 流式布局（与 owo 同名）：子件沿一个方向依次排开，子件之间留 {@code gap}，
 * 比内容区窄（矮）的子件按对齐方式摆在交叉轴上。
 * <p>
 * 主轴上的 fill / expand 子件：先给定宽 / 按内容的子件留位，剩下的空间按百分比分给它们。
 * 绝对 / 相对定位的子件和 {@link OverlayContainer} 不占流式空间。
 */
public class FlowLayout extends BaseParentComponent {

    /** 排列方向 */
    public enum FlowDirection {
        VERTICAL, HORIZONTAL
    }

    /** 方向 */
    protected final FlowDirection direction;

    /** 子件间隙 */
    protected int gap = 0;

    private boolean measured = false;
    private int measuredWidth = 0;
    private int measuredHeight = 0;

    public FlowLayout(Sizing horizontalSizing, Sizing verticalSizing, FlowDirection direction) {
        this.horizontalSizing = horizontalSizing;
        this.verticalSizing = verticalSizing;
        this.direction = direction;
    }

    // ---------- 子件管理（返回 FlowLayout 便于链式） ----------

    public FlowLayout child(Component child) {
        this.adopt(child);
        this.measured = false;
        return this;
    }

    public FlowLayout child(int index, Component child) {
        this.adopt(index, child);
        this.measured = false;
        return this;
    }

    public FlowLayout children(Collection<? extends Component> children) {
        for (Component child : children) {
            this.child(child);
        }
        return this;
    }

    public FlowLayout children(int index, Collection<? extends Component> children) {
        int at = index;
        for (Component child : children) {
            this.child(at++, child);
        }
        return this;
    }

    @Override
    public FlowLayout removeChild(Component child) {
        super.removeChild(child);
        this.measured = false;
        return this;
    }

    /** 清空子件 */
    public FlowLayout clearChildren() {
        for (Component child : List.copyOf(this.children)) {
            this.forget(child);
        }
        this.measured = false;
        return this;
    }

    /** 子件间隙 */
    public FlowLayout gap(int gap) {
        this.gap = gap;
        this.measured = false;
        return this;
    }

    @Override
    public int gap() {
        return this.gap;
    }

    // ---------- 通用属性：返回 FlowLayout 便于链式 ----------

    @Override
    public FlowLayout padding(Insets padding) {
        super.padding(padding);
        return this;
    }

    @Override
    public FlowLayout surface(Surface surface) {
        super.surface(surface);
        return this;
    }

    @Override
    public FlowLayout horizontalAlignment(HorizontalAlignment alignment) {
        super.horizontalAlignment(alignment);
        return this;
    }

    @Override
    public FlowLayout verticalAlignment(VerticalAlignment alignment) {
        super.verticalAlignment(alignment);
        return this;
    }

    @Override
    public FlowLayout positioning(Positioning positioning) {
        super.positioning(positioning);
        return this;
    }

    @Override
    public FlowLayout margins(Insets margins) {
        super.margins(margins);
        return this;
    }

    // ---------- 布局 ----------

    @Override
    protected int determineHorizontalContentSize(Sizing sizing) {
        this.measureContent();
        return this.measuredWidth + this.padding.horizontal();
    }

    @Override
    protected int determineVerticalContentSize(Sizing sizing) {
        this.measureContent();
        return this.measuredHeight + this.padding.vertical();
    }

    @Override
    public void layout(Size space) {
        this.measured = false;
        super.layout(space);
        this.placeChildren();
        this.refreshDrawingOrder();
    }

    /** 内容尺寸 = 流式子件排开后的占位（不含内边距）；一次布局内只量一遍 */
    private void measureContent() {
        if (this.measured) {
            return;
        }
        this.measured = true;
        boolean vertical = this.direction == FlowDirection.VERTICAL;
        int main = 0;
        int cross = 0;
        int count = 0;
        for (Component child : this.children) {
            if (!this.inFlow(child)) {
                continue;
            }
            count++;
            main += this.mainExtent(child, true);
            cross = Math.max(cross, this.crossExtent(child));
        }
        int total = main + (count > 1 ? this.gap * (count - 1) : 0);
        this.measuredWidth = vertical ? cross : total;
        this.measuredHeight = vertical ? total : cross;
    }

    /** 是否占流式空间（绝对 / 相对定位的子件与覆盖层不占） */
    private boolean inFlow(Component child) {
        return child.positioning().isInLayout() && !(child instanceof OverlayContainer);
    }

    /**
     * 子件在主轴上的占位（含外边距）
     *
     * @param measuring true = 量内容尺寸（弹性子件按自身内容算）；
     *                  false = 正式布局（弹性子件由父件分剩余空间，这里不计）
     */
    private int mainExtent(Component child, boolean measuring) {
        boolean vertical = this.direction == FlowDirection.VERTICAL;
        Sizing sizing = vertical ? child.verticalSizing() : child.horizontalSizing();
        Insets margins = child.margins();
        int margin = vertical ? margins.vertical() : margins.horizontal();
        if (sizing.isFlexible() && !measuring) {
            return 0;
        }
        int own;
        if (sizing.method == Sizing.Method.FIXED) {
            own = sizing.value;
        } else {
            // 量内容尺寸期间弹性子件按自身内容算（见 Sizing#apply）
            Size size = base(child).measure();
            own = (vertical ? size.height() : size.width()) + sizing.value;
        }
        return own + margin;
    }

    /** 子件在交叉轴上的占位（含外边距） */
    private int crossExtent(Component child) {
        boolean vertical = this.direction == FlowDirection.VERTICAL;
        Sizing sizing = vertical ? child.horizontalSizing() : child.verticalSizing();
        Insets margins = child.margins();
        int margin = vertical ? margins.horizontal() : margins.vertical();
        int own;
        if (sizing.method == Sizing.Method.FIXED) {
            own = sizing.value;
        } else {
            Size size = base(child).measure();
            own = (vertical ? size.width() : size.height()) + sizing.value;
        }
        return own + margin;
    }

    /** 摆放子件 */
    private void placeChildren() {
        boolean vertical = this.direction == FlowDirection.VERTICAL;
        int contentW = Math.max(0, this.width - this.padding.horizontal());
        int contentH = Math.max(0, this.height - this.padding.vertical());
        int originX = this.x + this.padding.left;
        int originY = this.y + this.padding.top;
        int mainAvail = vertical ? contentH : contentW;
        int crossAvail = vertical ? contentW : contentH;

        List<Component> flow = new ArrayList<>();
        int fixedMain = 0;
        for (Component child : this.children) {
            if (this.inFlow(child)) {
                flow.add(child);
                fixedMain += this.mainExtent(child, false);
            }
        }
        int gaps = flow.size() > 1 ? this.gap * (flow.size() - 1) : 0;
        int remaining = Math.max(0, mainAvail - fixedMain - gaps);

        int cursor = 0;
        for (Component child : flow) {
            BaseComponent component = base(child);
            Sizing mainSizing = vertical ? child.verticalSizing() : child.horizontalSizing();
            Insets margins = child.margins();
            int marginMain = vertical ? margins.vertical() : margins.horizontal();
            int marginCross = vertical ? margins.horizontal() : margins.vertical();
            int extent = mainSizing.isFlexible()
                    ? Math.round(remaining * (mainSizing.value / 100f))
                    : this.mainExtent(child, false);
            int innerMain = Math.max(0, extent - marginMain);
            int innerCross = Math.max(0, crossAvail - marginCross);
            Size box = vertical ? Size.of(innerCross, innerMain) : Size.of(innerMain, innerCross);
            if (mainSizing.isFlexible()) {
                component.layoutInAllocated(box, vertical);
            } else {
                component.layout(box);
            }
            int crossSize = vertical ? component.width() : component.height();
            int offset = vertical
                    ? this.horizontalAlignment.align(innerCross, crossSize)
                    : this.verticalAlignment.align(innerCross, crossSize);
            if (vertical) {
                component.moveTo(originX + margins.left + offset, originY + cursor + margins.top);
            } else {
                component.moveTo(originX + cursor + margins.left, originY + margins.top + offset);
            }
            cursor += extent + this.gap;
        }

        for (Component child : this.children) {
            if (this.inFlow(child)) {
                continue;
            }
            BaseComponent component = base(child);
            Insets margins = child.margins();
            if (child instanceof OverlayContainer) {
                // 覆盖层：盖住本组件整个外框（含内边距区域）
                component.layout(Size.of(this.width, this.height));
                component.moveTo(this.x, this.y);
                continue;
            }
            Positioning positioning = child.positioning();
            component.layout(Size.of(
                    Math.max(0, contentW - margins.horizontal()),
                    Math.max(0, contentH - margins.vertical())));
            int px = positioning.type == Positioning.Type.ABSOLUTE
                    ? positioning.x
                    : Math.round(contentW * positioning.x / 100f);
            int py = positioning.type == Positioning.Type.ABSOLUTE
                    ? positioning.y
                    : Math.round(contentH * positioning.y / 100f);
            component.moveTo(originX + margins.left + px, originY + margins.top + py);
        }
    }
}

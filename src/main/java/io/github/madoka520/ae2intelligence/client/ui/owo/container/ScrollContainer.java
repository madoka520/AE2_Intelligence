package io.github.madoka520.ae2intelligence.client.ui.owo.container;

import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Component;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.LayoutState;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIDrawContext;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Size;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;
import net.minecraft.util.Mth;

/**
 * 滚动容器（与 owo 同名）：子件在一个方向上可以比容器高（宽），超出部分裁掉；
 * 鼠标滚轮 / 拖动细滚动条改变偏移。子件在滚动轴上不限尺寸，容器只按自身的尺寸策略定外观。
 * <p>
 * 两个偏移量：{@code scrollOffset} 是目标位（每帧钳在 0..maxScroll——子件重建瞬间内容高度塌 0
 * 会把它拽回 0，业务侧靠"重建前捕获、重建后恢复"处理），{@code currentScrollPosition} 是
 * 渲染用的动画位，逐帧追目标位。
 */
public class ScrollContainer<C extends Component> extends WrappingParentComponent<C> {

    /** 滚动方向 */
    public enum ScrollDirection {
        VERTICAL, HORIZONTAL
    }

    /** 滚动条显示策略 */
    public enum Scrollbar {
        ON, OFF, AUTO
    }

    /** 滚动条占的宽度（像素；画出来的是其中 4px 的把手） */
    public static final int SCROLLBAR_THICCNESS = 6;

    /** 目标偏移 */
    protected double scrollOffset = 0;

    /** 渲染用动画位 */
    protected double currentScrollPosition = 0;

    /** 最大偏移（内容尺寸 - 可视尺寸，不小于 0） */
    protected int maxScroll = 0;

    /** 子件在滚动轴上的尺寸 */
    protected int childSize = 0;

    /** 滚轮一格滚多少像素 */
    protected int scrollStep = 20;

    /** 滚动条显示策略 */
    protected Scrollbar scrollbar = Scrollbar.AUTO;

    /** 正在拖滚动条 */
    protected boolean scrollbaring = false;

    /** 拖动滚动条时鼠标到把手起点的距离 */
    protected double scrollbarDragOffset = 0;

    /** 方向 */
    protected final ScrollDirection direction;

    protected ScrollContainer(ScrollDirection direction, Sizing horizontalSizing, Sizing verticalSizing, C child) {
        super(horizontalSizing, verticalSizing, child);
        this.direction = direction;
    }

    /** 滚到指定偏移（动画位一起钉住，不播回弹；下一帧仍会钳位） */
    public ScrollContainer<C> scrollTo(double offset) {
        this.scrollOffset = offset;
        this.currentScrollPosition = offset;
        return this;
    }

    /** 滚到让某个子件可见 */
    public ScrollContainer<C> scrollTo(Component target) {
        BaseComponent component = base(target);
        if (this.direction == ScrollDirection.VERTICAL) {
            this.scrollTo(this.scrollOffset + component.y() - this.y - this.padding.top);
        } else {
            this.scrollTo(this.scrollOffset + component.x() - this.x - this.padding.left);
        }
        return this;
    }

    /** 滚轮一格滚多少像素 */
    public ScrollContainer<C> scrollStep(int scrollStep) {
        this.scrollStep = scrollStep;
        return this;
    }

    public int scrollStep() {
        return this.scrollStep;
    }

    /** 滚动条显示策略 */
    public ScrollContainer<C> scrollbar(Scrollbar scrollbar) {
        this.scrollbar = scrollbar;
        return this;
    }

    public Scrollbar scrollbar() {
        return this.scrollbar;
    }

    // ---------- 布局 ----------

    /** 子件在滚动轴上不限尺寸，按当前偏移摆放 */
    @Override
    protected void placeChild() {
        if (this.child == null) {
            return;
        }
        BaseComponent component = base(this.child);
        boolean vertical = this.direction == ScrollDirection.VERTICAL;
        int innerW = Math.max(0, this.width - this.padding.horizontal());
        int innerH = Math.max(0, this.height - this.padding.vertical());
        component.layout(vertical ? Size.of(innerW, LayoutState.LARGE) : Size.of(LayoutState.LARGE, innerH));
        this.childSize = vertical ? component.height() : component.width();
        this.maxScroll = Math.max(0, this.childSize - (vertical ? innerH : innerW));
        this.scrollOffset = Mth.clamp(this.scrollOffset, 0, this.maxScroll);
        this.currentScrollPosition = Mth.clamp(this.currentScrollPosition, 0, this.maxScroll);
        component.moveTo(this.childMountX(), this.childMountY());
    }

    @Override
    protected int childMountX() {
        return this.x + this.padding.left
                - (this.direction == ScrollDirection.HORIZONTAL ? (int) this.currentScrollPosition : 0);
    }

    @Override
    protected int childMountY() {
        return this.y + this.padding.top
                - (this.direction == ScrollDirection.VERTICAL ? (int) this.currentScrollPosition : 0);
    }

    /** 动画位逐帧追目标位 */
    @Override
    public void update(float delta, int mouseX, int mouseY) {
        super.update(delta, mouseX, mouseY);
        if (this.scrollbaring) {
            return;
        }
        double diff = this.scrollOffset - this.currentScrollPosition;
        if (Math.abs(diff) < 0.5) {
            this.currentScrollPosition = this.scrollOffset;
        } else {
            this.currentScrollPosition += diff * 0.5;
        }
    }

    // ---------- 绘制 ----------

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTicks, float delta) {
        this.surface.draw(context, this);
        context.enableScissor(this.x, this.y, this.x + this.width, this.y + this.height);
        try {
            for (Component child : this.drawingOrder()) {
                child.draw(context, mouseX, mouseY, partialTicks, delta);
            }
        } finally {
            context.disableScissor();
        }
        if (this.maxScroll > 0 && this.scrollbar != Scrollbar.OFF) {
            this.drawScrollbar(context, mouseX, mouseY);
        }
    }

    /** 细滚动条：右缘（横向滚动条在下缘）4px 宽的半透明白把手 + 更淡的轨道 */
    protected void drawScrollbar(OwoUIDrawContext context, int mouseX, int mouseY) {
        boolean vertical = this.direction == ScrollDirection.VERTICAL;
        int color = this.scrollbaring || this.isInScrollbar(mouseX, mouseY) ? 0xC0FFFFFF : 0x70FFFFFF;
        int start = this.thumbStart();
        int length = this.thumbLength();
        if (vertical) {
            int bx = this.x + this.width - 4;
            context.fill(bx, this.y, bx + 4, this.y + this.height, 0x28000000);
            context.fill(bx, start, bx + 4, start + length, color);
        } else {
            int by = this.y + this.height - 4;
            context.fill(this.x, by, this.x + this.width, by + 4, 0x28000000);
            context.fill(start, by, start + length, by + 4, color);
        }
    }

    /** 滚动轴上的可视长度 */
    private int trackLength() {
        return this.direction == ScrollDirection.VERTICAL
                ? Math.max(0, this.height - this.padding.vertical())
                : Math.max(0, this.width - this.padding.horizontal());
    }

    /** 把手长度：按可视 / 内容比例，不短于 10px */
    private int thumbLength() {
        int track = this.trackLength();
        int length = (int) ((long) track * track / Math.max(1, this.childSize));
        return Mth.clamp(length, Math.min(10, track), track);
    }

    /** 把手起点（屏幕坐标） */
    private int thumbStart() {
        boolean vertical = this.direction == ScrollDirection.VERTICAL;
        int trackStart = vertical ? this.y + this.padding.top : this.x + this.padding.left;
        int travel = this.trackLength() - this.thumbLength();
        return trackStart + (this.maxScroll == 0
                ? 0
                : (int) ((double) travel * this.currentScrollPosition / this.maxScroll));
    }

    /** 点是否在滚动条上 */
    protected boolean isInScrollbar(double mouseX, double mouseY) {
        if (this.maxScroll <= 0) {
            return false;
        }
        return this.direction == ScrollDirection.VERTICAL
                ? mouseX >= this.x + this.width - SCROLLBAR_THICCNESS
                : mouseY >= this.y + this.height - SCROLLBAR_THICCNESS;
    }

    // ---------- 输入 ----------

    /** 滚轮：能滚就消费 */
    @Override
    public boolean onMouseScroll(double mouseX, double mouseY, double amount) {
        if (this.maxScroll <= 0) {
            return false;
        }
        this.scrollBy(-amount * this.scrollStep, true, true);
        return true;
    }

    /**
     * 滚动一段距离
     *
     * @param animate true = 动画位追过去；false = 立刻到位
     * @param clamp   true = 钳在 0..maxScroll
     */
    protected void scrollBy(double offset, boolean animate, boolean clamp) {
        double target = this.scrollOffset + offset;
        this.scrollOffset = clamp ? Mth.clamp(target, 0, this.maxScroll) : target;
        if (!animate) {
            this.currentScrollPosition = this.scrollOffset;
        }
    }

    /** 按在滚动条上 = 开始拖动；否则先交给子件，再走自己的按下事件 */
    @Override
    public boolean onMouseDown(double mouseX, double mouseY, int button) {
        if (button == 0 && this.isInScrollbar(mouseX, mouseY)) {
            this.scrollbaring = true;
            this.scrollbarDragOffset = (this.direction == ScrollDirection.VERTICAL ? mouseY : mouseX)
                    - this.thumbStart();
            return true;
        }
        return super.onMouseDown(mouseX, mouseY, button);
    }

    /** 拖滚动条 */
    @Override
    public boolean onMouseDrag(double mouseX, double mouseY, double dragX, double dragY, int button) {
        if (!this.scrollbaring) {
            return super.onMouseDrag(mouseX, mouseY, dragX, dragY, button);
        }
        boolean vertical = this.direction == ScrollDirection.VERTICAL;
        int trackStart = vertical ? this.y + this.padding.top : this.x + this.padding.left;
        int position = (int) ((vertical ? mouseY : mouseX) - this.scrollbarDragOffset) - trackStart;
        int travel = this.trackLength() - this.thumbLength();
        this.scrollOffset = travel <= 0
                ? 0
                : Mth.clamp((double) position * this.maxScroll / travel, 0, this.maxScroll);
        this.currentScrollPosition = this.scrollOffset;
        return true;
    }

    /** 松开：结束拖滚动条 */
    @Override
    public boolean onMouseUp(double mouseX, double mouseY, int button) {
        boolean was = this.scrollbaring;
        this.scrollbaring = false;
        return was;
    }
}

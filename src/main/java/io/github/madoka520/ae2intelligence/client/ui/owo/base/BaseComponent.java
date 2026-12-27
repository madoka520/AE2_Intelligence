package io.github.madoka520.ae2intelligence.client.ui.owo.base;

import io.github.madoka520.ae2intelligence.client.ui.owo.core.Component;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Insets;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.LayoutState;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIDrawContext;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.ParentComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Positioning;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Size;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.event.MouseDown;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.event.MouseEnter;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.event.MouseLeave;
import io.github.madoka520.ae2intelligence.client.ui.owo.util.EventSource;
import io.github.madoka520.ae2intelligence.client.ui.owo.util.FocusHandler;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 组件基类（与 owo 同名）：位置 / 尺寸 / 尺寸策略 / 外边距 / 定位 / 层级 / tooltip / 三个鼠标事件，
 * 以及"在给定空间里定尺寸"的布局入口。叶子组件只需要实现 {@link #draw}；容器接着扩展
 * {@link BaseParentComponent}。
 * <p>
 * 布局约定：父件先定自己的尺寸，再把"内容区里扣掉这个子件外边距后"的空间交给子件的
 * {@link #layout(Size)}，子件据此算出自己的 width / height；最后父件写入子件的 x / y。
 */
public abstract class BaseComponent implements Component {

    @Nullable
    protected ParentComponent parent;

    /** 左上角 x（屏幕坐标；由父件布局时写入） */
    protected int x;

    /** 左上角 y */
    protected int y;

    /** 宽 */
    protected int width;

    /** 高 */
    protected int height;

    /** 外边距 */
    protected Insets margins = Insets.none();

    /** 定位方式 */
    protected Positioning positioning = Positioning.layout();

    /** 水平尺寸策略 */
    protected Sizing horizontalSizing = Sizing.content();

    /** 垂直尺寸策略 */
    protected Sizing verticalSizing = Sizing.content();

    /** 绘制层级 */
    protected int zIndex = 0;

    /** 标识（业务自己用，布局不看） */
    protected String id = "";

    /** tooltip 文字行 */
    protected List<net.minecraft.network.chat.Component> tooltip = List.of();

    /** 鼠标按下事件 */
    protected final EventSource<MouseDown> mouseDownEvents = new EventSource<>();

    /** 鼠标移入事件 */
    protected final EventSource<MouseEnter> mouseEnterEvents = new EventSource<>();

    /** 鼠标移出事件 */
    protected final EventSource<MouseLeave> mouseLeaveEvents = new EventSource<>();

    /** 只有根节点持有：整棵树共用的焦点管理器 */
    @Nullable
    private FocusHandler rootFocusHandler;

    private boolean focused;

    @Override
    public ParentComponent parent() {
        return this.parent;
    }

    @Override
    public FocusHandler focusHandler() {
        if (this.parent != null) {
            return this.parent.focusHandler();
        }
        if (this.rootFocusHandler == null) {
            this.rootFocusHandler = new FocusHandler();
        }
        return this.rootFocusHandler;
    }

    /** 根节点专用：由适配器设置整棵树共用的焦点管理器 */
    public void rootFocusHandler(FocusHandler handler) {
        this.rootFocusHandler = handler;
    }

    @Override
    public BaseComponent positioning(Positioning positioning) {
        this.positioning = positioning;
        return this;
    }

    @Override
    public Positioning positioning() {
        return this.positioning;
    }

    @Override
    public BaseComponent margins(Insets margins) {
        this.margins = margins;
        return this;
    }

    @Override
    public Insets margins() {
        return this.margins;
    }

    @Override
    public Component horizontalSizing(Sizing sizing) {
        this.horizontalSizing = sizing;
        return this;
    }

    @Override
    public Sizing horizontalSizing() {
        return this.horizontalSizing;
    }

    @Override
    public Component verticalSizing(Sizing sizing) {
        this.verticalSizing = sizing;
        return this;
    }

    @Override
    public Sizing verticalSizing() {
        return this.verticalSizing;
    }

    @Override
    public String id() {
        return this.id;
    }

    @Override
    public Component id(String id) {
        this.id = id;
        return this;
    }

    @Override
    public int zIndex() {
        return this.zIndex;
    }

    @Override
    public Component zIndex(int zIndex) {
        this.zIndex = zIndex;
        return this;
    }

    @Override
    public List<net.minecraft.network.chat.Component> tooltip() {
        return this.tooltip;
    }

    @Override
    public Component tooltip(List<net.minecraft.network.chat.Component> tooltip) {
        this.tooltip = tooltip;
        return this;
    }

    @Override
    public EventSource<MouseDown> mouseDown() {
        return this.mouseDownEvents;
    }

    @Override
    public EventSource<MouseEnter> mouseEnter() {
        return this.mouseEnterEvents;
    }

    @Override
    public EventSource<MouseLeave> mouseLeave() {
        return this.mouseLeaveEvents;
    }

    /** 鼠标按下：通知本组件的监听器（有任何一个处理了就算处理；没处理由适配器继续向父件冒泡） */
    @Override
    public boolean onMouseDown(double mouseX, double mouseY, int button) {
        boolean handled = false;
        for (MouseDown listener : this.mouseDownEvents.listeners()) {
            handled |= listener.onMouseDown(mouseX, mouseY, button);
        }
        return handled;
    }

    /** 鼠标移入：通知监听器（适配器在悬停目标变化时调用） */
    public void emitMouseEnter() {
        for (MouseEnter listener : this.mouseEnterEvents.listeners()) {
            listener.onMouseEnter();
        }
    }

    /** 鼠标移出：通知监听器（适配器在悬停目标变化时调用） */
    public void emitMouseLeave() {
        for (MouseLeave listener : this.mouseLeaveEvents.listeners()) {
            listener.onMouseLeave();
        }
    }

    /** 挂到父件上（加入容器时调用；坐标是占位的，布局时才真正定位） */
    public void mount(ParentComponent parent, int x, int y) {
        this.parent = parent;
        this.x = x;
        this.y = y;
    }

    /** 从父件上摘掉 */
    public void dismount(DismountReason reason) {
        this.parent = null;
    }

    /** 父件布局时写入位置 */
    public void moveTo(int x, int y) {
        this.x = x;
        this.y = y;
    }

    /** 每帧一次（布局之前）：需要随时间推进的子类覆写 */
    public void update(float delta, int mouseX, int mouseY) {
    }

    /** 焦点变化（适配器经焦点管理器调用；搜索框等覆写） */
    public void setFocused(boolean focused) {
        this.focused = focused;
    }

    /** 是否持有焦点 */
    public boolean isFocused() {
        return this.focused;
    }

    /**
     * 在给定空间里定自己的尺寸（不含外边距）。容器覆写时先调 super 定尺寸、再摆放子件。
     *
     * @param space 父件内容区里扣掉本组件外边距后的空间
     */
    public void layout(Size space) {
        this.width = this.horizontalSizing.apply(
                this.determineHorizontalContentSize(this.horizontalSizing),
                Math.max(0, space.width() - this.margins.horizontal()));
        this.height = this.verticalSizing.apply(
                this.determineVerticalContentSize(this.verticalSizing),
                Math.max(0, space.height() - this.margins.vertical()));
    }

    /**
     * 父件已经按百分比分好主轴空间时用：本轴不再乘一次百分比，直接取满给定空间
     * （否则 fill(50) 会被乘两次）。
     *
     * @param verticalMain true = 主轴是竖直方向
     */
    public final void layoutInAllocated(Size space, boolean verticalMain) {
        Sizing saved = verticalMain ? this.verticalSizing : this.horizontalSizing;
        Sizing full = Sizing.fixed(verticalMain ? Math.max(0, space.height()) : Math.max(0, space.width()));
        if (verticalMain) {
            this.verticalSizing = full;
        } else {
            this.horizontalSizing = full;
        }
        try {
            this.layout(space);
        } finally {
            if (verticalMain) {
                this.verticalSizing = saved;
            } else {
                this.horizontalSizing = saved;
            }
        }
    }

    /**
     * 量内容尺寸：给一块足够大的空间走一遍布局再读结果（量期间 fill / expand 按内容算）。
     * 只用来读宽高——坐标还是旧的，调用方随后会正式布局。
     */
    public final Size measure() {
        LayoutState.enterMeasure();
        try {
            this.layout(Size.of(LayoutState.LARGE, LayoutState.LARGE));
        } finally {
            LayoutState.exitMeasure();
        }
        return Size.of(this.width, this.height);
    }

    /** 水平内容尺寸（叶子没有内容 = 0；文字标签 = 字宽；容器 = 子件排开后的尺寸） */
    protected int determineHorizontalContentSize(Sizing sizing) {
        return 0;
    }

    /** 垂直内容尺寸 */
    protected int determineVerticalContentSize(Sizing sizing) {
        return 0;
    }

    /** 画自己（不含 tooltip：适配器在整棵树画完后统一画） */
    public abstract void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTicks, float delta);

    @Override
    public int x() {
        return this.x;
    }

    @Override
    public int y() {
        return this.y;
    }

    @Override
    public int width() {
        return this.width;
    }

    @Override
    public int height() {
        return this.height;
    }
}

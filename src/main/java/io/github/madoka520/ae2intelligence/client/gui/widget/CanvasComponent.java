package io.github.madoka520.ae2intelligence.client.gui.widget;

import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 可平移/缩放的画布组件（通用，与业务无关）：持有一份视口状态（平移/缩放），
 * 把挂载的 {@link Content} 绘制在视口坐标系里，并统一接管
 * 拖拽平移 / 滚轮缩放 / 点击仲裁 三类输入。
 * <p>
 * 输入由所属屏幕以全屏坐标直接路由到本组件的公共方法（不依赖框架事件派发）：
 * 视口内的点击先交给内容（{@link Content#onMouseClicked}，命中节点等内容元素时消费），
 * 未命中则进入拖拽平移——<b>平移增量完全不钳制</b>，内容可以拖出到视口外的任意位置。
 * 缩放以视口中心为锚点（0.5~2.5 倍）。
 * <p>
 * 坐标服务：内容坐标（逻辑像素）→ 全屏坐标 的换算经 {@link #toScreenX} 与
 * origin/pan/zoom 访问器；纵向几何（如树的层级级距）由内容自持，不强制线性映射。
 */
public class CanvasComponent extends BaseComponent {

    /** 画在画布上的内容：每帧绘制 + 点击仲裁（树组件等实现） */
    public interface Content {

        /** 每帧绘制（坐标换算与 tooltip 透传都经画布） */
        void draw(OwoUIDrawContext context, CanvasComponent canvas, int mouseX, int mouseY);

        /**
         * 全屏坐标的点击：命中内容元素（节点/行内选项）返回 true（已消费）；
         * false = 空白处（画布随即进入拖拽平移）
         */
        boolean onMouseClicked(double gx, double gy, int button);
    }

    /** 视口状态（缩放/平移）：内容重建时携带，保持视口不跳 */
    public record ViewState(double zoom, int panX, int panY) {
    }

    /** 缩放上下限 */
    private static final double ZOOM_MIN = 0.5;
    private static final double ZOOM_MAX = 2.5;

    @Nullable
    private Content content;
    private final int viewWidth;
    private final int viewHeight;
    private double zoom = 1.0;
    private int panX;
    private int panY;
    /** 拖拽平移进行中（业务侧据此区分"画布拖动"与其它左键拖拽，如查看器拖放） */
    private boolean dragging;
    private double lastDragX;
    private double lastDragY;

    /** 画布尺寸固定（= 视口大小）；内容由 {@link #setContent} 挂载 */
    public CanvasComponent(int viewWidth, int viewHeight) {
        this.viewWidth = viewWidth;
        this.viewHeight = viewHeight;
        this.sizing(Sizing.fixed(viewWidth), Sizing.fixed(viewHeight));
    }

    /** 挂载内容（树等）；内容经画布取坐标、写 tooltip、收点击 */
    public void setContent(@Nullable Content content) {
        this.content = content;
    }

    public int viewWidth() {
        return this.viewWidth;
    }

    public int viewHeight() {
        return this.viewHeight;
    }

    public double zoom() {
        return this.zoom;
    }

    public int panX() {
        return this.panX;
    }

    public int panY() {
        return this.panY;
    }

    /** 组件原点 X（内容坐标换算的基准之一） */
    public int originX() {
        return this.x;
    }

    /** 组件原点 Y（内容坐标换算的基准之一） */
    public int originY() {
        return this.y;
    }

    /** 内容 X（逻辑像素）→ 全屏 X：× 缩放 + 平移 + 组件原点 */
    public int toScreenX(double contentX) {
        return this.x + (int) Math.round(contentX * this.zoom) + this.panX;
    }

    // ---------- 输入（屏幕以全屏坐标调用） ----------

    /** 全屏坐标是否落在本组件视口内 */
    public boolean isInsideView(double gx, double gy) {
        return gx >= this.x && gx < this.x + this.viewWidth
                && gy >= this.y && gy < this.y + this.viewHeight;
    }

    /**
     * 视口内的点击：内容先消费（节点事件），空白处进入拖拽平移；
     * 视口外返回 false（交回屏幕走常规派发）
     */
    public boolean mouseClicked(double gx, double gy, int button) {
        if (!this.isInsideView(gx, gy)) {
            return false;
        }
        if (this.content != null && this.content.onMouseClicked(gx, gy, button)) {
            return true;
        }
        this.dragging = true;
        this.lastDragX = gx;
        this.lastDragY = gy;
        return true;
    }

    /** 拖拽平移进行中：按鼠标增量移动视口；未在拖拽时返回 false（交回屏幕） */
    public boolean mouseDragged(double gx, double gy) {
        if (!this.dragging) {
            return false;
        }
        this.panBy(gx - this.lastDragX, gy - this.lastDragY);
        this.lastDragX = gx;
        this.lastDragY = gy;
        return true;
    }

    /** 松开鼠标：结束拖拽平移（无论落点在哪都复位标记） */
    public void mouseReleased() {
        this.dragging = false;
    }

    /** 拖拽平移进行中 */
    public boolean isDragging() {
        return this.dragging;
    }

    /** 视口内滚轮 = 以视口中心为锚点缩放；视口外返回 false */
    public boolean mouseScrolled(double gx, double gy, double scrollDelta) {
        if (!this.isInsideView(gx, gy)) {
            return false;
        }
        this.zoomBy(scrollDelta);
        return true;
    }

    // ---------- 视口操作 ----------

    /** 平移（增量），不限边界，可自由拖动到任意位置（内容的一部分拖出画面是允许的） */
    public void panBy(double deltaX, double deltaY) {
        this.panX += (int) deltaX;
        this.panY += (int) deltaY;
    }

    /** 缩放以视口中心为锚点。档位取整到 1/8 步进（12.5%：100/87.5/75/…/50）——
     *  这些档位 16×zoom 恒为整数，贴图/查看器渲染器拿到的都是整像素尺寸，
     *  非整档的半像素采样丢边（右/下露缝）从源头消失（用户方案：禁止乱档） */
    public void zoomBy(double scrollDelta) {
        double oldZoom = this.zoom;
        double raw = this.zoom * (scrollDelta > 0 ? 1.1 : 0.9);
        // 朝滚动方向停靠到下一个 1/8 档（连续滚动逐档走，不跳档）
        double step = 1.0 / 8.0;
        double snapped = scrollDelta > 0
                ? Math.ceil((raw - 1e-9) / step) * step
                : Math.floor((raw + 1e-9) / step) * step;
        this.zoom = Math.max(ZOOM_MIN, Math.min(ZOOM_MAX, Math.round(snapped * 8) / 8.0));
        if (this.zoom == oldZoom) {
            return;
        }
        // 保持视口中心对应的内容点不动
        double centerContentX = (this.viewWidth / 2.0 - this.panX) / oldZoom;
        double centerContentY = (this.viewHeight / 2.0 - this.panY) / oldZoom;
        this.panX = (int) (this.viewWidth / 2.0 - centerContentX * this.zoom);
        this.panY = (int) (this.viewHeight / 2.0 - centerContentY * this.zoom);
    }

    /** 直接设置视口（缩放钳制到上下限内，并停靠到 1/8 档——与滚轮同 ladder；
     *  fit 类调用向下取整，保证"恰好放进视口"不被向上取整撑爆） */
    public void setViewport(double zoom, int panX, int panY) {
        this.zoom = Math.max(ZOOM_MIN, Math.min(ZOOM_MAX, Math.floor(zoom * 8) / 8.0));
        this.panX = panX;
        this.panY = panY;
    }

    /** 内容居中（内容中心对齐视口中心），用于初始定位 */
    public void centerContent(int contentWidth, int contentHeight) {
        this.panX = (this.viewWidth - contentWidth) / 2;
        this.panY = (this.viewHeight - contentHeight) / 2;
    }

    /** 导出当前视口（缩放/平移） */
    public ViewState viewState() {
        return new ViewState(this.zoom, this.panX, this.panY);
    }

    /** 恢复视口（组件重建时携带旧视口，避免跳回居中） */
    public void applyViewState(ViewState state) {
        this.setViewport(state.zoom(), state.panX(), state.panY());
    }

    /** 内容写 tooltip（透传给 owo 组件 tooltip） */
    public void setTooltip(List<Component> lines) {
        this.tooltip(lines);
    }

    /** 每帧绘制入口：只画内容（画布自身无底色/边框，由所属界面负责） */
    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        if (this.content != null) {
            this.content.draw(context, this, mouseX, mouseY);
        }
    }
}

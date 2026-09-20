package io.github.madoka520.ae2intelligence.client.ui;

import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;

/**
 * 加载动画组件：经典 <b>12 点彗尾旋转指示器</b>（iOS UIActivityIndicator 同构，
 * 2026-09-19 用户定稿"换一个好看一点的"后替换自研的"圆环之理"星座动画——后者
 * 大部分周期故意静止，用户实锤"不会动"；被否决规格 docs/loading-analysis/final/
 * FINAL_SPEC.md 转为历史档案，勿再照它实现）。
 * <p>
 * 形态：12 个方点等角排成圆环，相位随时间连续推进（一圈 {@link #ROTATE_MS}）；
 * 每个点的亮度 = 头部相位落后量的线性衰减——头点最亮（青白）、身后 {@link #TRAIL}
 * 个点渐暗成彗尾、其余点保持底亮度（隐约可见的基环）。连续相位衰减比 iOS 的
 * 分档延迟更平滑，像素方点与 fill 渲染管线天然匹配。
 * <p>
 * 范式同 {@link GlyphSlotButton}：自绘无子件组件，System.currentTimeMillis() 驱动，
 * 挂载常驻（树画布中央），显隐经 {@link #setLoading(boolean)} 组件自管。
 */
public class LoadingIndicator extends BaseComponent {

    /** 环上点数（12 = 每 30° 一个，iOS 同构） */
    private static final int DOTS = 12;
    /** 旋转一圈时长（毫秒） */
    private static final long ROTATE_MS = 1000;
    /** 彗尾长度（点数，含头） */
    private static final int TRAIL = 5;
    /** 基环亮度（无彗尾经过时保持隐约可见，锚定圆环形状） */
    private static final float BASE_ALPHA = 0.13f;
    /** 彗尾体色（主题青）与头点色（青白） */
    private static final int TRAIL_COLOR = 0x00E5D0;
    private static final int HEAD_COLOR = 0xBFFFF6;

    /** 默认尺寸（方环指示器；预览屏另行传三档尺寸） */
    public static final int DEFAULT_W = 64;
    public static final int DEFAULT_H = 64;

    /** 加载状态（true=绘制；false=常驻不绘制） */
    private boolean loading = true;
    private long cycleStart = System.currentTimeMillis();

    public LoadingIndicator() {
        this(DEFAULT_W, DEFAULT_H);
    }

    /** @param w 宽 @param h 高（环取 min(w,h) 内切） */
    public LoadingIndicator(int w, int h) {
        this.sizing(Sizing.fixed(w), Sizing.fixed(h));
    }

    /** 加载状态开关：屏幕在首棵树数据到达时关掉即可，显隐归组件自管（挂载常驻）。
     *  重新置 true 时从新一轮旋转开始。 */
    public void setLoading(boolean loading) {
        if (loading && !this.loading) {
            this.cycleStart = System.currentTimeMillis();
        }
        this.loading = loading;
    }

    /** 是否处于加载态（屏幕层守卫用：加载期间不显示"（空）"占位提示） */
    public boolean isLoading() {
        return this.loading;
    }

    /** 非加载态不再占据包围盒：owo 的 tooltip 候选链按 isInBoundingBox 几何遍历
     *  （不看不画不画）——不可见（loading=false，draw 直接返回）的组件包围盒
     *  若仍参与候选，会盖住树画布正中央节点的悬停提示（画布 tooltip 被链截断，
     *  2026-09-18 用户实锤"鼠标移动到节点上的提示没了"） */
    @Override
    public boolean isInBoundingBox(double x, double y) {
        return this.loading && super.isInBoundingBox(x, y);
    }

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        if (!this.loading) {
            return;
        }
        double radius = Math.min(this.width, this.height) / 2.0 - 3;
        if (radius < 3) {
            return;
        }
        int dotPx = Math.max(2, (int) Math.round(radius * 0.16));
        int cx = this.x + this.width / 2;
        int cy = this.y + this.height / 2;
        // 头部相位（连续值 0..12）：随时间匀速推进，每点亮度按"落后量"连续衰减
        double head = (System.currentTimeMillis() - this.cycleStart) % ROTATE_MS
                / (double) ROTATE_MS * DOTS;
        for (int k = 0; k < DOTS; k++) {
            double angle = Math.PI * 2 * k / DOTS - Math.PI / 2;
            int px = cx + (int) Math.round(radius * Math.cos(angle));
            int py = cy + (int) Math.round(radius * Math.sin(angle));
            double behind = (head - k + DOTS) % DOTS;   // 本点落后头部多少（0=头）
            float a;
            int color;
            if (behind < TRAIL) {
                a = 1.0f - (float) (behind / TRAIL);   // 头 1.0 → 尾部渐灭
                a = BASE_ALPHA + (1.0f - BASE_ALPHA) * a;
                color = behind < 1.0 ? HEAD_COLOR : TRAIL_COLOR;
            } else {
                a = BASE_ALPHA;
                color = TRAIL_COLOR;
            }
            int off = dotPx / 2;
            context.fill(px - off, py - off, px - off + dotPx, py - off + dotPx,
                    io.github.madoka520.ae2intelligence.client.ui.Argb.alpha(color, a));
        }
    }
}

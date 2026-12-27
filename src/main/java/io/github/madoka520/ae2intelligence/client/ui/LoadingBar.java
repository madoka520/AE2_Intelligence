package io.github.madoka520.ae2intelligence.client.ui;

import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIDrawContext;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;

/**
 * 加载进度条（合成树首开空窗的过渡指示器，2026-12-21 取代旧的彗尾点环——点环从开屏到
 * 树数据到齐常常只有两三帧，每次露头都是同一个起始姿势，看上去就是一张不动的图）。
 * <p>
 * 两种状态：
 * <ul>
 * <li><b>进度未知</b>（等服务端算树）：轨道里一道流光自左向右循环，表示"还活着"；</li>
 * <li><b>进度已知</b>（数据到齐后的分帧处理）：按 {@link #setProgress} 填充——尾部淡、
 * 头段实，前沿一道亮边。</li>
 * </ul>
 * {@link #finish()} 之后轨道以满格<b>淡出</b>（{@link #FADE_MS}）：不拖慢树出现，又让
 * "走完"看得见。轨道外四角是角标（只画四角的 L 形短线），与面板的细线几何同一语言。
 * <p>
 * 范式同 {@link GlyphSlotButton}：自绘无子件，System.currentTimeMillis() 驱动，挂载常驻
 * （树画布中央），显隐经 {@link #setLoading(boolean)} 组件自管。取色实时取自 {@link UiStyle}
 * （配色主题切换后不用重建）。
 */
public class LoadingBar extends BaseComponent {

    /** 组件尺寸：轨道居中，四周留出角标的位置 */
    public static final int WIDTH = 168;
    public static final int HEIGHT = 14;
    /** 轨道（进度条本体）尺寸 */
    private static final int TRACK_W = 160;
    private static final int TRACK_H = 6;
    /** 四角角标的臂长 / 离轨道的间隙 */
    private static final int ARM = 3;
    private static final int GAP = 1;
    /** 进度未知时流光走一趟的时长（毫秒） */
    private static final long SWEEP_MS = 1100;
    /** 流光的半宽（像素，三角渐变） */
    private static final int BAND_HALF = 12;
    /** 走完后的淡出时长（毫秒） */
    private static final long FADE_MS = 220;
    /** 已知进度时头段的长度（像素） */
    private static final int HEAD_PX = 12;

    /** 加载状态（true=绘制；false=常驻不绘制） */
    private boolean loading = true;
    /** 进度 0..1；负数 = 未知 */
    private float progress = -1f;
    /** 走完后的淡出进行中 */
    private boolean fading;
    private long fadeStart;
    /** 本轮加载的开始时刻（流光相位从这里起算） */
    private long bornAt = System.currentTimeMillis();

    public LoadingBar() {
        this.sizing(Sizing.fixed(WIDTH), Sizing.fixed(HEIGHT));
    }

    /** 加载状态开关：开 = 从头开始（进度回到未知）；关 = 立即消失（正在淡出的不受影响） */
    public void setLoading(boolean loading) {
        if (loading) {
            if (!this.loading) {
                this.bornAt = System.currentTimeMillis();
            }
            this.progress = -1f;
            this.fading = false;
        }
        this.loading = loading;
    }

    /** 是否处于加载态（屏幕层守卫用：加载期间不显示"（空）"占位提示）；淡出期间不算 */
    public boolean isLoading() {
        return this.loading;
    }

    /** 设置已知进度（0..1）；负数 = 回到未知 */
    public void setProgress(float progress) {
        this.progress = progress;
    }

    /** 走完：满格并开始淡出（没在加载 = 无事发生） */
    public void finish() {
        if (!this.loading) {
            return;
        }
        this.loading = false;
        this.progress = 1f;
        this.fading = true;
        this.fadeStart = System.currentTimeMillis();
    }

    /** 淡出期间纯绘制不占位：盖在树节点上时不挡它们的悬停/提示 */
    @Override
    public boolean isInBoundingBox(double x, double y) {
        return this.loading && super.isInBoundingBox(x, y);
    }

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        if (!this.loading && !this.fading) {
            return;
        }
        float alpha = 1f;
        if (this.fading) {
            alpha = 1f - (System.currentTimeMillis() - this.fadeStart) / (float) FADE_MS;
            if (alpha <= 0f) {
                this.fading = false;
                return;
            }
        }
        // 淡出时盖在已落屏的树上：树节点的物品模型写 3D 深度（z 150~166），2D 填充不抬到
        // 其上会被图标穿透压住——抬到树区悬浮件层（300，同检查卡；tooltip 400 仍在其上）
        var pose = context.pose();
        pose.pushPose();
        pose.translate(0, 0, 300);
        try {
            this.paint(context, alpha);
        } finally {
            pose.popPose();
        }
    }

    private void paint(OwoUIDrawContext context, float alpha) {
        int tx = this.x + (WIDTH - TRACK_W) / 2;
        int ty = this.y + (HEIGHT - TRACK_H) / 2;

        // 四角角标：只画四角的 L 形短线（左上角向右下伸，其余镜像）
        int bracket = Argb.alpha(UiStyle.flux(), 0.9f * alpha);
        int left = tx - GAP - 1;
        int right = tx + TRACK_W + GAP;
        int top = ty - GAP - 1;
        int bottom = ty + TRACK_H + GAP;
        context.fill(left, top, left + ARM, top + 1, bracket);
        context.fill(left, top, left + 1, top + ARM, bracket);
        context.fill(right + 1 - ARM, top, right + 1, top + 1, bracket);
        context.fill(right, top, right + 1, top + ARM, bracket);
        context.fill(left, bottom, left + ARM, bottom + 1, bracket);
        context.fill(left, bottom + 1 - ARM, left + 1, bottom + 1, bracket);
        context.fill(right + 1 - ARM, bottom, right + 1, bottom + 1, bracket);
        context.fill(right, bottom + 1 - ARM, right + 1, bottom + 1, bracket);

        // 轨道：暗底 + 1px 描边
        int edge = Argb.alpha(UiStyle.panelBorder(), 0.9f * alpha);
        context.fill(tx, ty, tx + TRACK_W, ty + TRACK_H,
                Argb.alpha(UiStyle.panelBorder(), 0.25f * alpha));
        PixelShapes.outline(context, tx, ty, TRACK_W, TRACK_H, edge);

        int innerX = tx + 1;
        int innerW = TRACK_W - 2;
        int fillTop = ty + 1;
        int fillBottom = ty + TRACK_H - 1;
        if (this.progress >= 0f) {
            // 已知进度：整段淡填 + 头段实填 + 前沿亮边
            int fillW = Math.round(innerW * Math.min(1f, this.progress));
            if (fillW > 0) {
                int headW = Math.min(fillW, HEAD_PX);
                context.fill(innerX, fillTop, innerX + fillW, fillBottom,
                        Argb.alpha(UiStyle.flux(), 0.45f * alpha));
                context.fill(innerX + fillW - headW, fillTop, innerX + fillW, fillBottom,
                        Argb.alpha(UiStyle.flux(), 0.95f * alpha));
                context.fill(innerX + fillW - 1, fillTop, innerX + fillW, fillBottom,
                        Argb.alpha(UiStyle.text(), 0.9f * alpha));
            }
        } else {
            // 进度未知：一道流光从左外进、右外出，循环
            float phase = (System.currentTimeMillis() - this.bornAt) % SWEEP_MS / (float) SWEEP_MS;
            float center = phase * (innerW + 2 * BAND_HALF) - BAND_HALF;
            for (int i = 0; i < innerW; i++) {
                float d = Math.abs(i + 0.5f - center) / BAND_HALF;
                if (d < 1f) {
                    context.fill(innerX + i, fillTop, innerX + i + 1, fillBottom,
                            Argb.alpha(UiStyle.flux(), (1f - d) * 0.75f * alpha));
                }
            }
        }
    }
}

package io.github.madoka520.ae2intelligence.client.ui;

import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;

/**
 * 加载动画组件：「圆环之理」<b>视频复刻定稿</b>（2026-09-16 用户验收通过）。
 * <p>
 * <b>定稿规格唯一权威 = docs/loading-analysis/final/FINAL_SPEC.md</b>（几何数据
 * {@link LawOfCyclesData} 由定稿 HTML 机器生成）。要点：
 * <ol>
 *   <li>中心圆 = 最小的簇 G9，t=0 所有环同时整体淡入；</li>
 *   <li>波次 = 连线图 BFS 从三紧邻 [G6,G12,G11] 外扩（320ms/波），各环从<b>面向中心圆
 *       的角</b>起笔顺时针描出，完整正圆<b>无缺口</b>；</li>
 *   <li>簇间线 53 条 = SVG 原样几何，<b>「寻找」动画</b>：每条由<b>较早出现的圆</b>在
 *       成形约六成时（wave+230ms）从自己身上向空白处勾勒（420ms），线尖抵达处下一波
 *       圆绽开——线是先行者；</li>
 *   <li>圆内线 9 条随圆同步出现，带 <b>45°</b> 刚体角偏移旋转入位（easeOutCubic 1100ms）
 *       到 SVG 角度——SVG = 旋转之后的最终状态；</li>
 *   <li>到达 SVG 终态后<b>全幅静止</b>（无呼吸），静止 1s → 淡出 400ms → 循环 4300ms。</li>
 * </ol>
 * 渲染：均色无渐变，线与圆同亮度（粉 {@link #PINK} 255,92,150 / 白芯 {@link #CORE}
 * 255,236,244；三层线=淡晕/粉边/白芯，MC 无 shadowBlur 以低 alpha 粗线模拟淡晕）。
 * <b>被否决项勿加回</b>：断弧、车轮辐条、骑环亮弧、呼吸、环境渐变光晕、线沿程渐变、
 * 曲线化/删线、线暗于圆、旋转幅度≠45°、线中起笔、中心区先画线。
 * <p>
 * 范式同 {@link GlyphSlotButton}：自绘无子件组件，System.currentTimeMillis() 驱动；
 * 像素画法（Bresenham 线/圆）为本组件私有副本。挂载常驻（树画布中央），
 * 显隐经 {@link #setLoading(boolean)} 组件自管。
 */
public class LoadingIndicator extends BaseComponent {

    /** 定稿粉（线/环主色）——FINAL_SPEC.md */
    static final int PINK = 0xFFFF5C96;
    /** 定稿白芯 ——FINAL_SPEC.md */
    static final int CORE = 0xFFFFECF4;

    /** 默认尺寸（130px 宽——用户定稿"按最大的那个来"+"整个图放大一点"） */
    public static final int DEFAULT_W = 130;
    public static final int DEFAULT_H = 180;

    /** 设计空间（定稿竖版比例） */
    private static final int PAT_W = 440;
    private static final int PAT_H = 607;
    /** 环半径的 512 空间基准（r/512*画布宽） */
    private static final float R_BASE = 512f;

    // ---------- 编舞时序（毫秒，与 LawOfCyclesData 常量对应） ----------
    private static final long SEG_DRAW_MS = 420;    // 簇间线勾勒时长
    private static final long INTRA_GROW_MS = 140;  // 圆内线生长时长

    /** 加载状态（true=绘制；false=常驻不绘制） */
    private boolean loading = true;

    public LoadingIndicator() {
        this(DEFAULT_W, DEFAULT_H);
    }

    /** @param w 宽 @param h 高（图案等比居中） */
    public LoadingIndicator(int w, int h) {
        this.sizing(Sizing.fixed(w), Sizing.fixed(h));
    }

    /** 加载状态开关：屏幕在首棵树数据到达时关掉即可，显隐归组件自管（挂载常驻）。
     * 重新置 true 时从新一轮循环开始。 */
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
     *  （不看不画不画）——不可见（loading=false，draw 直接返回）的 130×180 盒子
     *  若仍参与候选，会盖住树画布正中央节点的悬停提示（画布 tooltip 被链截断，
     *  2026-09-18 用户实锤"鼠标移动到节点上的提示没了"；同 2026-09-14 全尺寸
     *  覆盖层截断链教训一族：悬浮件不可见也必须不命中） */
    @Override
    public boolean isInBoundingBox(double x, double y) {
        return this.loading && super.isInBoundingBox(x, y);
    }

    private long cycleStart = System.currentTimeMillis();

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        if (!this.loading) {
            return;
        }
        long t = (System.currentTimeMillis() - this.cycleStart) % LawOfCyclesData.CYCLE_MS;
        float scale = Math.min((float) this.width / PAT_W, (float) this.height / PAT_H);
        if (scale <= 0) {
            return;
        }
        // 整体淡出（到终态静止后）
        int master;
        if (t >= LawOfCyclesData.FADE_AT_MS) {
            master = Math.round(255 * (1 - (float) (t - LawOfCyclesData.FADE_AT_MS) / LawOfCyclesData.FADE_DUR_MS));
            if (master <= 0) {
                return;
            }
        } else {
            master = 255;
        }
        float pw = PAT_W * scale;    // 图案像素宽
        int ox = this.x + Math.round((this.width - pw) / 2f);
        int oy = this.y + Math.round((this.height - PAT_H * scale) / 2f);

        // 簇像素中心 + 相对偏移换算
        final int gc = LawOfCyclesData.GROUPS.length;
        int[] gx = new int[gc + 1], gy = new int[gc + 1];
        for (double[] g : LawOfCyclesData.GROUPS) {
            int gid = (int) g[0];
            gx[gid] = ox + Math.round((float) g[1] * pw);
            gy[gid] = oy + Math.round((float) g[2] * (PAT_H * scale));
        }

        // ---- 簇间线：「寻找」动画（由较早的圆伸出，SVG 原样直线）----
        // 用户定稿: 不要淡晕(太糊), 粉色主导: 粗粉边 + 细白芯点缀
        for (double[] s : LawOfCyclesData.SEGS) {
            float p = frac(t, (long) s[4], SEG_DRAW_MS);
            if (p <= 0) {
                continue;
            }
            int ax = ox + Math.round((float) s[0] * pw);
            int ay = oy + Math.round((float) s[1] * (PAT_H * scale));
            int bx = ox + Math.round((float) (s[0] + (s[2] - s[0]) * p) * pw);
            int by = oy + Math.round((float) (s[1] + (s[3] - s[1]) * p) * (PAT_H * scale));
            drawLine(context, ax, ay, bx, by, alpha(PINK, 0.95f * master));
        }

        // ---- 圆内线：随圆同步出现，45° 刚体旋转入位（easeOutCubic）到 SVG 角 ----
        for (double[] s : LawOfCyclesData.INTRA) {
            float p = frac(t, (long) s[8], INTRA_GROW_MS);
            if (p <= 0) {
                continue;
            }
            float q = frac(t, (long) s[2], (long) s[3]);
            float ease = 1 - (float) Math.pow(1 - q, 3);
            double off = Math.toRadians(s[1] * (1 - ease));
            double c = Math.cos(off), sn = Math.sin(off);
            int cid = (int) s[0];
            int cx = gx[cid], cy = gy[cid];
            double ax = s[4] * pw, ay = s[5] * (PAT_H * scale);
            double bx = s[6] * pw, by = s[7] * (PAT_H * scale);
            if (Math.hypot(s[6], s[7]) < Math.hypot(s[4], s[5])) {   // 从靠簇心端向外生长
                double tmp = ax; ax = bx; bx = tmp;
                tmp = ay; ay = by; by = tmp;
            }
            double ex = ax + (bx - ax) * p, ey = ay + (by - ay) * p;
            int x1 = cx + (int) Math.round(ax * c - ay * sn);
            int y1 = cy + (int) Math.round(ax * sn + ay * c);
            int x2 = cx + (int) Math.round(ex * c - ey * sn);
            int y2 = cy + (int) Math.round(ex * sn + ey * c);
            drawLine(context, x1, y1, x2, y2, alpha(PINK, 0.95f * master));
        }

        // ---- 环：完整正圆；中心簇整体淡入，其余从面向中心角顺时针描出 ----
        for (double[] rg : LawOfCyclesData.RINGS) {
            float p = frac(t, (long) rg[4], (long) rg[5]);
            if (p <= 0) {
                continue;
            }
            int cid = (int) rg[0];
            int cx = gx[cid], cy = gy[cid];
            int r = Math.max(1, Math.round((float) (rg[1] / R_BASE) * pw));
            int pinkA = Math.round(0.95f * master);
            int ringTh = 1;   // 细线(用户定稿)
            if (rg[2] > 0) {
                // sweep：从面向中心的角起笔顺时针；描画中亮一点，描完整环实色
                if (p < 1) {
                    traceCircle(context, cx, cy, r, (float) rg[3], p, alpha(PINK, 0.95f * master));
                } else {
                    drawCircle(context, cx, cy, r, alpha(PINK, pinkA), ringTh);
                }
            } else {
                // 中心簇整体淡入
                drawCircle(context, cx, cy, r, alpha(PINK, Math.round(p * pinkA)), ringTh);
            }
        }

        // ---- 簇中心亮点 ----
        for (double[] g : LawOfCyclesData.GROUPS) {
            float p = frac(t, (long) g[3], 120);
            if (p <= 0) {
                continue;
            }
            int cid = (int) g[0];
            int a = Math.round(0.8f * p * master);
            context.fill(gx[cid] - 1, gy[cid] - 1, gx[cid] + 1, gy[cid] + 1, alpha(CORE, a));
        }
    }

    /** [a, a+d) -> 0..1（越界钳制） */
    private static float frac(long t, long a, long d) {
        if (t < a) {
            return 0;
        }
        return Math.min(1f, (t - a) / (float) d);
    }

    /** ARGB 换 alpha（0~1，钳 0~255） */
    private static int alpha(int argb, float a) {
        int ai = Math.round(Math.max(0f, Math.min(1f, a)) * 255);
        return (ai << 24) | (argb & 0x00FFFFFF);
    }

    /** ARGB 换 alpha（0~255 钳制） */
    private static int alpha(int argb, int a) {
        if (a < 0) {
            a = 0;
        }
        if (a > 255) {
            a = 255;
        }
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    /** 逐像素直线（Bresenham）——本组件私有副本；thickness>1 时向下/右扩一格 */
    private static void drawLine(OwoUIDrawContext context, int x0, int y0, int x1, int y1, int color) {
        drawLine(context, x0, y0, x1, y1, color, 1);
    }

    private static void drawLine(OwoUIDrawContext context, int x0, int y0, int x1, int y1, int color, int thickness) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        int x = x0;
        int y = y0;
        while (true) {
            if (thickness <= 1) {
                context.fill(x, y, x + 1, y + 1, color);
            } else {
                context.fill(x, y, x + thickness, y + thickness, color);
            }
            if (x == x1 && y == y1) {
                break;
            }
            int e2 = 2 * err;
            if (e2 > -dy) {
                err -= dy;
                x += sx;
            }
            if (e2 < dx) {
                err += dx;
                y += sy;
            }
        }
    }

    /** 逐像素圆（Bresenham 八分对称）——本组件私有副本；thickness>1 时同时画 r-1 圈 */
    private static void drawCircle(OwoUIDrawContext context, int cx, int cy, int r, int color) {
        drawCircle(context, cx, cy, r, color, 1);
    }

    private static void drawCircle(OwoUIDrawContext context, int cx, int cy, int r, int color, int thickness) {
        for (int dr = 0; dr < Math.max(1, thickness); dr++) {
            int rr = r - dr;
            if (rr < 1) {
                break;
            }
            int x = rr;
            int y = 0;
            int err = 1 - rr;
            while (x >= y) {
                context.fill(cx + x, cy + y, cx + x + 1, cy + y + 1, color);
                context.fill(cx + y, cy + x, cx + y + 1, cy + x + 1, color);
                context.fill(cx - y, cy + x, cx - y + 1, cy + x + 1, color);
                context.fill(cx - x, cy + y, cx - x + 1, cy + y + 1, color);
                context.fill(cx - x, cy - y, cx - x + 1, cy - y + 1, color);
                context.fill(cx - y, cy - x, cx - y + 1, cy - x + 1, color);
                context.fill(cx + y, cy - x, cx + y + 1, cy - x + 1, color);
                context.fill(cx + x, cy - y, cx + x + 1, cy - y + 1, color);
                y++;
                if (err < 0) {
                    err += 2 * y + 1;
                } else {
                    x--;
                    err += 2 * (y - x) + 1;
                }
            }
        }
    }

    /** 描圈动画：从 startDeg 起（顺时针，角度增）扫描 fraction 比例圆周（1px 细线） */
    private static void traceCircle(OwoUIDrawContext context, int cx, int cy, int r, float startDeg, float fraction,
                                    int color) {
        if (r < 1 || fraction <= 0) {
            return;
        }
        float stepDeg = 57.3f / r;
        int n = Math.max(1, Math.round(360 * fraction / stepDeg));
        for (int k = 0; k <= n; k++) {
            double a = Math.toRadians(startDeg + 360 * fraction * k / n);
            int px = cx + (int) Math.round(r * Math.cos(a));
            int py = cy + (int) Math.round(r * Math.sin(a));
            context.fill(px, py, px + 1, py + 1, color);
        }
    }
}

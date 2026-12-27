package io.github.madoka520.ae2intelligence.client.ui;

import java.util.Random;

import io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIDrawContext;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.ParentComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Surface;

/**
 * 全息面板装饰 Surface（2026-09-13 科幻化；算法 1:1 复刻
 * cosmicbroth.com 的 background 组件源码——/_nuxt/B4JBhoPa.js，勿按视觉猜测修改）：
 * <ul>
 * <li>网格：每格 18px 描边（原站 block_size=屏短边 5%，MC 按视觉比例取固定 18px），
 *     灰白 6% 透明度；</li>
 * <li><b>鼠标交互（源码 trigger_blocks）</b>：鼠标<b>进入新格子</b>时，以该格为中心的
 *     <b>3×3 邻域每格 50% 概率随机点亮</b>（源码 {@code Math.random() > 0.5}）；
 *     同格内移动不重复触发（last_block 去重）；</li>
 * <li>点亮格：主题色描边，alpha 从 1.0 起按源码速率衰减（每帧 0.03 ≈ 每秒 1.8，
 *     按时间驱动保持帧率无关），衰减完熄灭——<b>瞬态闪烁，无持久足迹</b>；</li>
 * <li>扫描线：1px 极淡（3%）慢速下移。</li>
 * </ul>
 * 经 {@code surface().and(...)} 挂在面板上，owo 保证铺满组件全域；
 * 鼠标坐标经 {@link #mouse(int, int)} 每帧喂入（全局静态——同刻只有一个屏幕在渲染）。
 * <p>
 * <b>点亮状态是每个面板实例自有的</b>（{@code holo()} 每处 new 一个）：黑名单弹窗是
 * 挂在 uiRoot 上的 OverlayContainer，打开时与宿主面板<b>同帧共绘</b>——共享静态状态
 * 数组时两次 paint 尺寸不同，每帧互相重建清空、衰减失效恒亮（2026-09-13 评审实锤，
 * "同刻只有一屏可见"的判断对弹窗场景不成立）。vanilla 屏自持实例直调实例方法
 * {@link #paint(GuiGraphics, int, int, int, int)}。
 */
public final class HoloPanelDecor implements Surface {

    /** 静态格描边色（浅灰白——原站 strokeRect 默认 #f3f3f3 + alpha "10"=6%） */
    private static final int RGB = 0x00F3F3F3;
    /** 静态网格线（RGB 叠 4% 透明） */
    private static final int GRID_LINE = RGB | 0x0A000000;
    /** 扫描线（RGB 叠 3% 透明） */
    private static final int SCAN_LINE = RGB | 0x08000000;
    /** 格子边长（px；原站 block_size=屏短边 5% 的 MC 视觉等价固定值） */
    private static final int GRID = 18;
    /** 点亮衰减速率/秒（源码每帧 -0.03 @60fps） */
    private static final float DECAY_PER_SEC = 1.8f;

    private static final Random RANDOM = new Random();

    // 屏幕每帧更新的鼠标坐标（-1 = 无鼠标/未喂入）
    private static int mouseX = -1;
    private static int mouseY = -1;

    // ---------- 以下为本面板实例自有的点亮状态（勿改回静态——见类注释的弹窗共绘实锤） ----------

    /** 上次触发所在的格（源码 last_block：同格去重） */
    private int lastCol = Integer.MIN_VALUE;
    private int lastRow = Integer.MIN_VALUE;
    /** 点亮状态（按面板尺寸重建；alpha>0 = 亮） */
    private float[] litAlpha = new float[0];
    private int litCols;
    private int litRows;
    private long lastFrameMs;

    private HoloPanelDecor() {
    }

    /** 全息装饰工厂（每处面板各 new 一个实例，点亮状态互不干扰） */
    public static HoloPanelDecor holo() {
        return new HoloPanelDecor();
    }

    /** 屏幕每帧喂入鼠标坐标（装饰绘制时消费） */
    public static void mouse(int x, int y) {
        mouseX = x;
        mouseY = y;
    }

    @Override
    public void draw(OwoUIDrawContext context, ParentComponent component) {
        paint(context, component.x(), component.y(), component.width(), component.height());
    }

    /**
     * 实例绘制入口（Surface 与 vanilla 容器屏共用）：owo 路径经 {@link #holo()}
     * 的 Surface.draw 走这里；原版屏（如样板缓存 PatternCacheScreen 的 renderBg）
     * 自持一个实例直接调用——GuiGraphics 是 OwoUIDrawContext 的父类，一份实现两路通用。
     */
    public void paint(net.minecraft.client.gui.GuiGraphics context, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) {
            return;
        }
        // 当前主题不画全息装饰时不出墨（白色仿 AE 风格是素底）：Surface 链照挂，
        // 画不画是色板的属性（Palette.holoDecor），不在这里认主题
        if (!UiStyle.palette().holoDecor()) {
            return;
        }
        long now = System.currentTimeMillis();
        float dt = lastFrameMs == 0 ? 0.016f : Math.min(0.1f, (now - lastFrameMs) / 1000.0f);
        lastFrameMs = now;

        int cols = (w + GRID - 1) / GRID;
        int rows = (h + GRID - 1) / GRID;
        if (litAlpha.length != cols * rows) {
            litAlpha = new float[cols * rows];
            litCols = cols;
            litRows = rows;
            lastCol = Integer.MIN_VALUE;   // 尺寸重建后重新允许触发
        }

        // 源码 select_block：进入新格时触发 3×3 邻域随机点亮（同格去重）
        if (mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h) {
            int col = (mouseX - x) / GRID;
            int row = (mouseY - y) / GRID;
            if (col != lastCol || row != lastRow) {
                lastCol = col;
                lastRow = row;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int c = col + dx;
                        int r = row + dy;
                        if (c >= 0 && c < litCols && r >= 0 && r < litRows && RANDOM.nextBoolean()) {
                            litAlpha[r * litCols + c] = 0.3f;   // 源码 alpha=1；用户定稿峰值 0.3（rgba 30%）
                        }
                    }
                }
            }
        }

        // 静态网格（每格描边的等价画法：正交线）+ 点亮格主题色描边 + 衰减。
        // 横线整宽画、竖线<b>分段</b>画（跳过横线已占的 1px 行）——交叉点只涂一层：
        // 两条半透明线整条叠画时每个交叉点双重叠加亮一档，视觉上成了"网格端点
        // 有小点"（2026-09-13 用户实锤）
        int line = GRID_LINE;
        for (int gy = 0; gy < h; gy += GRID) {
            context.fill(x, y + gy, x + w, Math.min(y + gy + 1, y + h), line);
        }
        for (int gx = 0; gx < w; gx += GRID) {
            int vx = x + gx;
            for (int bandTop = 0; bandTop < h; bandTop += GRID) {
                // 该横带内竖线段：从横线下 1px 起、到下一条横线前 1px 止
                int sy = y + bandTop + 1;
                int syEnd = y + Math.min(bandTop + GRID, h);
                if (syEnd > sy) {
                    context.fill(vx, sy, vx + 1, syEnd, line);
                }
            }
        }
        for (int r = 0; r < litRows; r++) {
            for (int c = 0; c < litCols; c++) {
                int i = r * litCols + c;
                float a = litAlpha[i];
                if (a <= 0) {
                    continue;
                }
                a = Math.max(0, a - DECAY_PER_SEC * dt);
                litAlpha[i] = a;
                // 点亮格描边（主题青，alpha 随衰减；1px 边框）
                int border = Argb.alpha(UiStyle.flux(), a);
                // 边框画在格<b>边界</b>上（与静态网格线同位，同源码 strokeRect 的路径中心）——
                // 相邻点亮格共享同一条边界线，不会出现双线（曾画在格内缩 1px 处，相邻亮格
                // 之间两条线夹一像素空隙，实锤）
                int cx = x + c * GRID;
                int cy = y + r * GRID;
                int cx2 = Math.min(cx + GRID, x + w);
                int cy2 = Math.min(cy + GRID, y + h);
                // 四条边都画在 GRID 整倍数的网格线行/列上（顶=cy、底=cy+GRID、左=cx、右=cx+GRID，
                // 与静态网格线像素重合）——相邻亮格共享同一条线，叠加变亮（strokeRect 同位重叠语义）
                int bottom = Math.min(cy + GRID, y + h - 1);
                int right = Math.min(cx + GRID, x + w - 1);
                context.fill(cx, cy, cx2, cy + 1, border);
                context.fill(cx, bottom, cx2, bottom + 1, border);
                context.fill(cx, cy, cx + 1, cy2, border);
                context.fill(right, cy, right + 1, cy2, border);
            }
        }

        // 慢速扫描线（1px、3% 透明度、4s 周期）
        int scanY = (int) ((now % 4000L) / 4000.0 * h);
        context.fill(x, y + scanY, x + w, y + scanY + 1, SCAN_LINE);
    }
}

package io.github.madoka520.ae2intelligence.client.ui;

import javax.annotation.Nullable;

/**
 * 菱形的像素行跨度（纯计算，零 MC/owo 引用——绘制在 {@link PixelShapes#diamond}，
 * 单测直接锁不变量，见 {@code DiamondSpanTest}）。
 * <p>
 * 坐标约定：(cx, cy) 是菱形中心的<b>像素角点</b>——偶数边长的外接框，中心落在四个
 * 像素的交界上。返回的区间都相对 cx、以像素列计的半开区间 [x0, x1)；dy = 行相对 cy
 * 的偏移（-r ≤ dy < r）。r = 中心到顶点的像素数，外接框恒 2r × 2r，四个顶点各 2px 宽。
 */
public final class DiamondSpan {

    /** 工具类只放静态成员，禁止实例化 */
    private DiamondSpan() {
    }

    /**
     * 把边长 iconPx 的正方形图标（居中放在菱形里）整个框住所需的半径。偶数边长 =
     * iconPx + 2：图标四角与描边之间恰好隔 1 像素斜向空隙——再小 1 就贴到角上，
     * NEVER 再减。奇数边长的图标整像素原点只能落在像素上、相对菱形中心（像素角点）
     * 偏半像素，右下两面会贴角，所以再多给 1 像素（见 DiamondSpanTest）。
     */
    public static int radius(int iconPx) {
        return iconPx + 2 + (iconPx & 1);
    }

    /**
     * 第 dy 行描边像素的左右两段 {左0, 左1, 右0, 右1}；顶点行（dy = -r 与 r-1）的
     * 两颗像素相邻（左1 == 右0），其余行左右各一颗。
     */
    public static int[] edge(int r, int dy) {
        int k = layer(r, dy);
        return new int[]{-1 - k, -k, k, k + 1};
    }

    /** 第 dy 行内部像素的区间 {x0, x1}（正好夹在该行两颗描边像素之间）；顶点行没有内部，返回 null */
    @Nullable
    public static int[] fill(int r, int dy) {
        int k = layer(r, dy);
        return k <= 0 ? null : new int[]{-k, k};
    }

    /**
     * 第 dy 行的层号 = 该行描边像素离中轴的列数：上半是距顶点的行数（顶点行 0，逐行 +1），
     * 下半是距底点的行数（底点行 0）——四条 45° 边都是每下一行向外让一列。
     */
    private static int layer(int r, int dy) {
        return dy < 0 ? r + dy : r - 1 - dy;
    }
}

package io.github.madoka520.ae2intelligence.client.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 菱形像素几何的回归测试（TREE_SPEC S-55）：物品节点的菱形外框按 {@link DiamondSpan}
 * 的行跨度画出，这里锁死三条不变量——外接框恒 2r×2r、内部填充与描边内沿严丝合缝、
 * 图标四角与描边恰好隔 1 像素斜向空隙（半径是最小值：再小 1 就贴角）。
 */
class DiamondSpanTest {

    @Test
    void 外接框恒为两倍半径_四个顶点各两像素宽() {
        for (int r = 3; r <= 64; r++) {
            int min = Integer.MAX_VALUE;
            int max = Integer.MIN_VALUE;
            int count = 0;
            for (int dy = -r; dy < r; dy++) {
                int[] s = DiamondSpan.edge(r, dy);
                assertEquals(1, s[1] - s[0], "左段恒 1px");
                assertEquals(1, s[3] - s[2], "右段恒 1px");
                assertTrue(s[1] <= s[2], "左右两段不重叠");
                min = Math.min(min, s[0]);
                max = Math.max(max, s[3]);
                count += 2;
            }
            assertEquals(-r, min);
            assertEquals(r, max);
            assertEquals(4 * r, count, "四条边各 r 颗像素");
            // 上下顶点行：两颗像素相邻；左右顶点：垂直中线旁的两行顶到外接框左右缘
            assertArrayEquals(new int[]{-1, 0, 0, 1}, DiamondSpan.edge(r, -r));
            assertArrayEquals(new int[]{-1, 0, 0, 1}, DiamondSpan.edge(r, r - 1));
            assertArrayEquals(new int[]{-r, -r + 1, r - 1, r}, DiamondSpan.edge(r, -1));
            assertArrayEquals(new int[]{-r, -r + 1, r - 1, r}, DiamondSpan.edge(r, 0));
        }
    }

    @Test
    void 内部填充正好夹在该行两颗描边像素之间() {
        for (int r = 3; r <= 64; r++) {
            for (int dy = -r; dy < r; dy++) {
                int[] e = DiamondSpan.edge(r, dy);
                int[] f = DiamondSpan.fill(r, dy);
                if (dy == -r || dy == r - 1) {
                    assertNull(f, "顶点行没有内部");
                    continue;
                }
                assertEquals(e[1], f[0], "内部左缘紧贴左描边");
                assertEquals(e[2], f[1], "内部右缘紧贴右描边");
            }
        }
    }

    @Test
    void 图标四角与描边隔一像素斜向空隙_半径是最小值() {
        for (int icon = 1; icon <= 64; icon++) {
            int r = DiamondSpan.radius(icon);
            assertEquals(icon + 2 + (icon & 1), r);
            assertTrue(clearOfIcon(r, icon), icon + "px 图标：描边不贴角");
            assertFalse(clearOfIcon(r - 1, icon), icon + "px 图标：半径再小 1 就贴角");
        }
        // 奇数边长不多给那 1 像素（按偶数口径 icon+2）就会贴角
        for (int icon = 3; icon <= 63; icon += 2) {
            assertFalse(clearOfIcon(icon + 2, icon), icon + "px 图标：奇数边长必须多给 1px");
        }
    }

    /** 描边没有任何像素落进图标外扩 1 像素的方框（即每颗描边像素离图标 ≥ 2 像素） */
    private static boolean clearOfIcon(int r, int iconPx) {
        // 图标相对中心角点占 [-h, iconPx-h)：原点取整像素，奇数边长时中心落在像素上、偏半像素
        int h = iconPx / 2 + (iconPx & 1);
        int lo = -h - 1;               // 图标外扩 1 像素后的方框 = [lo, hi) × [lo, hi)
        int hi = iconPx - h + 1;
        for (int dy = -r; dy < r; dy++) {
            if (dy < lo || dy >= hi) {
                continue;
            }
            int[] s = DiamondSpan.edge(r, dy);
            if ((s[0] >= lo && s[0] < hi) || (s[2] >= lo && s[2] < hi)) {
                return false;
            }
        }
        return true;
    }
}

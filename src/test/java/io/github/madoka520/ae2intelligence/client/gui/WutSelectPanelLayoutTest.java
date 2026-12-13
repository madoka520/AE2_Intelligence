package io.github.madoka520.ae2intelligence.client.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 终端选择小窗布局与深度层回归测试：锁死 2026-12-14 实锤的两条约束——
 * ① 弹层紧贴切换按钮一侧展开（不再居中），按最多 3 行向右折列；
 * ② 弹层深度严格夹在"树画布数量角标（204）"与"tooltip（400）扣掉图标模型抬升（+120）"之间，
 *    防止再把 zIndex 调到 300 导致图标反盖住悬停提示词。
 */
class WutSelectPanelLayoutTest {

    @Test
    void 网格每列最多三行超出折列() {
        assertArrayEquals(new int[]{0, 0}, WutSelectPanel.Layout.gridSize(0));
        assertArrayEquals(new int[]{1, 1}, WutSelectPanel.Layout.gridSize(1));
        assertArrayEquals(new int[]{2, 1}, WutSelectPanel.Layout.gridSize(2));
        assertArrayEquals(new int[]{3, 1}, WutSelectPanel.Layout.gridSize(3));
        assertArrayEquals(new int[]{3, 2}, WutSelectPanel.Layout.gridSize(4));
        assertArrayEquals(new int[]{3, 2}, WutSelectPanel.Layout.gridSize(5));
        assertArrayEquals(new int[]{3, 2}, WutSelectPanel.Layout.gridSize(6));
        assertArrayEquals(new int[]{3, 3}, WutSelectPanel.Layout.gridSize(7));
    }

    @Test
    void 面板紧贴按钮右侧顶边对齐而不是居中() {
        int[] size = WutSelectPanel.Layout.panelSize(5);   // 2 列 × 3 行 → 46×66
        assertArrayEquals(new int[]{46, 66}, size);

        // 按钮在屏幕左侧面板内 (148, 76), 18×18；屏宽 640×360
        int[] pos = WutSelectPanel.Layout.place(148, 76, 18, 18, size[0], size[1], 640, 360);
        assertArrayEquals(new int[]{148 + 18 + WutSelectPanel.Layout.ANCHOR_GAP, 76}, pos);
    }

    @Test
    void 右侧放不下时翻到按钮左侧并受屏幕边界钳制() {
        int[] pos = WutSelectPanel.Layout.place(600, 320, 18, 18, 66, 66, 640, 360);
        assertArrayEquals(new int[]{600 - WutSelectPanel.Layout.ANCHOR_GAP - 66,
                360 - 66 - WutSelectPanel.Layout.EDGE_MARGIN}, pos);
    }

    @Test
    void 弹层深度高于树画布角标且图标模型低于tooltip() {
        // 树画布最高元素 = StackSizeRenderer(z≈204)；
        // 弹层内 ItemSlot(ItemComponent) 会再抬 +104±16（至多 +120），原版 tooltip 固定画在 z=400
        assertTrue(WutSelectPanel.Layout.POPUP_Z > 204, "弹层底框必须盖住树画布上的数量角标");
        assertTrue(WutSelectPanel.Layout.POPUP_Z + 120 < 400, "弹层内的终端图标模型必须严格低于 tooltip(z=400)");
    }
}

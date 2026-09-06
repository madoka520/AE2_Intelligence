package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.Positioning;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 界面固定控件的构建（从 SmartTreeScreen 抽出）：搜索行（搜索框/目标格/样板格/黑名单按钮）、
 * 树视口左上角的"依次截断"悬浮按钮、常驻图例行。屏幕的 build() 只保留编排顺序，
 * 控件细节在这里；对屏幕字段的赋值（搜索框、目标格等）沿用同包直写的既有惯例。
 */
final class ScreenWidgets {

    /** 工具类只放静态成员，禁止实例化 */
    private ScreenWidgets() {
    }

    /** 搜索行：搜索框 + 目标格 + 空白样板格 + 黑名单按钮（收窄搜索框给按钮腾位），构建时赋值到 screen 字段 */
    static FlowLayout searchRow(SmartTreeScreen screen) {
        var searchRow = Containers.horizontalFlow(Sizing.content(), Sizing.content()).gap(3);
        screen.searchBox = Components.textBox(Sizing.fixed(65));
        // vanilla EditBox 的边框向四周各溢出 1px（部件 16px → 视觉 18px），
        // 再包一个 18px 高的裁剪容器居中放置，保证视觉高度与格子严格一致
        ((io.wispforest.owo.ui.core.Component) (Object) screen.searchBox).verticalSizing(Sizing.fixed(16));
        screen.searchBox.onChanged().subscribe(screen::onSearchChanged);
        var searchClip = Containers.horizontalFlow(Sizing.fixed(67), Sizing.fixed(18));
        searchClip.horizontalAlignment(HorizontalAlignment.CENTER);
        searchClip.verticalAlignment(VerticalAlignment.CENTER);
        searchClip.child((io.wispforest.owo.ui.core.Component) (Object) screen.searchBox);
        searchRow.child(searchClip);
        screen.targetItem = screen.slotItem(net.minecraft.world.item.ItemStack.EMPTY, null);
        searchRow.child(screen.targetItem);
        screen.blankPatternSlot = screen.slotItem(net.minecraft.world.item.ItemStack.EMPTY, null);
        screen.blankPatternSlot.frameColor(UiStyle.FLUIX);
        searchRow.child(screen.blankPatternSlot);
        // 黑名单按钮：纯 owo 热区（18×18 与格子同尺寸），不用 vanilla Button
        var blButton = Containers.horizontalFlow(Sizing.fixed(18), Sizing.fixed(18));
        blButton.horizontalAlignment(HorizontalAlignment.CENTER);
        blButton.verticalAlignment(VerticalAlignment.CENTER);
        blButton.child(Components.label(Component.literal("禁")).color(Color.ofRgb(0xFFCC5555)));
        blButton.tooltip(Component.literal("黑名单管理"));
        blButton.mouseDown().subscribe((mx, my, btn) -> {
            if (btn == 0) {
                if (screen.blacklistPanel.isOpen()) {
                    screen.blacklistPanel.close();
                } else {
                    screen.blacklistPanel.open();
                }
                return true;
            }
            return false;
        });
        searchRow.child(blButton);
        return searchRow;
    }

    /**
     * "依次截断"悬浮按钮（绝对定位在树视口左上角，不占流式空间；输入路由的让位守卫见
     * NodeClicks.insideCollapseButton）。左键 = 再截一层（金色截断），右键 = 展开一层；
     * 手动截断的物品不受展开影响，状态由服务端权威维护。
     */
    static io.wispforest.owo.ui.core.Component collapseButton(SmartTreeScreen screen) {
        screen.collapseLabel = Components.label(Component.literal("截"))
                .color(Color.ofRgb(UiStyle.PANEL_BORDER));
        var collapseBtn = Containers.horizontalFlow(Sizing.fixed(16), Sizing.fixed(16));
        collapseBtn.surface(Surface.flat(UiStyle.PANEL_BG)
                .and(Surface.outline(UiStyle.PANEL_BORDER)));
        collapseBtn.horizontalAlignment(HorizontalAlignment.CENTER);
        collapseBtn.verticalAlignment(VerticalAlignment.CENTER);
        collapseBtn.child(screen.collapseLabel);
        collapseBtn.positioning(Positioning.absolute(2, 2));
        collapseBtn.tooltip(Component.literal("左键：依次截断一层 / 右键：依次展开一层（手动截断不受影响）"));
        collapseBtn.mouseDown().subscribe((mx, my, btn) -> {
            if (btn == 0 || btn == 1) {
                PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleCollapse(
                        screen.pos, screen.side, (byte) (btn == 0 ? -1 : 1)));
                return true;
            }
            return false;
        });
        screen.collapseBtnRef = collapseBtn;
        return collapseBtn;
    }

    /**
     * 常驻图例（一排小色块+说明）：只列需要解释的特殊状态——
     * 青(普通配方)/蓝灰(配方节点)一眼可辨，深红(黑名单)在树上根本不会出现，均不列
     */
    static FlowLayout legendRow() {
        var legendRow = Containers.horizontalFlow(Sizing.content(), Sizing.content()).gap(7);
        legendRow.verticalAlignment(VerticalAlignment.CENTER);
        legendPair(legendRow, UiStyle.HUB, "多配方");
        legendPair(legendRow, UiStyle.TRUNCATED, "截断");
        legendPair(legendRow, UiStyle.PATTERN, "已有样板");
        legendPair(legendRow, UiStyle.FLUIX, "已锁定");
        legendPair(legendRow, UiStyle.CYCLE, "环");
        legendPair(legendRow, UiStyle.RAW, "原料");
        return legendRow;
    }

    /** 图例单元：6×6 色块 + 说明文字 */
    private static void legendPair(FlowLayout parent, int color, String text) {
        var pair = Containers.horizontalFlow(Sizing.content(), Sizing.content()).gap(3);
        pair.verticalAlignment(VerticalAlignment.CENTER);
        var swatch = Containers.horizontalFlow(Sizing.fixed(6), Sizing.fixed(6));
        swatch.surface(Surface.flat(color));
        pair.child(swatch);
        pair.child(Components.label(Component.literal(text)));
        parent.child(pair);
    }
}

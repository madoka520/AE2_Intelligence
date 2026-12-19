package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.gui.WutCycleUi.Terminal;
import io.github.madoka520.ae2intelligence.client.ui.HoloPanelDecor;
import io.github.madoka520.ae2intelligence.client.ui.ItemSlot;
import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.network.records.SelectWutTerminal;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.core.Component;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.Positioning;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 无线通用终端的<b>终端选择小窗</b>：点树屏/管理总览的切换按钮打开，紧贴切换按钮一侧
 * 展开紧凑的终端图标网格（最多 {@value Layout#MAX_ROWS} 行、超出向右折列、末列纵向居中，
 * 对齐 ae2wtlib 新版 {@code TerminalSelectionButton} 面板；无全屏压暗、无标题栏），
 * 当前终端用主题青描边标出，悬停报终端名，点一台 = 切过去，再点按钮/点窗外/ESC 关闭。
 * 只在 ae2wtlib <b>≥19.5.0（带终端选择）</b>时使用——更早版本的切换按钮按之前的代码
 * 直接循环切换，不开本窗（{@code WutCycling.hasTerminalSelection} 分流）。
 * <p>
 * <b>深度层（{@value Layout#POPUP_Z}）为何不能用 300</b>（2026-12-14 实锤"提示词被终端图标遮挡"）：
 * 树画布里最高元素是数量角标（z≈204）；而 {@link ItemSlot} 继承的 owo {@code ItemComponent}
 * 会把物品模型额外抬升 {@code +100}（深度落到 {@code POPUP_Z + 104 ± 16}）。同时 owo 的
 * {@code ParentComponent.drawTooltip} 在根容器去掉自身后、沿着 {@code hoveredDescendants}
 * 向上累加 {@code zIndex} 时遇到前方有其它悬停兄弟（主面板）会提前终止，导致弹层的
 * {@code zIndex} 漏加、原版 tooltip 固定画在 {@code z=400}。旧版套用 {@code UI.Modal}
 * 的 {@code zIndex=300} 时图标深度落到 {@code 404..420 > 400}，GPU 深度测试把 tooltip
 * 剔除掉了。改用 {@code zIndex=240}：弹层底框 {@code z=242} 严格高于树画布所有元素（204），
 * 终端图标最高 {@code z≈360} 严格低于 tooltip（400），无论是否累加 {@code zIndex} 都永不遮挡。
 * <p>
 * open/close 显式维护 {@link #open} 标记——屏幕层的输入让位与悬停阻断守卫依赖它与实际状态同步。
 */
public final class WutSelectPanel {

    @Nullable
    private FlowLayout root;
    @Nullable
    private FlowLayout backdrop;
    private boolean open;

    /** 小窗是否处于打开状态（屏幕层输入让位与悬停阻断的守卫依据） */
    public boolean isOpen() {
        return this.open;
    }

    /**
     * 在切换按钮旁打开小窗（已开着 / 无终端 / 锚点未就绪 = 无效果）。
     * 透明全屏 {@code backdrop} 挂在 {@code root} 上，不压暗画面，负责接住窗外点击与滚轮
     * （点按钮自身也在卡片外 → 直接关窗，实现点一次开、再点一次关的切换手感），
     * 面板卡片按切换按钮的实际屏幕坐标绝对定位到按钮右侧、顶边对齐。
     *
     * @param root      宿主屏幕的 uiRoot（根组件，避免被树视口 scissor 裁剪）
     * @param anchor    切换按钮容器（提供屏幕坐标与宽高）
     * @param terminals 这台无线通用终端装了的终端（含当前）
     * @param manager   宿主是样板管理总览 = true、合成树 = false（服务端据此取对应会话的 WUT）
     */
    public void open(FlowLayout root, @Nullable Component anchor, List<Terminal> terminals, boolean manager) {
        if (this.open || anchor == null || terminals.isEmpty()) {
            return;
        }
        int[] size = Layout.panelSize(terminals.size());
        int[] pos = Layout.place(anchor.x(), anchor.y(), anchor.width(), anchor.height(),
                size[0], size[1], root.width(), root.height());

        var card = buildCard(terminals, manager);
        card.positioning(Positioning.absolute(pos[0], pos[1]));

        // 透明全屏捕获层（Surface.BLANK：无压暗，且 BaseOwoHandledScreen.componentsForExclusionAreas
        // 自动跳过空白底容器）；点击卡片外（含再点切换按钮）即关窗，点击卡片内空白只消费不穿透
        var backdrop = Containers.verticalFlow(Sizing.fill(100), Sizing.fill(100));
        backdrop.positioning(Positioning.absolute(0, 0));
        backdrop.surface(Surface.BLANK);
        backdrop.zIndex(Layout.POPUP_Z);
        backdrop.child(card);
        backdrop.mouseDown().subscribe((mx, my, btn) -> {
            if (!card.isInBoundingBox(backdrop.x() + mx, backdrop.y() + my)) {
                this.close();
            }
            return true;
        });
        backdrop.mouseScroll().subscribe((mx, my, amt) -> true);

        root.child(backdrop);
        this.backdrop = backdrop;
        this.root = root;
        this.open = true;
    }

    /** 关闭并卸载弹层（同步复位 open 标记） */
    public void close() {
        this.open = false;
        var backdrop = this.backdrop;
        if (backdrop == null) {
            return;
        }
        var root = this.root;
        if (root != null && backdrop.parent() == root) {
            root.removeChild(backdrop);
        }
        this.backdrop = null;
        this.root = null;
    }

    /**
     * 组装紧凑终端图标网格：按列排布（每列最多 {@value Layout#MAX_ROWS} 行，超出折列），
     * 末列不满时通过水平容器 {@link VerticalAlignment#CENTER} 自动纵向居中
     * （等价 ae2wtlib {@code TerminalSelectionButton.lastColumnYOffset}）。
     */
    private FlowLayout buildCard(List<Terminal> terminals, boolean manager) {
        int[] grid = Layout.gridSize(terminals.size());
        int rows = grid[0];
        int cols = grid[1];

        var card = Containers.horizontalFlow(Sizing.content(), Sizing.content());
        card.surface(Surface.flat(UiStyle.popupBg())
                .and(Surface.outline(UiStyle.panelBorder()))
                .and(HoloPanelDecor.holo()));
        card.padding(Insets.of(Layout.PADDING));
        card.gap(Layout.GAP);
        card.verticalAlignment(VerticalAlignment.CENTER);

        for (int col = 0; col < cols; col++) {
            var column = Containers.verticalFlow(Sizing.content(), Sizing.content());
            column.gap(Layout.GAP);
            int start = col * rows;
            int end = Math.min(terminals.size(), start + rows);
            for (int i = start; i < end; i++) {
                var terminal = terminals.get(i);
                // 当前终端用主题青描边标出（ae2wtlib 面板同义：当前终端带选中高亮）
                var slot = new ItemSlot(terminal.icon(), terminal.current() ? UiStyle.flux() : UiStyle.hub());
                slot.tooltip(List.of(terminal.title()));
                slot.onLeftClick(() -> {
                    this.close();
                    PacketDistributor.sendToServer(new SelectWutTerminal(terminal.name(), manager));
                });
                column.child(slot);
            }
            card.child(column);
        }
        return card;
    }

    /**
     * 纯几何布局与深度常量（零 owo 类引用——单测运行时不带 compileOnly 的 owo-lib，
     * 独立成嵌套静态类让单元测试无需加载外层的 owo 控件类型）。
     */
    static final class Layout {

        /** 每列最多行数（超出向右折列，对齐 ae2wtlib TerminalSelectionButton.MAX_ROWS） */
        static final int MAX_ROWS = 3;
        /** 弹层内边距（1px 描边 + 3px 留白，对齐 TerminalSelectionButton.PANEL_PADDING） */
        static final int PADDING = 4;
        /** 图标格之间的行/列间距（对齐 TerminalSelectionButton.GAP） */
        static final int GAP = 2;
        /** 弹层与切换按钮之间的水平间距 */
        static final int ANCHOR_GAP = 4;
        /** 贴屏幕边缘钳制时保留的安全边距 */
        static final int EDGE_MARGIN = 4;
        /** 弹层渲染深度：高于树画布数量角标（204），且 +104±16 的图标模型（≤360）低于 tooltip（400） */
        static final int POPUP_Z = 240;

        private Layout() {
        }

        /** 网格行列数 {@code {rows, cols}}：每列最多 {@value #MAX_ROWS} 行，超出折列 */
        static int[] gridSize(int count) {
            if (count <= 0) {
                return new int[]{0, 0};
            }
            int rows = Math.min(count, MAX_ROWS);
            int cols = (count + rows - 1) / rows;
            return new int[]{rows, cols};
        }

        /** 面板卡片像素宽高 {@code {width, height}}（与 {@link #buildCard} 的实际布局严格一致） */
        static int[] panelSize(int count) {
            int[] grid = gridSize(count);
            int rows = grid[0];
            int cols = grid[1];
            if (rows == 0) {
                return new int[]{0, 0};
            }
            int w = PADDING * 2 + cols * ItemSlot.SIZE + (cols - 1) * GAP;
            int h = PADDING * 2 + rows * ItemSlot.SIZE + (rows - 1) * GAP;
            return new int[]{w, h};
        }

        /**
         * 计算弹层左上角屏幕坐标 {@code {x, y}}：首选贴切换按钮<b>右侧</b>（顶边对齐——按钮在
         * 面板树区左缘内侧，右侧正对大片画布、不跨面板左边框也不撞 EMI/JEI 左侧书签栏）；
         * 右侧空间不足时若左侧放得下则翻到按钮左侧，最终按屏幕边界钳制保底可见。
         */
        static int[] place(int anchorX, int anchorY, int anchorW, int anchorH,
                           int panelW, int panelH, int screenW, int screenH) {
            int x = anchorX + anchorW + ANCHOR_GAP;
            if (screenW > 0 && x + panelW > screenW - EDGE_MARGIN) {
                int leftX = anchorX - ANCHOR_GAP - panelW;
                if (leftX >= EDGE_MARGIN) {
                    x = leftX;
                }
            }
            int maxX = Math.max(EDGE_MARGIN, screenW - panelW - EDGE_MARGIN);
            int maxY = Math.max(EDGE_MARGIN, screenH - panelH - EDGE_MARGIN);
            if (screenW > 0) {
                x = Math.max(EDGE_MARGIN, Math.min(x, maxX));
            }
            int y = anchorY;
            if (screenH > 0) {
                y = Math.max(EDGE_MARGIN, Math.min(y, maxY));
            }
            return new int[]{x, y};
        }
    }
}

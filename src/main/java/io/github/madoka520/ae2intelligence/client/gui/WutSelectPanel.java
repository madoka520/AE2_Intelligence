package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.ui.ItemSlot;
import io.github.madoka520.ae2intelligence.client.ui.UI;
import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.gui.WutCycleUi.Terminal;
import io.github.madoka520.ae2intelligence.network.records.SelectWutTerminal;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.OverlayContainer;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 无线通用终端的<b>终端选择小窗</b>：点树屏/管理总览的切换按钮打开，列出这台无线通用终端
 * 装了的全部终端（✔ 当前），点一台 = 切过去；点内容外 / ESC 关闭。逻辑对齐 ae2wtlib 新版
 * 终端选择按钮的弹出面板（{@code TerminalSelectionButton}，2026-12-14 用户定稿"新版本的无线
 * 终端是可以点开一个小窗口自行选择的"）；外观沿用本模组现成弹窗（{@code UI.Modal}，
 * 黑名单弹窗同款结构）。只在 ae2wtlib <b>≥19.5.0（带终端选择）</b>时使用——更早版本的
 * 切换按钮按之前的代码直接循环切换，不开本窗（{@code WutCycling.hasTerminalSelection} 分流，
 * 2026-12-14 用户定稿"对于以前版本的无线终端 就按之前的代码来吧 做个判断兜底"）。
 * open/close 显式维护 {@link #open} 标记——屏幕层的输入让位守卫依赖它与实际状态严格同步。
 */
public final class WutSelectPanel {

    /** 每行终端格数 */
    private static final int PER_ROW = 6;
    /** 小窗内容宽（左右内边距 6×2 + 一行格子：6 格 × 18 + 5 个间隔 × 2） */
    private static final int WIDTH = 12 + PER_ROW * ItemSlot.SIZE + (PER_ROW - 1) * 2;

    @Nullable
    private FlowLayout root;
    @Nullable
    private OverlayContainer<FlowLayout> overlay;
    private boolean open;

    /** 小窗是否处于打开状态（屏幕层输入让位的守卫依据） */
    public boolean isOpen() {
        return this.open;
    }

    /**
     * 打开小窗（已开着 / 没有可列的终端 = 无效果）。
     *
     * @param root      宿主屏幕的 uiRoot（根组件，弹窗挂在它上面）
     * @param terminals 这台无线通用终端装了的终端（含当前）
     * @param manager   宿主是样板管理总览 = true、合成树 = false（服务端据此取对应会话的 WUT）
     */
    public void open(FlowLayout root, List<Terminal> terminals, boolean manager) {
        if (this.open || terminals.isEmpty()) {
            return;
        }
        // UI.Modal 收口弹窗结构性配置（主题底/遮罩/点击外部关闭），slot 只填内容
        var overlay = UI.Modal(content -> this.buildContent(content, terminals, manager), WIDTH, this::close);
        root.child(overlay);
        this.overlay = overlay;
        this.root = root;
        this.open = true;
    }

    /** 关闭并卸载弹窗（同步复位 open 标记） */
    public void close() {
        this.open = false;
        var overlay = this.overlay;
        if (overlay == null) {
            return;
        }
        var root = this.root;
        if (root != null && overlay.parent() == root) {
            root.removeChild(overlay);
        }
        this.overlay = null;
        this.root = null;
    }

    /** 小窗内容（UI.Modal 的 slot）：标题行 + 终端格子（每行 PER_ROW 个，超出折行） */
    private void buildContent(FlowLayout content, List<Terminal> terminals, boolean manager) {
        var titleRow = Containers.horizontalFlow(Sizing.fixed(WIDTH - 12), Sizing.fixed(12));
        titleRow.child(Components.label(Component.translatable("gui.ae2intelligence.wut.select_title")
                        .withStyle(ChatFormatting.LIGHT_PURPLE)).color(Color.ofRgb(UiStyle.FLUIX)));
        content.child(titleRow);

        FlowLayout row = null;
        for (int i = 0; i < terminals.size(); i++) {
            if (i % PER_ROW == 0) {
                row = Containers.horizontalFlow(Sizing.content(), Sizing.content());
                row.gap(2);
                content.child(row);
            }
            var terminal = terminals.get(i);
            // 当前端子用主题色描边标出（ae2wtlib 面板同义：当前终端的格子带选中底）
            var slot = new ItemSlot(terminal.icon(), terminal.current() ? UiStyle.FLUIX : UiStyle.HUB);
            slot.tooltip(List.of(terminal.title()));
            slot.onLeftClick(() -> {
                this.close();
                PacketDistributor.sendToServer(new SelectWutTerminal(terminal.name(), manager));
            });
            row.child(slot);
        }
    }
}

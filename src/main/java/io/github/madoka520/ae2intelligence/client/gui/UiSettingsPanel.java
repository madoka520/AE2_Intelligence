package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.ClientConfig;
import io.github.madoka520.ae2intelligence.client.ui.CheckSlot;
import io.github.madoka520.ae2intelligence.client.ui.ItemSlot;
import io.github.madoka520.ae2intelligence.client.ui.UI;
import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.ui.owo.component.Components;
import io.github.madoka520.ae2intelligence.client.ui.owo.container.Containers;
import io.github.madoka520.ae2intelligence.client.ui.owo.container.FlowLayout;
import io.github.madoka520.ae2intelligence.client.ui.owo.container.OverlayContainer;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Color;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.VerticalAlignment;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.function.Consumer;

/**
 * 界面设置弹窗（两个终端标题行的齿轮按钮打开）：{@link UI#Modal} 全屏遮罩 + 居中
 * 内容卡，两行开关——菱形物品框 / 白色仿 AE 风格背景。范式同 {@link BlacklistPanel}：
 * open/close 显式维护 {@link #open} 标记，点遮罩外部或 ESC 关闭，弹窗打开期间宿主
 * 屏幕的画布输入让位（守卫读 {@link #isOpen()}）。
 * <p>
 * <b>开关在关闭时生效</b>：弹窗开着期间只改暂存值（界面不变色、布局不动），关闭时
 * 写回客户端配置并请宿主重建界面——颜色/外框是 build 时定进组件的，重建才换肤。
 * 重建必须推迟到下一帧 render（关闭动作发生在 owo 的事件派发里，当场拆整棵组件树
 * 不安全），宿主用待办标记接手。
 * <p>
 * 弹窗里只放标题和两个选项名，不写功能说明。
 */
public final class UiSettingsPanel {

    /** 宿主屏幕：借 uiRoot 挂 overlay；设置变化后请求重建界面 */
    public interface Host {

        FlowLayout uiRoot();

        void requestUiRebuild();
    }

    /** 内容卡宽度 */
    private static final int WIDTH = 180;
    /** 内容卡内的行宽（卡宽扣 UI.Modal 两侧 6px 内边距） */
    private static final int ROW_W = WIDTH - 12;

    private final Host host;
    @Nullable
    private OverlayContainer<FlowLayout> overlay;
    /** 暂存值（打开时取自配置，关闭时写回） */
    private boolean diamondFrames;
    private boolean aeBackground;
    private boolean open;

    public UiSettingsPanel(Host host) {
        this.host = host;
    }

    /** 弹窗是否处于打开状态（屏幕层输入让位的守卫依据） */
    public boolean isOpen() {
        return this.open;
    }

    /** 构建并挂载弹窗 overlay（重复调用无效果） */
    public void open() {
        if (this.open) {
            return;
        }
        this.diamondFrames = ClientConfig.diamondItemFrames();
        this.aeBackground = ClientConfig.aeStyleBackground();
        // UI.Modal 收口弹窗结构性配置（主题底/遮罩/点遮罩外部关闭），slot 只填内容
        var overlay = UI.Modal(this::buildContent, WIDTH, this::close);
        this.host.uiRoot().child(overlay);
        this.overlay = overlay;
        this.open = true;
    }

    /** 弹窗内容：标题行 + 两行开关 */
    private void buildContent(FlowLayout content) {
        var titleRow = Containers.horizontalFlow(Sizing.fixed(ROW_W), Sizing.fixed(18));
        titleRow.verticalAlignment(VerticalAlignment.CENTER);
        titleRow.child(Components.label(Component.translatable("gui.ae2intelligence.ui_settings"))
                .color(Color.ofRgb(UiStyle.flux())));
        content.child(titleRow);

        content.child(optionRow("gui.ae2intelligence.ui_settings.diamond_frames",
                this.diamondFrames, on -> this.diamondFrames = on));
        content.child(optionRow("gui.ae2intelligence.ui_settings.ae_background",
                this.aeBackground, on -> this.aeBackground = on));
    }

    /** 一行开关 = 勾选格 + 选项名。点击路由：点到勾选格由它自己切换并消费；点到
     *  文字或行空白时子件不消费，事件冒泡回行容器，由行切换同一格（owo 派发先子后父） */
    private static FlowLayout optionRow(String langKey, boolean initial, Consumer<Boolean> onToggle) {
        var row = Containers.horizontalFlow(Sizing.fixed(ROW_W), Sizing.fixed(ItemSlot.SIZE)).gap(6);
        row.verticalAlignment(VerticalAlignment.CENTER);
        var slot = new CheckSlot().checked(initial).onChanged(onToggle);
        row.child(slot);
        row.child(UI.Label(Component.translatable(langKey)));
        row.mouseDown().subscribe((mx, my, button) -> {
            if (button == 0) {
                slot.toggle();
                return true;
            }
            return false;
        });
        return row;
    }

    /** 关闭并卸载 overlay（同步复位 open 标记）：先摘弹层，再把变了的那一项写回配置；
     *  有变化才请宿主重建界面 */
    public void close() {
        this.open = false;
        if (this.overlay == null) {
            return;
        }
        var root = this.host.uiRoot();
        if (this.overlay.parent() == root) {
            root.removeChild(this.overlay);
        }
        this.overlay = null;

        boolean changed = this.diamondFrames != ClientConfig.diamondItemFrames()
                || this.aeBackground != ClientConfig.aeStyleBackground();
        if (!changed) {
            return;
        }
        ClientConfig.set(ClientConfig.DIAMOND_ITEM_FRAMES, this.diamondFrames);
        ClientConfig.set(ClientConfig.AE_STYLE_BACKGROUND, this.aeBackground);
        this.host.requestUiRebuild();
    }
}

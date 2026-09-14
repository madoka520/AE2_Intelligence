package io.github.madoka520.ae2intelligence.client.ui;

import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.OverlayContainer;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;

import java.util.function.Consumer;

/**
 * 组件门面（Vue 风格的声明式构造）：<b>props 前置 + slot（builder lambda）后置</b>——
 * {@code UI.Panel(292, 166, panel -> { panel.child(...); })}，slot 里只填内容，
 * 主题底色/描边/动效/间距等结构性配置由组件自身收口。项目通用 UI 组件全部收在
 * {@code client/ui}（一组件一文件），业务屏幕（client/gui）经本门面组装。
 * <p>
 * 约定：返回组件已按项目主题（{@link UiStyle} + 全息动效）完成基础外观；需要
 * 覆盖个别配置时在返回值上继续链式/调用（owo 流式），组件不做 props 爆炸。
 */
public final class UI {

    /** 工具类只放静态成员，禁止实例化 */
    private UI() {
    }

    /** 竖排<b>面板</b>（内边距 8）：见 {@link #Panel(int, int, Insets, Consumer)} */
    public static FlowLayout Panel(int width, int height, Consumer<FlowLayout> slot) {
        return Panel(width, height, Insets.of(8), slot);
    }

    /** 竖排<b>面板</b>（主题底+描边+全息动效+间距2；内边距可覆盖——个别屏幕有定稿的
     *  个性化边距，如树屏顶部收窄）：props 前置，slot 填充内容 */
    public static FlowLayout Panel(int width, int height, Insets padding, Consumer<FlowLayout> slot) {
        // owo 的通用方法（surface/padding）返回接口类型会截断链，配置分语句保住 FlowLayout
        var panel = Containers.verticalFlow(Sizing.fixed(width), Sizing.fixed(height));
        panel.surface(Surface.flat(UiStyle.PANEL_BG)
                .and(Surface.outline(UiStyle.PANEL_BORDER))
                .and(HoloPanelDecor.holo()));
        panel.padding(padding);
        panel.gap(2);
        slot.accept(panel);
        return panel;
    }

    /** <b>模态弹窗</b>（slot 在前，与示例签名一致）：全屏遮罩 + 居中内容卡，
     *  点击遮罩外部关闭（经 onClose 回调，调用方做完整收尾）、内容内空白挡住不穿透；
     *  返回 overlay，由调用方挂到 uiRoot */
    public static OverlayContainer<FlowLayout> Modal(Consumer<FlowLayout> slot, int width, Runnable onClose) {
        var content = Containers.verticalFlow(Sizing.fixed(width), Sizing.content());
        content.surface(Surface.flat(UiStyle.POPUP_BG)
                .and(Surface.outline(UiStyle.PANEL_BORDER))
                .and(HoloPanelDecor.holo()));
        content.padding(Insets.of(6));
        content.gap(2);
        slot.accept(content);
        // 链序：OverlayContainer 专属方法在前（通用方法会把链类型收窄成 Component）
        var overlay = Containers.overlay(content).closeOnClick(false);
        overlay.surface(Surface.flat(UiStyle.OVERLAY_DIM));
        overlay.zIndex(300);
        // 子组件已处理的点击不会走到这里；走到这里的一律消费：内容外 → 关闭，
        // 内容内空白 → 挡住，绝不穿透到底下 UI
        overlay.mouseDown().subscribe((mx, my, btn) -> {
            if (btn == 0 && !content.isInBoundingBox(mx, my)) {
                onClose.run();
            }
            return true;
        });
        return overlay;
    }

    /** 横向<b>行</b>（定宽高，内容经 slot 填充；垂直居中对齐子件） */
    public static FlowLayout Row(int width, int height, Consumer<FlowLayout> slot) {
        var row = Containers.horizontalFlow(Sizing.fixed(width), Sizing.fixed(height));
        row.verticalAlignment(io.wispforest.owo.ui.core.VerticalAlignment.CENTER);
        slot.accept(row);
        return row;
    }

    /** 竖向<b>列</b>（定宽，高随内容；内容经 slot 填充） */
    public static FlowLayout Col(int width, Consumer<FlowLayout> slot) {
        var col = Containers.verticalFlow(Sizing.fixed(width), Sizing.content());
        slot.accept(col);
        return col;
    }

    /** 全息<b>分隔线</b>（1px，主题描边色）——面板页眉/页脚对称装饰共用 */
    public static FlowLayout Divider(int width) {
        var divider = Containers.horizontalFlow(Sizing.fixed(width), Sizing.fixed(1));
        divider.surface(Surface.flat(UiStyle.PANEL_BORDER));
        return divider;
    }
}

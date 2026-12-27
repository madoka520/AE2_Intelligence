package io.github.madoka520.ae2intelligence.client.ui;

import io.github.madoka520.ae2intelligence.client.ui.owo.component.Components;
import io.github.madoka520.ae2intelligence.client.ui.owo.component.LabelComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.container.Containers;
import io.github.madoka520.ae2intelligence.client.ui.owo.container.FlowLayout;
import io.github.madoka520.ae2intelligence.client.ui.owo.container.OverlayContainer;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Color;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Insets;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Surface;
import net.minecraft.network.chat.Component;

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
        panel.surface(Surface.flat(UiStyle.panelBg())
                .and(Surface.outline(UiStyle.panelBorder()))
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
        content.surface(Surface.flat(UiStyle.popupBg())
                .and(Surface.outline(UiStyle.panelBorder()))
                .and(HoloPanelDecor.holo()));
        content.padding(Insets.of(6));
        content.gap(2);
        slot.accept(content);
        // 链序：OverlayContainer 专属方法在前（通用方法会把链类型收窄成 Component）
        var overlay = Containers.overlay(content).closeOnClick(false);
        overlay.surface(Surface.flat(UiStyle.overlayDim()));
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

    /** 全息<b>分隔线</b>（1px，主题描边色）——面板页眉/页脚对称装饰共用 */
    public static FlowLayout Divider(int width) {
        var divider = Containers.horizontalFlow(Sizing.fixed(width), Sizing.fixed(1));
        divider.surface(Surface.flat(UiStyle.panelBorder()));
        return divider;
    }

    /** <b>主题色文字标签</b>：owo 的 {@code Components.label} 默认白字（LabelComponent
     *  构造器把颜色初始化成 Color.WHITE，字节码实证），白色仿 AE 背景下不可见——面板内
     *  不带自备样式的文字一律经此构造，文字色 = {@link UiStyle#text()}（随配色主题） */
    public static LabelComponent Label(Component text) {
        return Components.label(text).color(Color.ofRgb(UiStyle.text()));
    }
}

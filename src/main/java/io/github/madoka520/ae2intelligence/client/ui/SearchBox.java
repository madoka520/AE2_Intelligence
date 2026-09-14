package io.github.madoka520.ae2intelligence.client.ui;

import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.component.TextBoxComponent;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.core.Component;
import io.wispforest.owo.ui.core.Easing;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.VerticalAlignment;

/**
 * 搜索框组件（client/ui 通用件，2026-09-14 用户定稿"聚焦变长特效"）：
 * <b>未聚焦短一点，聚焦平滑伸长到全宽</b>，失焦且无内容时收回——Web 搜索框的
 * focus-expand 交互。实现要点：
 * <ul>
 * <li><b>外层裁剪容器宽度恒定</b>（expandedW），内部输入框在恒定占位里伸缩——
 * 宿主行的布局数学（标题定宽/占位宽）不受动画影响，也不会挤压相邻按钮；</li>
 * <li>伸缩走 owo 原生 {@code AnimatableProperty<Sizing>}（SINE 缓动 ~10 tick），
 * 不是跳变；<b>锚左生长</b>（左缘不动，向右伸长，符合 Web 直觉）；</li>
 * <li>vanilla EditBox 边框四周各溢出 1px 的裁剪处理与既有做法一致（18px 高容器）。</li>
 * </ul>
 */
public final class SearchBox {

    /** 伸缩动画时长（tick，SINE 缓动） */
    private static final int ANIM_TICKS = 10;

    private final TextBoxComponent box;
    private final FlowLayout container;
    private final int collapsedW;
    private final int expandedW;

    private SearchBox(int collapsedW, int expandedW, int containerW) {
        this.collapsedW = collapsedW;
        this.expandedW = expandedW;
        this.box = Components.textBox(Sizing.fixed(collapsedW));
        this.box.setHint(net.minecraft.network.chat.Component.translatable("gui.ae2intelligence.search"));
        var boxComponent = (Component) (Object) this.box;
        boxComponent.verticalSizing(Sizing.fixed(16));
        // 恒定占位的裁剪容器：宽度永远是展开宽（宿主行布局不动），输入框在其中伸缩
        this.container = Containers.horizontalFlow(Sizing.fixed(containerW), Sizing.fixed(18));
        this.container.horizontalAlignment(HorizontalAlignment.LEFT);
        this.container.verticalAlignment(VerticalAlignment.CENTER);
        this.container.child(boxComponent);
        boxComponent.focusGained().subscribe(source -> this.width(this.expandedW));
        boxComponent.focusLost().subscribe(() -> {
            if (this.box.getValue().isEmpty()) {
                this.width(this.collapsedW);
            }
        });
    }

    /**
     * @param collapsedW  未聚焦宽（输入框本体；收起态视觉）
     * @param expandedW   聚焦展开宽（输入框本体）
     * @param containerW  外层恒定占位宽（宿主行按它做布局数学；含边框溢出的余量由调用方给）
     */
    public static SearchBox of(int collapsedW, int expandedW, int containerW) {
        return new SearchBox(collapsedW, expandedW, containerW);
    }

    /** 恒定宽容器（挂进宿主行；别改它的宽度——行布局按 expandedW 算好的） */
    public FlowLayout container() {
        return this.container;
    }

    /** 输入框本体（订阅 onChanged / 取值 / 跨重建恢复文本用） */
    public TextBoxComponent box() {
        return this.box;
    }

    /** 平滑调宽（owo AnimatableProperty<Sizing>，SINE 缓动） */
    private void width(int target) {
        ((Component) (Object) this.box).horizontalSizing()
                .animate(ANIM_TICKS, Easing.SINE, Sizing.fixed(target));
    }
}

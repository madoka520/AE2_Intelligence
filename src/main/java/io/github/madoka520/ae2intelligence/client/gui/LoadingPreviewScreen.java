package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.ui.HoloPanelDecor;
import io.github.madoka520.ae2intelligence.client.ui.LoadingIndicator;
import io.github.madoka520.ae2intelligence.client.ui.UI;
import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 加载动画预览屏（2026-09-15，测试物品 loading_test 右键打开）：居中全息面板内
 * 自适应放大到窗口高 88%（用户定稿"窗口太小看不出效果"），常驻循环播放——供
 * 游戏内直接检视动画观感与各尺寸可读性（树屏的真实加载空窗太短、且首开卡顿会把
 * 渲染线程整个冻住，不适合做视觉验收）。纯客户端屏（无菜单/无网络），ESC 关闭。
 * <p>
 * 范式：{@code BaseOwoScreen<FlowLayout>}（本模组首个非容器屏——树屏走容器屏是
 * EMI 侧边栏硬编码只认 AbstractContainerScreen 所迫，本屏无查看器集成无此约束）。
 */
public class LoadingPreviewScreen extends BaseOwoScreen<FlowLayout> {

    /** 预览面板底色（比主面板 PANEL_BG 略透——独立预览窗观感） */
    private static final int PANEL_BG = 0xC80A0E14;

    public LoadingPreviewScreen() {
        super(Component.translatable("gui.ae2intelligence.loading_preview"));
    }

    /** 测试物品 use() 的客户端分支入口（服务端永不触达本类——Java 惰性类加载） */
    public static void open() {
        net.minecraft.client.Minecraft.getInstance().setScreen(new LoadingPreviewScreen());
    }

    @Override
    protected OwoUIAdapter<FlowLayout> createAdapter() {
        return OwoUIAdapter.create(this, Containers::verticalFlow);
    }

    @Override
    protected void build(FlowLayout root) {
        root.surface(Surface.flat(PANEL_BG));
        root.horizontalAlignment(HorizontalAlignment.CENTER);
        root.verticalAlignment(VerticalAlignment.CENTER);

        // 自适应放大: 按窗口高撑到 ~88%(留标题/页脚), 竖版比例 607/440 —— 看清效果用
        var win = net.minecraft.client.Minecraft.getInstance().getWindow();
        int h = Math.min(Math.round(win.getGuiScaledHeight() * 0.88f), 607);
        int w = Math.round(h * 440f / 607f);
        var panel = UI.Panel(w + 16, h + 64, p -> {
            p.child(centeredLabel(
                    Component.literal("::").append(this.title.copy()).withStyle(ChatFormatting.BOLD),
                    UiStyle.FLUIX, w));
            p.child(UI.Divider(w));
            p.child(new LoadingIndicator(w, h));
            p.child(centeredLabel(Component.literal("loop 4.3s :: ESC close"),
                    UiStyle.DIM_TEXT, w));
        });
        root.child(panel);
    }

    /** 全宽居中文字标签（标题/页脚共用） */
    private static LabelComponent centeredLabel(Component text, int color, int width) {
        var label = Components.label(text).color(Color.ofRgb(color));
        label.horizontalSizing(Sizing.fixed(width));
        label.horizontalTextAlignment(HorizontalAlignment.CENTER);
        return label;
    }

    /** 每帧喂全息装饰鼠标坐标（checkerboard 交互点亮，同树屏/管理总览） */
    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        HoloPanelDecor.mouse(mouseX, mouseY);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}

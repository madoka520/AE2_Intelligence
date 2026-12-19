package io.github.madoka520.ae2intelligence.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.network.chat.Component;

/**
 * 全息风格小按钮（vanilla 容器屏用——owo 屏走门面）：面板底色 + 主题青描边、
 * 悬停增亮（底色浮层 + 描边/文字切主题青），自绘无边框贴图，与 HoloPanelDecor
 * 面板同观感。小尺寸（16px 高/宽）下 vanilla Button 贴图会碎裂，故自绘。
 */
public class HoloButton extends AbstractButton {

    private final Runnable action;

    public HoloButton(int x, int y, int width, int height, Component label, Runnable action) {
        super(x, y, width, height, label);
        this.action = action;
    }

    @Override
    public void onPress() {
        this.action.run();
    }

    @Override
    protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {
        this.defaultButtonNarrationText(output);
    }

    @Override
    protected void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        var font = Minecraft.getInstance().font;
        boolean hover = this.isHovered();
        // 底色 = 面板底 + 悬停青色浮层
        guiGraphics.fill(this.getX(), this.getY(), this.getX() + this.width, this.getY() + this.height,
                UiStyle.panelBg());
        if (hover) {
            guiGraphics.fill(this.getX(), this.getY(), this.getX() + this.width, this.getY() + this.height,
                    UiStyle.hoverTint());
        }
        PixelShapes.outline(guiGraphics, this.getX(), this.getY(), this.width, this.height,
                hover ? UiStyle.flux() : UiStyle.panelBorder());
        String text = this.getMessage().getString();
        int tx = this.getX() + (this.width - font.width(text)) / 2;
        int ty = this.getY() + (this.height - font.lineHeight) / 2;
        guiGraphics.drawString(font, text, tx, ty, hover ? UiStyle.flux() : UiStyle.dimText(), false);
    }
}

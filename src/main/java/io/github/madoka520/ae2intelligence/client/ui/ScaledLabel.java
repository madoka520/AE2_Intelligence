package io.github.madoka520.ae2intelligence.client.ui;

import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * 缩字号适配的单行标签：文字超出自身份量宽时等比缩小字号完整显示一行
 * （NEVER 截断省略号——状态行 {@code ::NODES:n BLANK:n} 的长度随树规模增长，
 * 截断会丢数据）。放得下时保持原字号（缩放只在溢出时发生）。缩放绘制与
 * TreeGraph 右下角缩放百分比读数同款（owo drawText 带 scale 参数）。
 * 范式同 {@link GlyphSlotButton}：自绘无子件组件，定位尺寸由调用方定。
 */
public class ScaledLabel extends BaseComponent {

    private Component text = Component.empty();
    private int color = 0xFFFFFFFF;

    public ScaledLabel() {
        this.sizing(Sizing.content(), Sizing.fixed(9));
    }

    public ScaledLabel text(Component text) {
        this.text = text;
        return this;
    }

    public ScaledLabel color(int color) {
        this.color = color;
        return this;
    }

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        var font = Minecraft.getInstance().font;
        int textW = font.width(this.text);
        if (textW <= 0 || this.width <= 0) {
            return;
        }
        float scale = Math.min(1f, this.width / (float) textW);
        context.drawText(this.text, this.x, this.y + (this.height - 8 * scale) / 2f, scale, this.color);
    }
}

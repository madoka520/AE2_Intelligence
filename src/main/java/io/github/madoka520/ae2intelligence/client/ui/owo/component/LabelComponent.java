package io.github.madoka520.ae2intelligence.client.ui.owo.component;

import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Color;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIDrawContext;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** 文字标签（与 owo 同名）：内容尺寸 = 字宽 × 行高，带阴影 */
public class LabelComponent extends BaseComponent {

    /** 默认行高（原版字体的行高） */
    public static final int DEFAULT_LINE_HEIGHT = 9;

    /** 文字 */
    protected Component text;

    /** 颜色 */
    protected Color color = Color.WHITE;

    /** 行高 */
    protected int lineHeight = DEFAULT_LINE_HEIGHT;

    public LabelComponent(Component text) {
        this.text = text;
        this.horizontalSizing = Sizing.content();
        this.verticalSizing = Sizing.content();
    }

    public LabelComponent text(Component text) {
        this.text = text;
        return this;
    }

    public Component text() {
        return this.text;
    }

    public LabelComponent color(Color color) {
        this.color = color;
        return this;
    }

    public Color color() {
        return this.color;
    }

    public LabelComponent lineHeight(int lineHeight) {
        this.lineHeight = lineHeight;
        return this;
    }

    public int lineHeight() {
        return this.lineHeight;
    }

    @Override
    protected int determineHorizontalContentSize(Sizing sizing) {
        return Minecraft.getInstance().font.width(this.text);
    }

    @Override
    protected int determineVerticalContentSize(Sizing sizing) {
        return this.lineHeight;
    }

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTicks, float delta) {
        context.drawText(this.text, this.x, this.y, 1f, this.color.argb());
    }
}

package io.github.madoka520.ae2intelligence.client.ui.owo.component;

import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/** 组件工厂（与 owo 同名） */
public final class Components {

    /** 工具类只放静态成员，禁止实例化 */
    private Components() {
    }

    /** 文字标签（白字，默认行高） */
    public static LabelComponent label(net.minecraft.network.chat.Component text) {
        return new LabelComponent(text);
    }

    /** 单行文本输入框 */
    public static TextBoxComponent textBox(Sizing horizontalSizing) {
        return new TextBoxComponent(horizontalSizing);
    }

    /** 带占位文案的单行文本输入框 */
    public static TextBoxComponent textBox(Sizing horizontalSizing, String text) {
        return textBox(horizontalSizing).text(text);
    }

    /** 物品图标 */
    public static ItemComponent item(@Nullable ItemStack stack) {
        return new ItemComponent(stack);
    }
}

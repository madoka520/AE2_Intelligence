package io.github.madoka520.ae2intelligence.client.ui.owo.component;

import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIDrawContext;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Size;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;
import io.github.madoka520.ae2intelligence.client.ui.owo.util.EventSource;
import io.github.madoka520.ae2intelligence.client.ui.owo.util.FocusHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;

/**
 * 单行文本输入框（与 owo 同名；owo 里它直接继承原版 EditBox）。1.20.1 的 EditBox 建好以后
 * 改不了宽高，所以这里改成"包一个 EditBox、尺寸变了就重建"——文字 / 光标外的配置都留着。
 * 默认 16px 高，原版边框向四周各溢出 1px，视觉 18px，与槽位 / 按钮同高。
 */
public class TextBoxComponent extends BaseComponent {

    /** 文本变化监听器 */
    @FunctionalInterface
    public interface OnChanged {
        void onChanged(String value);
    }

    /** 默认高度（原版 EditBox 的内容高） */
    public static final int DEFAULT_HEIGHT = 16;

    /** 文本变化事件 */
    protected final EventSource<OnChanged> changedEvents = new EventSource<>();

    /** 原版输入框 */
    @Nullable
    protected EditBox editBox;

    /** 当前文本 */
    protected String textValue = "";

    /** 占位文案 */
    @Nullable
    protected net.minecraft.network.chat.Component hint;

    protected int maxLength = 32;
    protected boolean bordered = true;
    protected boolean editable = true;
    protected int textColor = 0xE0E0E0;
    protected int textColorUneditable = 0x707070;

    /** 重建输入框期间不触发文本变化事件 */
    private boolean syncing = false;

    public TextBoxComponent(Sizing horizontalSizing) {
        this.horizontalSizing = horizontalSizing;
        this.verticalSizing = Sizing.fixed(DEFAULT_HEIGHT);
    }

    /** 包着的原版输入框（没布局过 = null） */
    @Nullable
    public EditBox editBox() {
        return this.editBox;
    }

    /** 文本变化事件 */
    public EventSource<OnChanged> onChanged() {
        return this.changedEvents;
    }

    /** 设置文本（会触发文本变化事件） */
    public TextBoxComponent text(String text) {
        if (this.editBox != null) {
            this.editBox.setValue(text);
        } else {
            this.textValue = text;
            this.emitChanged(text);
        }
        return this;
    }

    public String getValue() {
        return this.textValue;
    }

    public TextBoxComponent setValue(String value) {
        return this.text(value);
    }

    public TextBoxComponent setHint(net.minecraft.network.chat.Component hint) {
        this.hint = hint;
        if (this.editBox != null) {
            this.editBox.setHint(hint);
        }
        return this;
    }

    public TextBoxComponent setMaxLength(int maxLength) {
        this.maxLength = maxLength;
        if (this.editBox != null) {
            this.editBox.setMaxLength(maxLength);
        }
        return this;
    }

    public TextBoxComponent setBordered(boolean bordered) {
        this.bordered = bordered;
        if (this.editBox != null) {
            this.editBox.setBordered(bordered);
        }
        return this;
    }

    public TextBoxComponent setEditable(boolean editable) {
        this.editable = editable;
        if (this.editBox != null) {
            this.editBox.setEditable(editable);
        }
        return this;
    }

    public TextBoxComponent setTextColor(int color) {
        this.textColor = color;
        if (this.editBox != null) {
            this.editBox.setTextColor(color);
        }
        return this;
    }

    public TextBoxComponent setTextColorUneditable(int color) {
        this.textColorUneditable = color;
        if (this.editBox != null) {
            this.editBox.setTextColorUneditable(color);
        }
        return this;
    }

    /** 文本过滤（原版语义） */
    public TextBoxComponent setFilter(java.util.function.Predicate<String> filter) {
        if (this.editBox != null) {
            this.editBox.setFilter(filter);
        }
        return this;
    }

    /** 原版输入框的响应器（与 onChanged 等价的另一种订阅方式） */
    public void setResponder(java.util.function.Consumer<String> responder) {
        this.onChanged().subscribe(responder::accept);
    }

    private void emitChanged(String value) {
        if (this.syncing) {
            return;
        }
        for (OnChanged listener : this.changedEvents.listeners()) {
            listener.onChanged(value);
        }
    }

    // ---------- 焦点 / 输入 ----------

    /** 鼠标点击可以聚焦（点别处适配器会清焦点） */
    @Override
    public boolean canFocus(FocusSource source) {
        return source == FocusSource.MOUSE_CLICK || source == FocusSource.KEYBOARD_TRACE;
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (this.editBox != null) {
            this.editBox.setFocused(focused);
        }
    }

    @Override
    public boolean onMouseDown(double mouseX, double mouseY, int button) {
        boolean handled = this.editBox != null && this.editBox.mouseClicked(mouseX, mouseY, button);
        return handled || super.onMouseDown(mouseX, mouseY, button);
    }

    @Override
    public boolean onMouseDrag(double mouseX, double mouseY, double dragX, double dragY, int button) {
        return this.editBox != null && this.editBox.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean onKeyPress(int keyCode, int scanCode, int modifiers) {
        return this.editBox != null && this.editBox.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean onCharTyped(char codePoint, int modifiers) {
        return this.editBox != null && this.editBox.charTyped(codePoint, modifiers);
    }

    // ---------- 布局 / 绘制 ----------

    @Override
    public void layout(Size space) {
        super.layout(space);
        this.syncEditBox();
    }

    /** 输入框与自己的外框对齐；宽高变了就重建 */
    private void syncEditBox() {
        if (this.editBox == null
                || this.editBox.getWidth() != this.width
                || this.editBox.getHeight() != this.height) {
            this.syncing = true;
            try {
                EditBox box = new EditBox(Minecraft.getInstance().font, this.x, this.y,
                        Math.max(0, this.width), Math.max(8, this.height), net.minecraft.network.chat.Component.literal(""));
                box.setMaxLength(this.maxLength);
                box.setBordered(this.bordered);
                box.setEditable(this.editable);
                box.setTextColor(this.textColor);
                box.setTextColorUneditable(this.textColorUneditable);
                if (this.hint != null) {
                    box.setHint(this.hint);
                }
                box.setResponder(value -> {
                    this.textValue = value;
                    this.emitChanged(value);
                });
                box.setValue(this.textValue);
                box.setFocused(this.isFocused());
                this.editBox = box;
            } finally {
                this.syncing = false;
            }
        } else {
            this.editBox.setX(this.x);
            this.editBox.setY(this.y);
        }
    }

    /** 光标闪烁靠原版输入框的帧计数，每帧推进一次 */
    @Override
    public void update(float delta, int mouseX, int mouseY) {
        super.update(delta, mouseX, mouseY);
        if (this.editBox != null) {
            this.editBox.tick();
            this.editBox.setX(this.x);
            this.editBox.setY(this.y);
        }
    }

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTicks, float delta) {
        if (this.editBox != null) {
            this.editBox.render(context, mouseX, mouseY, partialTicks);
        }
    }
}

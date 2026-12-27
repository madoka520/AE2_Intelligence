package io.github.madoka520.ae2intelligence.client.ui;

import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIDrawContext;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;

import javax.annotation.Nullable;
import java.util.function.Consumer;

/**
 * 勾选格（界面设置弹窗的开关项）：18×18 槽位观感，选中时槽内画勾，左键切换。
 * <p>
 * 自绘无子件，范式同 {@link GlyphSlotButton}——owo 的悬停判定只认 childAt 命中的
 * 最深层组件，容器装子件会把悬停整个吃掉。取色全部实时取自 {@link UiStyle}
 * （不缓存成字段），配色主题切换后无需重建组件。
 * <p>
 * 本格只管自己那 18px 的点击；"点选项文字也算点这一行"由行容器路由到
 * {@link #toggle()}（owo 派发先子后父：点到本格时本格已消费，行容器不会再收到）。
 */
public class CheckSlot extends BaseComponent {

    public static final int SIZE = ItemSlot.SIZE;

    private boolean checked;
    @Nullable
    private Consumer<Boolean> onChanged;
    private boolean hovering;

    public CheckSlot() {
        this.sizing(Sizing.fixed(SIZE), Sizing.fixed(SIZE));
        this.mouseEnter().subscribe(() -> this.hovering = true);
        this.mouseLeave().subscribe(() -> this.hovering = false);
        this.mouseDown().subscribe((x, y, button) -> {
            if (button == 0) {
                this.toggle();
                return true;
            }
            return false;
        });
    }

    /** 初始选中状态（流式设值；不发回调） */
    public CheckSlot checked(boolean checked) {
        this.checked = checked;
        return this;
    }

    /** 是否选中 */
    public boolean checked() {
        return this.checked;
    }

    /** 状态变化回调（流式设值；触发方 = 本格左键或 {@link #toggle()}） */
    public CheckSlot onChanged(Consumer<Boolean> callback) {
        this.onChanged = callback;
        return this;
    }

    /** 切换选中状态并通知回调 */
    public void toggle() {
        this.checked = !this.checked;
        if (this.onChanged != null) {
            this.onChanged.accept(this.checked);
        }
    }

    /** 自绘：槽位底 + 描边（选中 = 主题色并画勾；未选中 = 面板描边，悬停提亮成文字色） */
    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        int x = this.x;
        int y = this.y;
        int frame = this.checked
                ? UiStyle.flux()
                : (this.hovering ? UiStyle.text() : UiStyle.panelBorder());
        context.fill(x, y, x + SIZE, y + SIZE, (frame & 0x00FFFFFF) | UiStyle.statusAlpha());
        PixelShapes.outline(context, x, y, SIZE, SIZE, frame);
        if (this.checked) {
            GlyphSlotButton.CHECK.paint(context, x + SIZE / 2, y + SIZE / 2, UiStyle.flux());
        }
    }
}

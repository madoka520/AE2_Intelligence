package io.github.madoka520.ae2intelligence.client.gui;

import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * 通用物品格子：图标 + AE2 风格数量（右下角）+ 可选状态色描边。
 * <p>
 * 数量锚定在方框右下角（与方框尺寸联动），数量 ≤1 不显示。
 */
public class SlotComponent extends BaseComponent {

    public static final int SIZE = 18;

    @Nullable
    private ItemStack stack;
    private int frameColor = 0xFF8B8B8B;
    @Nullable
    private Runnable onLeftClick;

    public SlotComponent() {
        this.sizing(Sizing.fixed(SIZE), Sizing.fixed(SIZE));
        this.mouseDown().subscribe((x, y, button) -> {
            if (button == 0 && this.onLeftClick != null) {
                this.onLeftClick.run();
                return true;
            }
            return false;
        });
    }

    public SlotComponent(@Nullable ItemStack stack, int frameColor) {
        this();
        this.stack = stack;
        this.frameColor = frameColor;
    }

    public SlotComponent stack(ItemStack stack) {
        this.stack = stack;
        return this;
    }

    public SlotComponent frameColor(int color) {
        this.frameColor = color;
        return this;
    }

    public SlotComponent onLeftClick(Runnable action) {
        this.onLeftClick = action;
        return this;
    }

    @Nullable
    public ItemStack stack() {
        return this.stack;
    }

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        int x = this.x;
        int y = this.y;

        // 格子底色 + 描边
        int bgColor = (this.frameColor & 0x00FFFFFF) | 0x30000000;
        context.fill(x, y, x + SIZE, y + SIZE, bgColor);
        context.fill(x, y, x + SIZE, y + 1, this.frameColor);
        context.fill(x, y + SIZE - 1, x + SIZE, y + SIZE, this.frameColor);
        context.fill(x, y, x + 1, y + SIZE, this.frameColor);
        context.fill(x + SIZE - 1, y, x + SIZE, y + SIZE, this.frameColor);

        if (this.stack == null || this.stack.isEmpty()) {
            return;
        }

        // 物品图标（z=-200，低于 JEI ghost ingredient 的渲染层级，
        // 拖拽时 JEI 的悬浮物品不会被格子内容遮盖）
        var pose = context.pose();
        pose.pushPose();
        pose.translate(0, 0, -200);
        context.renderItem(this.stack, x + 1, y + 1);
        pose.popPose();

        // 数量（右下角，相对于方框绝对定位）
        var font = Minecraft.getInstance().font;
        StackSizeRenderer.render(context, font, x, y, this.stack.getCount());

        // 悬停 tooltip
        if (mouseX >= x && mouseX < x + SIZE && mouseY >= y && mouseY < y + SIZE) {
            this.tooltip(java.util.List.of(this.stack.getHoverName()));
        }
    }
}

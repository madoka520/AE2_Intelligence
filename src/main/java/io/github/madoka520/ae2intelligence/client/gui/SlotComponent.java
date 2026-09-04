package io.github.madoka520.ae2intelligence.client.gui;

import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * 通用物品格子：图标 + AE2 风格数量（右下角，0.666x 缩放，白字+深底阴影）+ 可选状态色描边。
 * 用于网络物品网格、玩家物品栏、树图节点等一切需要展示"物品+数量"的场景。
 * <p>
 * 数量为 1 或 0 时不显示（与 MC 原版/ AE2 一致）。
 */
public class SlotComponent extends BaseComponent {

    private static final int SIZE = 18;
    private static final float COUNT_SCALE = 0.666f;
    private static final int SHADOW_COLOR = 0x413F54;

    @Nullable
    private ItemStack stack;
    @Nullable
    private String itemId;
    private int frameColor;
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

    public SlotComponent(ItemStack stack, @Nullable String itemId, int frameColor) {
        this();
        this.stack = stack;
        this.itemId = itemId;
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

        // 物品图标
        if (this.stack != null && !this.stack.isEmpty()) {
            context.renderItem(this.stack, x + 1, y + 1);

            // AE2 StackSizeRenderer 数量（右下角）
            int count = this.stack.getCount();
            if (count > 1) {
                this.drawCount(context, x, y, String.valueOf(count));
            }

            // 悬停 tooltip（owo 层做，这里只画物品名）
            if (mouseX >= x && mouseX < x + SIZE && mouseY >= y && mouseY < y + SIZE) {
                this.tooltip(java.util.List.of(this.stack.getHoverName()));
            }
        }
    }

    /** AE2 StackSizeRenderer 公式：x+16+2-tw*scale, y+16-5*scale */
    private void drawCount(OwoUIDrawContext context, int slotX, int slotY, String text) {
        var font = Minecraft.getInstance().font;
        int tw = font.width(text);
        float tx = slotX + SIZE - 1 + 2 - tw * COUNT_SCALE;
        float ty = slotY + SIZE - 1 - 5 * COUNT_SCALE;
        var pose = context.pose();
        pose.pushPose();
        pose.translate(tx, ty, 0);
        pose.scale(COUNT_SCALE, COUNT_SCALE, 1);
        context.drawString(font, text, 1, 1, SHADOW_COLOR, false);
        context.drawString(font, text, 0, 0, 0xFFFFFF, false);
        pose.popPose();
    }
}

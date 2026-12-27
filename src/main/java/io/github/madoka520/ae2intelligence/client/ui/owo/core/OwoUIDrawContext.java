package io.github.madoka520.ae2intelligence.client.ui.owo.core;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 绘制上下文：原版 {@link GuiGraphics} 之上加 owo 的几个便捷画法（带缩放的文字、描边矩形、等比缩放的物品）。
 * 与屏幕共用手里的缓冲源（物品 / 文字批次的刷新行为和原版一致）。原版 {@link GuiGraphics} 的姿态矩阵
 * 是私有 final 的，本实例的矩阵独立于屏幕那份；屏幕在调用界面树绘制时矩阵是单位阵，所以不需要搬运。
 */
public class OwoUIDrawContext extends GuiGraphics {

    public OwoUIDrawContext(Minecraft minecraft) {
        super(minecraft, minecraft.renderBuffers().bufferSource());
    }

    /** 从屏幕的图形上下文取得（共享缓冲源；姿态矩阵是新的一份） */
    public static OwoUIDrawContext of(GuiGraphics graphics) {
        return new OwoUIDrawContext(Minecraft.getInstance());
    }

    /** 每帧开头调用：矩阵复位 */
    public void reset() {
        this.pose().clear();
    }

    /** 1px 描边矩形 */
    public void drawRectOutline(int x, int y, int width, int height, int color) {
        this.fill(x, y, x + width, y + 1, color);
        this.fill(x, y + height - 1, x + width, y + height, color);
        this.fill(x, y, x + 1, y + height, color);
        this.fill(x + width - 1, y, x + width, y + height, color);
    }

    /**
     * 带阴影的文字，可缩放
     *
     * @param x     左上角 x
     * @param y     左上角 y
     * @param scale 缩放（1 = 原始字号）
     * @param color ARGB
     */
    public void drawText(Component text, float x, float y, float scale, int color) {
        PoseStack pose = this.pose();
        pose.pushPose();
        pose.translate(x, y, 0f);
        pose.scale(scale, scale, 1f);
        this.drawString(Minecraft.getInstance().font, text, 0, 0, color);
        pose.popPose();
    }

    /** 组件 tooltip（文字行；换行 / 贴边 / 层深都走原版） */
    public void drawTooltip(List<Component> lines, int x, int y) {
        this.renderComponentTooltip(Minecraft.getInstance().font, lines, x, y);
    }

    /** 把物品图标等比缩放后画满 (x, y, width, height) 居中（不带格子底） */
    public void drawItem(ItemStack stack, int x, int y, int width, int height) {
        if (stack.isEmpty() || width <= 0 || height <= 0) {
            return;
        }
        float scale = Mth.clamp(Math.min(width, height) / 16f, 0.01f, 1f);
        PoseStack pose = this.pose();
        pose.pushPose();
        pose.translate(x + width / 2f, y + height / 2f, 0f);
        pose.scale(scale, scale, 1f);
        pose.translate(-8f, -8f, 0f);
        this.renderItem(stack, 0, 0);
        pose.popPose();
    }
}

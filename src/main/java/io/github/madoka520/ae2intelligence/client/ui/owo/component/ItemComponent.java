package io.github.madoka520.ae2intelligence.client.ui.owo.component;

import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIDrawContext;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 物品图标（与 owo 同名）：默认 16×16，不带格子底（底色 / 描边由业务侧的格子组件自己画）；
 * 开了 {@link #setTooltipFromStack} 之后 tooltip 取物品自己的，悬停时重新组装（角标行等跟着变）；
 * 业务显式设置过 tooltip 的格子（按钮类，自己带说明）不被物品 tooltip 覆盖。
 */
public class ItemComponent extends BaseComponent {

    /** 物品堆 */
    @Nullable
    protected ItemStack stack;

    /** tooltip 是否取物品自己的 */
    protected boolean setTooltipFromStack = false;

    /** 业务给过显式 tooltip（按钮类的格子自己带说明） */
    protected boolean explicitTooltip = false;

    /** 正在组装物品 tooltip（期间写回 tooltip 不算显式） */
    private boolean updating = false;

    public ItemComponent(@Nullable ItemStack stack) {
        this.stack = stack;
        this.sizing(Sizing.fixed(16), Sizing.fixed(16));
    }

    /** 换物品堆（取物品 tooltip 的格子随之刷新；换物品后不再算"带显式 tooltip"） */
    public ItemComponent stack(ItemStack stack) {
        this.stack = stack;
        this.explicitTooltip = false;
        if (this.setTooltipFromStack) {
            this.updateTooltipForStack();
        }
        return this;
    }

    /** 物品堆（没设过 = 空） */
    public ItemStack stack() {
        return this.stack == null ? ItemStack.EMPTY : this.stack;
    }

    /** 是否取物品自己的 tooltip；打开时立即组装一次 */
    public ItemComponent setTooltipFromStack(boolean value) {
        this.setTooltipFromStack = value;
        if (value) {
            this.refreshTooltip();
        }
        return this;
    }

    public boolean setTooltipFromStack() {
        return this.setTooltipFromStack;
    }

    /** 显式 tooltip（业务给了说明的格子不再被物品 tooltip 覆盖） */
    @Override
    public ItemComponent tooltip(List<net.minecraft.network.chat.Component> tooltip) {
        if (!this.updating) {
            this.explicitTooltip = true;
        }
        super.tooltip(tooltip);
        return this;
    }

    /**
     * 悬停时重新组装 tooltip（适配器对悬停链上的物品格调用）。只处理"取物品自己的 tooltip 且没有显式
     * tooltip"的格子；组装期间子类的覆写经 {@link #tooltip(List)} 写回结果，不算显式。
     */
    public void refreshTooltip() {
        if (!this.setTooltipFromStack || this.explicitTooltip) {
            return;
        }
        this.updating = true;
        try {
            this.updateTooltipForStack();
        } finally {
            this.updating = false;
        }
    }

    /** 由物品堆组装 tooltip 文字行（子类可覆写：过滤 / 追加） */
    protected void updateTooltipForStack() {
        ItemStack held = this.stack();
        if (held.isEmpty()) {
            this.tooltip = List.of();
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        List<net.minecraft.network.chat.Component> lines = new ArrayList<>(held.getTooltipLines(
                minecraft.player,
                minecraft.options.advancedItemTooltips ? TooltipFlag.ADVANCED : TooltipFlag.NORMAL));
        this.tooltip = lines;
    }

    @Override
    protected int determineHorizontalContentSize(Sizing sizing) {
        return 16;
    }

    @Override
    protected int determineVerticalContentSize(Sizing sizing) {
        return 16;
    }

    /** 图标等比缩放后画满自己的外框并居中 */
    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTicks, float delta) {
        context.drawItem(this.stack(), this.x, this.y, this.width, this.height);
    }
}

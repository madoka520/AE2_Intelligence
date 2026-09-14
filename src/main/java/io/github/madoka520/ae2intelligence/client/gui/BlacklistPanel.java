package io.github.madoka520.ae2intelligence.client.gui;

import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.OverlayContainer;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import io.github.madoka520.ae2intelligence.network.records.ToggleBlacklist;
import io.github.madoka520.ae2intelligence.network.records.ToggleMachineBlacklist;
/**
 * 黑名单管理弹窗（从 SmartTreeScreen 抽出）：owo 原生 OverlayContainer 全屏遮罩 +
 * 居中内容；点条目移除、点外部关闭、ESC 由屏幕层拦截关闭。
 * open/close 显式维护 {@link #open} 标记——屏幕的输入守卫依赖它与实际状态严格同步。
 */
public final class BlacklistPanel {

    private final SmartTreeScreen screen;
    @Nullable
    private OverlayContainer<FlowLayout> overlay;
    @Nullable
    private FlowLayout rows;
    private boolean open;

    /** @param screen 宿主屏幕（读黑名单数据、借 uiRoot 挂载 overlay） */
    BlacklistPanel(SmartTreeScreen screen) {
        this.screen = screen;
    }

    /** 弹窗是否处于打开状态（屏幕层输入让位的守卫依据） */
    public boolean isOpen() {
        return this.open;
    }

    /** 构建并挂载弹窗 overlay（标题行 + 可滚动条目列表 + 底部提示；重复调用无效果） */
    void open() {
        if (this.open) {
            return;
        }
        var content = Containers.verticalFlow(Sizing.fixed(220), Sizing.content());
        content.surface(Surface.flat(UiStyle.POPUP_BG).and(Surface.outline(UiStyle.PANEL_BORDER))
                .and(HoloPanelDecor.holo()));
        content.padding(Insets.of(6));
        content.gap(2);

        // 标题行（全定宽）：标题定宽占满左侧余量 + X 贴右缘——与 PatternManageScreen
        // 标题行同款方案（fill 弹簧在常规面板行内实锤翻车，勿再引入）
        var titleRow = Containers.horizontalFlow(Sizing.fixed(208), Sizing.fixed(18));
        titleRow.gap(2);
        titleRow.verticalAlignment(VerticalAlignment.CENTER);
        titleRow.child(Components.label(
                Component.literal("黑名单管理").withStyle(ChatFormatting.LIGHT_PURPLE)).color(Color.ofRgb(UiStyle.FLUIX))
                .horizontalSizing(Sizing.fixed(208 - 14 - 2)));
        // 纯 owo 的关闭热区（14×14 容器 + 居中红字 X），不用 vanilla Button——
        // vanilla 按钮经 wrapper 同步位置，曾出现视觉与命中区错位
        var closeArea = Containers.horizontalFlow(Sizing.fixed(14), Sizing.fixed(14));
        closeArea.horizontalAlignment(io.wispforest.owo.ui.core.HorizontalAlignment.CENTER);
        closeArea.verticalAlignment(VerticalAlignment.CENTER);
        closeArea.child(Components.label(
                Component.literal("X").withStyle(ChatFormatting.RED)).color(Color.ofRgb(0xFF6A6A)));
        closeArea.mouseDown().subscribe((mx, my, btn) -> {
            if (btn == 0) {
                this.close();
                return true;
            }
            return false;
        });
        titleRow.child(closeArea);
        content.child(titleRow);

        // 条目列表：最多 8 行可见，超出滚动（物品条目 + 机器条目分区）
        this.rows = Containers.verticalFlow(Sizing.content(), Sizing.content());
        this.rows.gap(2);
        int entries = this.screen.blacklistItems.size() + this.screen.machineBlacklistItems.size()
                + (this.screen.machineBlacklistItems.isEmpty() ? 0 : 1);
        int listH = Math.min(8, Math.max(1, entries)) * 20;
        content.child(Containers.verticalScroll(Sizing.fixed(208), Sizing.fixed(listH), this.rows));
        this.rebuildRows();

        content.child(Components.label(
                Component.literal("点击条目移除 · 点击外部关闭").withStyle(ChatFormatting.GRAY))
                .color(Color.ofRgb(UiStyle.DIM_TEXT)).margins(Insets.top(4)));

        // 全屏 overlay：遮罩 + 内容自动居中。zIndex=301 盖住物品图标（z=100/200）；
        // 弹窗内物品 tooltip 渲染在 300+400=700，仍在弹窗之上
        var overlay = Containers.overlay(content);
        overlay.surface(Surface.flat(UiStyle.OVERLAY_DIM));
        overlay.zIndex(300);
        overlay.closeOnClick(false);
        overlay.mouseDown().subscribe((mx, my, btn) -> {
            // 子组件已处理的点击（条目行、X）不会走到这里；走到这里的一律消费：
            // 内容外 → 关闭，内容内空白 → 挡住，绝不穿透到底下 UI
            if (btn == 0 && !content.isInBoundingBox(mx, my)) {
                this.close();
            }
            return true;
        });
        this.screen.uiRoot().child(overlay);
        this.overlay = overlay;
        this.open = true;
    }

    /** 关闭并卸载 overlay（同步复位 open 标记） */
    void close() {
        this.open = false;
        if (this.overlay == null) {
            return;
        }
        var root = this.screen.uiRoot();
        if (this.overlay.parent() == root) {
            root.removeChild(this.overlay);
        }
        this.overlay = null;
        this.rows = null;
    }

    /** 重建条目（打开时、服务端黑名单变化后调用） */
    void rebuildRows() {
        if (this.rows == null) {
            return;
        }
        this.rows.clearChildren();
        if (this.screen.blacklistItems.isEmpty() && this.screen.machineBlacklistItems.isEmpty()) {
            this.rows.child(Components.label(
                    Component.literal("（黑名单为空）").withStyle(ChatFormatting.GRAY)).color(Color.ofRgb(UiStyle.DIM_TEXT)));
            return;
        }
        for (String itemId : this.screen.blacklistItems) {
            ItemStack stack = ItemStack.EMPTY;
            String name = itemId;
            try {
                stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(itemId)));
                name = stack.getHoverName().getString();
            } catch (Exception ignored) {
            }
            var row = Containers.horizontalFlow(Sizing.fixed(208), Sizing.fixed(20));
            row.verticalAlignment(VerticalAlignment.CENTER);
            row.child(new ItemSlot(stack, UiStyle.RAW));
            var label = Components.label(Component.literal(name));
            label.margins(Insets.left(4));
            row.child(label);
            row.mouseDown().subscribe((mx, my, button) -> {
                if (button == 0) {
                    this.screen.markUserAction();
                    PacketDistributor.sendToServer(
                            new ToggleBlacklist(this.screen.pos, this.screen.side, itemId));
                    return true;
                }
                return false;
            });
            this.rows.child(row);
        }
        if (!this.screen.machineBlacklistItems.isEmpty()) {
            this.rows.child(Components.label(
                    Component.literal("—— 机器 ——").withStyle(ChatFormatting.DARK_GRAY)).color(Color.ofRgb(UiStyle.DIM_TEXT)));
            this.appendMachineRows();
        }
    }

    /** 机器黑名单条目（key = 配方 id 或工作台位物品 id）：物品 id 出图标+名，其余出原始键文本 */
    private void appendMachineRows() {
        for (String key : this.screen.machineBlacklistItems) {
            ItemStack stack = ItemStack.EMPTY;
            try {
                var id = ResourceLocation.tryParse(key);
                var item = id == null ? null : BuiltInRegistries.ITEM.get(id);
                if (item != null && item != net.minecraft.world.item.Items.AIR) {
                    stack = new ItemStack(item);
                }
            } catch (Exception ignored) {
            }
            var row = Containers.horizontalFlow(Sizing.fixed(208), Sizing.fixed(20));
            row.verticalAlignment(VerticalAlignment.CENTER);
            if (!stack.isEmpty()) {
                row.child(new ItemSlot(stack, UiStyle.MACHINE));
            }
            var label = Components.label(Component.literal(
                    stack.isEmpty() ? key : stack.getHoverName().getString()));
            label.margins(Insets.left(4));
            if (stack.isEmpty()) {
                label.color(Color.ofRgb(UiStyle.DIM_TEXT));
            }
            row.child(label);
            row.mouseDown().subscribe((mx, my, button) -> {
                if (button == 0) {
                    PacketDistributor.sendToServer(
                            new ToggleMachineBlacklist(this.screen.pos, this.screen.side, key));
                    return true;
                }
                return false;
            });
            this.rows.child(row);
        }
    }
}

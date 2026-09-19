package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.ui.HoloPanelDecor;
import io.github.madoka520.ae2intelligence.client.ui.GlyphSlotButton;
import io.github.madoka520.ae2intelligence.client.ui.ItemSlot;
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
    /** 搜索词（小写；空 = 不过滤）——纯客户端视图过滤，黑名单数据不受影响 */
    private String searchQuery = "";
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
        // UI.Modal 收口弹窗结构性配置（主题底/遮罩/点击外部关闭），slot 只填内容
        var overlay = io.github.madoka520.ae2intelligence.client.ui.UI.Modal(
                this::buildContent, 220, this::close);
        this.screen.uiRoot().child(overlay);
        this.overlay = overlay;
        this.open = true;
    }

    /** 弹窗内容（UI.Modal 的 slot）：标题行 + 可滚动条目列表 + 底部提示 */
    private void buildContent(io.wispforest.owo.ui.container.FlowLayout content) {

        // 标题行（全定宽）：标题定宽占满左侧余量 + X 贴右缘——与 PatternManageScreen
        // 标题行同款方案（fill 弹簧在常规面板行内实锤翻车，勿再引入）
        // 标题行只有标题——关闭走 ESC（SmartTreeScreen.keyPressed 弹窗打开时消费）。
        // 曾经的"14×14 容器 + 居中红字 X"关闭热区从未可见（容器装居中 label 的
        // 渲染偏移实锤，GlyphSlotButton 教训同源），2026-09-14 用户实锤"根本没有
        // X 按钮"后整段删除
        var titleRow = Containers.horizontalFlow(Sizing.fixed(208), Sizing.fixed(18));
        titleRow.verticalAlignment(VerticalAlignment.CENTER);
        titleRow.child(Components.label(
                Component.translatable("gui.ae2intelligence.blacklist.title").withStyle(ChatFormatting.LIGHT_PURPLE)).color(Color.ofRgb(UiStyle.FLUIX)));
        content.child(titleRow);

        // 搜索框（与树屏/管理终端同款做法）：vanilla EditBox 边框各溢出 1px，
        // 外包 18px 裁剪容器；文本变化即时重筛（纯视图层）
        var searchBox = io.wispforest.owo.ui.component.Components.textBox(
                io.wispforest.owo.ui.core.Sizing.fixed(206));
        searchBox.setHint(Component.translatable("gui.ae2intelligence.search"));
        ((io.wispforest.owo.ui.core.Component) (Object) searchBox).verticalSizing(
                io.wispforest.owo.ui.core.Sizing.fixed(16));
        searchBox.onChanged().subscribe(q -> {
            this.searchQuery = q == null ? "" : q.toLowerCase();
            this.rebuildRows();
        });
        var searchClip = Containers.horizontalFlow(Sizing.fixed(208), Sizing.fixed(18));
        searchClip.horizontalAlignment(io.wispforest.owo.ui.core.HorizontalAlignment.CENTER);
        searchClip.verticalAlignment(VerticalAlignment.CENTER);
        searchClip.child((io.wispforest.owo.ui.core.Component) (Object) searchBox);
        searchClip.margins(Insets.top(2));
        content.child(searchClip);

        // 条目列表：最多 8 行可见，超出滚动（物品条目 + 机器条目分区）
        this.rows = Containers.verticalFlow(Sizing.content(), Sizing.content());
        this.rows.gap(2);
        int entries = this.screen.blacklistItems.size() + this.screen.machineBlacklistItems.size()
                + (this.screen.machineBlacklistItems.isEmpty() ? 0 : 1);
        int listH = Math.min(8, Math.max(1, entries)) * 20;
        content.child(Containers.verticalScroll(Sizing.fixed(208), Sizing.fixed(listH), this.rows));
        this.rebuildRows();

        content.child(Components.label(
                Component.translatable("gui.ae2intelligence.blacklist.hint").withStyle(ChatFormatting.GRAY))
                .color(Color.ofRgb(UiStyle.DIM_TEXT)).margins(Insets.top(4)));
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
        this.searchQuery = "";
    }

    /** 重建条目（打开时、服务端黑名单变化后调用） */
    void rebuildRows() {
        if (this.rows == null) {
            return;
        }
        this.rows.clearChildren();
        if (this.screen.blacklistItems.isEmpty() && this.screen.machineBlacklistItems.isEmpty()) {
            this.rows.child(Components.label(
                    Component.translatable("gui.ae2intelligence.blacklist.empty").withStyle(ChatFormatting.GRAY)).color(Color.ofRgb(UiStyle.DIM_TEXT)));
            return;
        }
        int shown = 0;
        for (String itemId : this.screen.blacklistItems) {
            if (!this.matches(itemId)) {
                continue;
            }
            shown++;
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
        if (this.screen.machineBlacklistItems.stream().anyMatch(this::matches)) {
            this.rows.child(Components.label(
                    Component.translatable("gui.ae2intelligence.blacklist.machines").withStyle(ChatFormatting.DARK_GRAY)).color(Color.ofRgb(UiStyle.DIM_TEXT)));
            shown += this.appendMachineRows();
        }
        if (shown == 0 && !this.searchQuery.isEmpty()) {
            this.rows.child(Components.label(
                    Component.translatable("gui.ae2intelligence.blacklist.no_match").withStyle(ChatFormatting.GRAY)).color(Color.ofRgb(UiStyle.DIM_TEXT)));
        }
    }

    /** 条目是否命中搜索词：物品 id / 显示名（机器键可解析成物品的用显示名），小写包含 */
    private boolean matches(String itemIdOrKey) {
        if (this.searchQuery.isEmpty()) {
            return true;
        }
        if (itemIdOrKey.toLowerCase().contains(this.searchQuery)) {
            return true;
        }
        try {
            var id = ResourceLocation.tryParse(itemIdOrKey);
            var item = id == null ? null : BuiltInRegistries.ITEM.get(id);
            if (item != null && item != net.minecraft.world.item.Items.AIR) {
                return new ItemStack(item).getHoverName().getString().toLowerCase()
                        .contains(this.searchQuery);
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    /** 机器黑名单条目（key = 配方 id 或工作台位物品 id）：物品 id 出图标+名，其余出原始键文本 */
    private int appendMachineRows() {
        int shown = 0;
        for (String key : this.screen.machineBlacklistItems) {
            if (!this.matches(key)) {
                continue;
            }
            shown++;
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
        return shown;
    }
}

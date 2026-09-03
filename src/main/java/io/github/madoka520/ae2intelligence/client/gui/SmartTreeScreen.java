package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.component.ItemComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.TextBoxComponent;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.regex.Pattern;
import java.util.List;

/**
 * 智能合成树界面（阶段 B v9：owo-lib，自适应高度 + 完整物品栏格）。
 * <p>
 * 全部内容放在一个外层滚动容器中（高度随窗口 GUI 尺寸自适应，任何缩放都不会超出屏幕）：
 * 搜索框 + 网络物品网格 + 合成树 + 玩家物品栏（36 格含空格底，点击设为目标）。
 * 背包变化经渲染帧签名检测自动刷新。
 */
public class SmartTreeScreen extends BaseOwoScreen<FlowLayout> {

    private record Row(int depth, ItemStack stack, @Nullable ResourceLocation recipeId, boolean truncated,
                       boolean cycle, int bytes, String inputsSummary, boolean blacklisted) {
    }

    private static final Color FLUIX = Color.ofRgb(0xE2A3E3);
    private static final Color DIM = Color.ofRgb(0x9E9E9E);
    private static final Color SLOT_BG = Color.ofRgb(0x37373B);
    private static final int CONTENT_W = 180;

    private final BlockPos pos;
    private final Direction side;

    private final List<Row> rows = new ArrayList<>();
    private final List<ItemStack> storageItems = new ArrayList<>();
    private final List<String> bannedMods = new ArrayList<>();
    /** 已收起子树的节点（物品 id），纯客户端显示状态 */
    private final java.util.Set<String> collapsed = new java.util.HashSet<>();

    @Nullable
    private TextBoxComponent searchBox;
    @Nullable
    private FlowLayout storageFlow;
    @Nullable
    private FlowLayout treeFlow;
    @Nullable
    private FlowLayout playerInvFlow;
    @Nullable
    private ItemComponent targetItem;
    private String lastInvSignature = "";
    private io.wispforest.owo.ui.component.LabelComponent treeSummaryLabel;
    @Nullable
    private FlowLayout bannedModsRow;

    public SmartTreeScreen(SmartTreeNetwork.OpenScreen payload) {
        super(Component.translatable("gui.ae2intelligence.smart_tree"));
        this.pos = payload.pos();
        this.side = payload.side();
    }

    public static void open(SmartTreeNetwork.OpenScreen payload) {
        Minecraft.getInstance().setScreen(new SmartTreeScreen(payload));
    }

    public static void ifOpen(java.util.function.Consumer<SmartTreeScreen> action) {
        if (Minecraft.getInstance().screen instanceof SmartTreeScreen screen) {
            action.accept(screen);
        }
    }

    // ---------- 数据回调 ----------

    public void onStorageItems(SmartTreeNetwork.StorageItems payload) {
        this.storageItems.clear();
        this.storageItems.addAll(payload.stacks());
        this.rebuildGrid();
    }

    public void onTreeData(SmartTreeNetwork.TreeData payload) {
        this.rows.clear();
        for (String line : payload.data().split("\n")) {
            if (line.isBlank()) {
                continue;
            }
            String[] parts = line.split(";");
            if (parts.length < 4) {
                continue;
            }
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(parts[1]));
            ResourceLocation recipeId = parts[2].equals("-") ? null : ResourceLocation.parse(parts[2]);
            boolean cycle = parts.length >= 5 && parts[4].equals("1");
            int bytes = parts.length >= 6 ? Integer.parseInt(parts[5]) : 0;
            String inputs = parts.length >= 7 && !parts[6].equals("-") ? parts[6] : "";
            boolean blacklisted = parts.length >= 8 && parts[7].equals("1");
            this.rows.add(new Row(Integer.parseInt(parts[0]), new ItemStack(item), recipeId, parts[3].equals("1"),
                    cycle, bytes, inputs, blacklisted));
        }
        this.rebuildTree();
    }

    // ---------- owo UI ----------

    @Override
    protected OwoUIAdapter<FlowLayout> createAdapter() {
        return OwoUIAdapter.create(this, Containers::verticalFlow);
    }

    @Override
    protected void build(FlowLayout root) {
        int guiHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();

        // 整体水平居中、垂直居中；面板总高贴合屏幕（任何缩放不超屏）
        root.horizontalAlignment(io.wispforest.owo.ui.core.HorizontalAlignment.CENTER);
        root.verticalAlignment(io.wispforest.owo.ui.core.VerticalAlignment.CENTER);

        // 固定区块的高度预算（标题 12 + 搜索 20 + 三个分区标签 ~36 + 网格 54 + 物品栏 ~84 + 间距 12）
        int fixedBudget = 218;
        int treeH = Math.max(36, guiHeight - 10 - fixedBudget);

        FlowLayout panel = Containers.verticalFlow(
                Sizing.fixed(CONTENT_W + 12), Sizing.fixed(Math.max(200, guiHeight - 10)));
        panel.gap(2);
        panel.surface(Surface.DARK_PANEL);
        panel.padding(Insets.of(5));

        // ── 顶部固定：标题 + 搜索行 ──
        panel.child(Components.label(this.title.copy().withStyle(ChatFormatting.LIGHT_PURPLE)).color(FLUIX));
        var topRow = Containers.horizontalFlow(Sizing.content(), Sizing.content()).gap(6);
        this.searchBox = Components.textBox(Sizing.fixed(150));
        this.searchBox.onChanged().subscribe(this::onSearchChanged);
        topRow.child((io.wispforest.owo.ui.core.Component) (Object) this.searchBox);
        this.targetItem = slotItem(ItemStack.EMPTY, null);
        topRow.child(this.targetItem);
        panel.child(topRow);

        // ── 中部滚动区 1：网络物品网格 ──
        panel.child(sectionLabel("网络物品（点击设为目标）"));
        this.storageFlow = Containers.verticalFlow(Sizing.content(), Sizing.content());
        panel.child(Containers.verticalScroll(Sizing.fixed(CONTENT_W + 2), Sizing.fixed(54), this.storageFlow));

        // ── 中部滚动区 2：合成树（吃掉剩余高度，只有它随窗口伸缩）──
        this.treeSummaryLabel = Components.label(Component.literal("合成树（点击节点切换截断）")
                .withStyle(ChatFormatting.GRAY));
        this.treeSummaryLabel.color(DIM);
        this.treeSummaryLabel.margins(Insets.top(4));
        panel.child(this.treeSummaryLabel);
        this.treeFlow = Containers.verticalFlow(Sizing.content(), Sizing.content());
        panel.child(Containers.verticalScroll(Sizing.fixed(CONTENT_W + 2), Sizing.fixed(treeH), this.treeFlow));

        // 已屏蔽模组标签行
        this.bannedModsRow = Containers.horizontalFlow(Sizing.fixed(CONTENT_W), Sizing.content());
        panel.child(this.bannedModsRow);

        // ── 底部固定：玩家物品栏（永远可见）──
        panel.child(sectionLabel("物品栏（点击设为目标）"));
        this.playerInvFlow = Containers.verticalFlow(Sizing.fixed(CONTENT_W), Sizing.content());
        panel.child(this.playerInvFlow);

        root.child(panel);

        this.rebuildGrid();
        this.rebuildTree();
        this.rebuildPlayerInv();
        if (this.storageItems.isEmpty()) {
            PacketDistributor.sendToServer(new SmartTreeNetwork.RequestStorage(this.pos, this.side));
        }
    }

    private static io.wispforest.owo.ui.core.Component sectionLabel(String text) {
        var label = Components.label(Component.literal(text).withStyle(ChatFormatting.GRAY));
        label.color(DIM);
        label.margins(Insets.top(4));
        return label;
    }

    /** 带格子底色的物品格：空则只画底，非空可点击（点击设为目标） */
    private ItemComponent slotItem(ItemStack stack, @Nullable String itemId) {
        var comp = Components.item(stack);
        comp.sizing(Sizing.fixed(18), Sizing.fixed(18));
        comp.setTooltipFromStack(true);
        if (itemId != null) {
            comp.mouseDown().subscribe((x, y, button) -> {
                PacketDistributor.sendToServer(new SmartTreeNetwork.SetTarget(this.pos, this.side, itemId));
                return true;
            });
        }
        return comp;
    }

    private void onSearchChanged(String query) {
        this.rebuildGrid();
    }

    // ---------- 重建各区块 ----------

    private void rebuildGrid() {
        if (this.storageFlow == null) {
            return;
        }
        this.storageFlow.clearChildren();
        String filter = this.searchBox == null ? "" : this.searchBox.getValue().trim().toLowerCase();
        var row = Containers.horizontalFlow(Sizing.content(), Sizing.content());
        int col = 0;
        for (ItemStack stack : this.storageItems) {
            if (!filter.isEmpty() && !stack.getHoverName().getString().toLowerCase().contains(filter)) {
                continue;
            }
            if (col == 9) {
                this.storageFlow.child(row);
                row = Containers.horizontalFlow(Sizing.content(), Sizing.content());
                col = 0;
            }
            row.child(slotItem(stack, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()));
            col++;
        }
        this.storageFlow.child(row);
    }

    private void rebuildTree() {
        if (this.treeFlow == null) {
            return;
        }
        this.treeFlow.clearChildren();
        if (!this.rows.isEmpty() && this.targetItem != null) {
            this.targetItem.stack(this.rows.get(0).stack);
        }
        if (this.rows.isEmpty()) {
            this.treeFlow.child(Components.label(
                    Component.literal("（空）点击上方物品设为目标").withStyle(ChatFormatting.GRAY)));
            return;
        }
        int suppressDepth = -1;
        for (Row row : this.rows) {
            if (suppressDepth >= 0) {
                if (row.depth > suppressDepth) {
                    continue; // 收起节点的子孙，跳过
                }
                suppressDepth = -1;
            }
            var line = Containers.horizontalFlow(Sizing.content(), Sizing.content()).gap(4);
            line.margins(Insets.left(Math.min(row.depth, 6) * 10));
            line.child(slotItem(row.stack, null));
            var name = row.stack.getHoverName().copy();
            String rowItemId = BuiltInRegistries.ITEM.getKey(row.stack.getItem()).toString();
            boolean hasChildren = false;
            for (int i2 = this.rows.indexOf(row) + 1; i2 < this.rows.size() && this.rows.get(i2).depth > row.depth; i2++) {
                hasChildren = true;
                break;
            }
            if (hasChildren && this.collapsed.contains(rowItemId)) {
                name.append(Component.literal(" [+]").withStyle(ChatFormatting.YELLOW));
                suppressDepth = row.depth;
            } else if (row.blacklisted) {
                name.append(Component.literal(" [黑名单]").withStyle(ChatFormatting.DARK_RED));
            } else if (row.truncated) {
                name.append(Component.literal(" [截断]").withStyle(ChatFormatting.GOLD));
            } else if (row.cycle) {
                name.append(Component.literal(" [环]").withStyle(ChatFormatting.RED));
            } else if (row.recipeId == null) {
                name.append(Component.literal(" (原料)").withStyle(ChatFormatting.GRAY));
            }
            // 材料数量（绿色，仿样板供应器样式）与占用字节（暗色）
            var summary = new StringBuilder();
            for (String pair : row.inputsSummary.split(",")) {
                if (pair.isBlank()) {
                    continue;
                }
                String[] kv = pair.split(Pattern.quote("*"));
                if (kv.length < 2) {
                    continue;
                }
                try {
                    var inItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse(kv[0]));
                    String prefix = kv.length >= 3 && kv[2].equals("1") ? "任意" : "";
                    summary.append(prefix).append(new ItemStack(inItem).getHoverName().getString())
                            .append('×').append(kv[1]).append(' ');
                } catch (Exception ignored) {
                }
            }
            // 材料数量（绿色）+ 字节（暗色），拼接后按剩余宽度截断防止溢出
            String suffix = "";
            if (!summary.isEmpty()) {
                suffix = summary.toString().trim();
            }
            if (row.bytes > 0) {
                suffix = suffix.isEmpty() ? row.bytes + "B" : suffix + "  ·" + row.bytes + "B";
            }
            if (!suffix.isEmpty()) {
                int nameW = this.font.width(name);
                int indent = Math.min(row.depth, 6) * 10;
                int left = CONTENT_W - indent - 18 - 4 - nameW - 10;
                if (left > 12) {
                    String trimmed = this.font.plainSubstrByWidth(suffix, left);
                    name.append(Component.literal("  " + trimmed).withStyle(ChatFormatting.GREEN));
                }
            }
            LabelComponent label = Components.label(name);
            label.color(row.depth == 0 ? FLUIX : Color.ofRgb(0xFFFFFF));
            line.child(label);
            String itemId = BuiltInRegistries.ITEM.getKey(row.stack.getItem()).toString();
            line.mouseDown().subscribe((x, y, button) -> {
                String namespace = BuiltInRegistries.ITEM.getKey(row.stack.getItem()).getNamespace();
                boolean shift = net.minecraft.client.gui.screens.Screen.hasShiftDown();
                if (button == 1 && shift) {
                    // Shift+右键：屏蔽/解除整个模组（写入配置文件）
                    PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleModBan(this.pos, this.side, namespace));
                } else if (button == 1) {
                    // 右键：切换截断
                    PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleTruncation(this.pos, this.side, itemId));
                } else if (shift) {
                    // Shift+左键：加入/移出物品黑名单
                    PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleBlacklist(this.pos, this.side, itemId));
                } else {
                    // 左键：收起/展开子树
                    if (this.collapsed.contains(rowItemId)) {
                        this.collapsed.remove(rowItemId);
                    } else {
                        this.collapsed.add(rowItemId);
                    }
                    this.rebuildTree();
                }
                return true;
            });
            this.treeFlow.child(line);
        }
        if (this.treeSummaryLabel != null) {
            int patterns = 0;
            long totalBytes = 0;
            for (Row row : this.rows) {
                if (row.recipeId != null && !row.truncated) {
                    patterns++;
                    totalBytes += row.bytes;
                }
            }
            this.treeSummaryLabel.text(Component.literal(
                    "合成树 · " + patterns + " 个配方 · 约 " + totalBytes + " 字节（点击节点切换截断）")
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    private void rebuildPlayerInv() {
        var player = Minecraft.getInstance().player;
        if (player == null || this.playerInvFlow == null) {
            return;
        }
        this.playerInvFlow.clearChildren();
        var inv = player.getInventory();
        var row = Containers.horizontalFlow(Sizing.content(), Sizing.content());
        int col = 0;
        for (int i = 0; i < 36; i++) {
            if (col == 9) {
                this.playerInvFlow.child(row);
                row = Containers.horizontalFlow(Sizing.content(), Sizing.content());
                col = 0;
            }
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) {
                // 空格：只画格子底
                var box = Components.box(Sizing.fixed(18), Sizing.fixed(18));
                box.color(SLOT_BG);
                row.child(box);
            } else {
                row.child(slotItem(stack, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()));
            }
            col++;
        }
        this.playerInvFlow.child(row);
    }

    // ---------- 渲染帧背包变化检测 ----------

    @Override
    public void render(net.minecraft.client.gui.GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        var inv = player.getInventory();
        StringBuilder signature = new StringBuilder(36 * 8);
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            signature.append(stack.isEmpty() ? '-' : BuiltInRegistries.ITEM.getKey(stack.getItem())).append(',');
        }
        String value = signature.toString();
        if (!value.equals(this.lastInvSignature)) {
            this.lastInvSignature = value;
            this.rebuildPlayerInv();
        }
    }

    // ---------- 按键 ----------

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // E 键关闭（输入框聚焦时除外）
        if (keyCode == 69 && !(this.getFocused() instanceof EditBox)) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}

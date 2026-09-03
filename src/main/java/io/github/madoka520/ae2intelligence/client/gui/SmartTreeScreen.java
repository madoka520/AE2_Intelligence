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
import java.util.List;

/**
 * 智能合成树界面（阶段 B v9：owo-lib，自适应高度 + 完整物品栏格）。
 * <p>
 * 全部内容放在一个外层滚动容器中（高度随窗口 GUI 尺寸自适应，任何缩放都不会超出屏幕）：
 * 搜索框 + 网络物品网格 + 合成树 + 玩家物品栏（36 格含空格底，点击设为目标）。
 * 背包变化经渲染帧签名检测自动刷新。
 */
public class SmartTreeScreen extends BaseOwoScreen<FlowLayout> {

    private record Row(int depth, ItemStack stack, @Nullable ResourceLocation recipeId, boolean truncated) {
    }

    private static final Color FLUIX = Color.ofRgb(0xE2A3E3);
    private static final Color DIM = Color.ofRgb(0x9E9E9E);
    private static final Color SLOT_BG = Color.ofRgb(0x37373B);
    private static final int CONTENT_W = 180;

    private final BlockPos pos;
    private final Direction side;

    private final List<Row> rows = new ArrayList<>();
    private final List<ItemStack> storageItems = new ArrayList<>();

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
            this.rows.add(new Row(Integer.parseInt(parts[0]), new ItemStack(item), recipeId, parts[3].equals("1")));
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
        // 外层滚动：高度贴合窗口，任何 GUI 缩放都不超屏
        int guiHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        var content = Containers.verticalFlow(Sizing.fixed(CONTENT_W), Sizing.content())
                .gap(2);

        // 标题
        content.child(Components.label(this.title.copy().withStyle(ChatFormatting.LIGHT_PURPLE))
                .color(FLUIX));

        // 搜索 + 当前目标
        var topRow = Containers.horizontalFlow(Sizing.content(), Sizing.content()).gap(6);
        this.searchBox = Components.textBox(Sizing.fixed(150));
        this.searchBox.onChanged().subscribe(this::onSearchChanged);
        topRow.child((io.wispforest.owo.ui.core.Component) (Object) this.searchBox);
        this.targetItem = slotItem(ItemStack.EMPTY, null);
        topRow.child(this.targetItem);
        content.child(topRow);

        // 网络物品
        content.child(sectionLabel("网络物品（点击设为目标）"));
        this.storageFlow = Containers.verticalFlow(Sizing.fixed(CONTENT_W), Sizing.content());
        content.child(this.storageFlow);

        // 合成树
        content.child(sectionLabel("合成树（点击节点切换截断）"));
        this.treeFlow = Containers.verticalFlow(Sizing.fixed(CONTENT_W), Sizing.content());
        content.child(this.treeFlow);

        // 玩家物品栏
        content.child(sectionLabel("物品栏（点击设为目标）"));
        this.playerInvFlow = Containers.verticalFlow(Sizing.fixed(CONTENT_W), Sizing.content());
        content.child(this.playerInvFlow);

        root.surface(Surface.DARK_PANEL)
                .padding(Insets.of(5))
                .child(Containers.verticalScroll(
                        Sizing.fixed(CONTENT_W + 12), Sizing.fixed(Math.max(80, guiHeight - 12)), content));

        this.rebuildGrid();
        this.rebuildTree();
        this.rebuildPlayerInv();
        if (this.storageItems.isEmpty()) {
            PacketDistributor.sendToServer(new SmartTreeNetwork.RequestStorage(this.pos, this.side));
        }
    }

    private static LabelComponent sectionLabel(String text) {
        return Components.label(Component.literal(text).withStyle(ChatFormatting.GRAY))
                .color(DIM)
                .margins(Insets.top(4));
    }

    /** 带格子底色的物品格：空则只画底，非空可点击（点击设为目标） */
    private ItemComponent slotItem(ItemStack stack, @Nullable String itemId) {
        var comp = Components.item(stack);
        comp.sizing(Sizing.fixed(18), Sizing.fixed(18));
        comp.padding(Insets.of(1));
        comp.surface(Surface.flat(SLOT_BG));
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
        for (Row row : this.rows) {
            var line = Containers.horizontalFlow(Sizing.content(), Sizing.content()).gap(4);
            line.margins(Insets.left(Math.min(row.depth, 6) * 10));
            line.child(slotItem(row.stack, null));
            var name = row.stack.getHoverName().copy();
            if (row.truncated) {
                name.append(Component.literal(" [截断]").withStyle(ChatFormatting.GOLD));
            } else if (row.recipeId == null) {
                name.append(Component.literal(" (原料)").withStyle(ChatFormatting.GRAY));
            }
            LabelComponent label = Components.label(name);
            label.color(row.depth == 0 ? FLUIX : Color.ofRgb(0xFFFFFF));
            line.child(label);
            String itemId = BuiltInRegistries.ITEM.getKey(row.stack.getItem()).toString();
            line.mouseDown().subscribe((x, y, button) -> {
                PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleTruncation(this.pos, this.side, itemId));
                return true;
            });
            this.treeFlow.child(line);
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

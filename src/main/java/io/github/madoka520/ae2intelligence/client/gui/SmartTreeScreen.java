package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.component.ItemComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.TextBoxComponent;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.ScrollContainer;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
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
 * 智能合成树界面（阶段 B v8：owo-lib 声明式 UI，纯客户端屏幕）。
 * <p>
 * 顶部搜索框直接检索 ME 网络物品（结果展示为候选格子，点击设为目标），
 * 下方滚动树列表点击节点切换截断。所有数据经网络载荷与服务端部件同步，
 * 无容器菜单、无槽位定位、无样式系统。
 */
public class SmartTreeScreen extends BaseOwoScreen<FlowLayout> {

    private record Row(int depth, ItemStack stack, @Nullable ResourceLocation recipeId, boolean truncated) {
    }

    private static final Color FLUIX = Color.ofRgb(0xE2A3E3);
    private static final Color TEXT = Color.ofRgb(0xFFFFFF);
    private static final Color DIM = Color.ofRgb(0x9E9E9E);

    private final BlockPos pos;
    private final Direction side;

    private final List<Row> rows = new ArrayList<>();
    private final List<ItemStack> storageItems = new ArrayList<>();

    @Nullable
    private TextBoxComponent searchBox;
    @Nullable
    private FlowLayout candidatesFlow;
    @Nullable
    private FlowLayout treeFlow;
    @Nullable
    private FlowLayout playerInvFlow;
    private String lastInvSignature = "";
    @Nullable
    private ItemComponent targetItem;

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

    // ---------- 数据回调（网络线程已切主线程） ----------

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
        root.surface(Surface.DARK_PANEL)
                .padding(Insets.of(8))
                .verticalAlignment(io.wispforest.owo.ui.core.VerticalAlignment.CENTER)
                .horizontalAlignment(io.wispforest.owo.ui.core.HorizontalAlignment.CENTER);

        // 标题
        root.child(Components.label(this.title.copy().withStyle(ChatFormatting.LIGHT_PURPLE))
                .margins(Insets.bottom(6)));

        // 目标行：搜索框 + 当前目标
        var topRow = Containers.horizontalFlow(Sizing.content(), Sizing.content())
                .gap(6);
        this.searchBox = Components.textBox(Sizing.fixed(160));
        TextBoxComponent search = this.searchBox;
        search.onChanged().subscribe(this::onSearchChanged);
        // EditBox 经 owo 的 mixin 在运行时实现 Component 接口（见 EditBoxWidgetMixin），
        // 编译期不可见，故经 Object 强转桥接
        topRow.child((io.wispforest.owo.ui.core.Component) (Object) search);
        this.targetItem = Components.item(ItemStack.EMPTY);
        this.targetItem.setTooltipFromStack(true);
        topRow.child(this.targetItem);
        root.child(topRow);

        // 网络物品网格（浏览/过滤/点击设为目标）
        root.child(Components.label(Component.literal("网络物品（点击设为目标）").copy().withStyle(ChatFormatting.GRAY))
                .color(DIM).margins(Insets.of(2, 0, 2, 0)));
        var gridInner = Containers.verticalFlow(Sizing.content(), Sizing.content());
        this.candidatesFlow = gridInner;
        root.child(Containers.verticalScroll(Sizing.fixed(180), Sizing.fixed(64), gridInner)
                .margins(Insets.bottom(2)));

        // 树标题 + 滚动树列表
        root.child(Components.label(Component.literal("合成树（点击节点切换截断）").copy().withStyle(ChatFormatting.LIGHT_PURPLE))
                .color(FLUIX).margins(Insets.top(6)));
        this.treeFlow = Containers.verticalFlow(Sizing.content(), Sizing.content());
        ScrollContainer<FlowLayout> scroll = Containers.verticalScroll(Sizing.fixed(180), Sizing.fixed(110), this.treeFlow);
        root.child(scroll);

        // 玩家物品栏（点击设为目标，内容变化自动刷新）
        root.child(Components.label(Component.literal("物品栏（点击设为目标）").copy().withStyle(ChatFormatting.GRAY))
                .color(DIM).margins(Insets.of(4, 0, 2, 0)));
        this.playerInvFlow = Containers.verticalFlow(Sizing.fixed(180), Sizing.content());
        root.child(this.playerInvFlow);

        this.rebuildGrid();
        this.rebuildTree();
        if (this.storageItems.isEmpty()) {
            PacketDistributor.sendToServer(new SmartTreeNetwork.RequestStorage(this.pos, this.side));
        }
        this.rebuildPlayerInv();
    }

    private void onSearchChanged(String query) {
        this.rebuildGrid();
    }

    private void rebuildGrid() {
        if (this.candidatesFlow == null) {
            return;
        }
        this.candidatesFlow.clearChildren();
        String filter = this.searchBox == null ? "" : this.searchBox.getValue().trim().toLowerCase();
        var row = Containers.horizontalFlow(Sizing.content(), Sizing.content());
        int col = 0;
        for (ItemStack stack : this.storageItems) {
            if (!filter.isEmpty() && !stack.getHoverName().getString().toLowerCase().contains(filter)) {
                continue;
            }
            if (col == 9) {
                this.candidatesFlow.child(row);
                row = Containers.horizontalFlow(Sizing.content(), Sizing.content());
                col = 0;
            }
            var comp = Components.item(stack);
            comp.setTooltipFromStack(true);
            String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            comp.mouseDown().subscribe((x, y, button) -> {
                PacketDistributor.sendToServer(new SmartTreeNetwork.SetTarget(this.pos, this.side, itemId));
                return true;
            });
            row.child(comp);
            col++;
        }
        this.candidatesFlow.child(row);
    }

    private void rebuildTree() {
        if (this.treeFlow == null) {
            return;
        }
        this.treeFlow.clearChildren();
        if (!this.rows.isEmpty()) {
            var first = this.rows.get(0);
            if (this.targetItem != null) {
                this.targetItem.stack(first.stack);
            }
        }
        if (this.rows.isEmpty()) {
            this.treeFlow.child(Components.label(
                    Component.literal("（空）点击上方网络物品设为目标").copy().withStyle(ChatFormatting.GRAY)));
            return;
        }
        for (Row row : this.rows) {
            var line = Containers.horizontalFlow(Sizing.content(), Sizing.content())
                    .gap(4);
            line.margins(Insets.left(Math.min(row.depth, 6) * 10));

            var item = Components.item(row.stack);
            item.setTooltipFromStack(true);
            line.child(item);

            var name = row.stack.getHoverName().copy();
            if (row.truncated) {
                name.append(Component.literal(" [截断]").withStyle(ChatFormatting.GOLD));
            } else if (row.recipeId == null) {
                name.append(Component.literal(" (原料)").withStyle(ChatFormatting.GRAY));
            }
            LabelComponent label = Components.label(name);
            label.color(row.depth == 0 ? FLUIX : TEXT);
            line.child(label);

            String itemId = BuiltInRegistries.ITEM.getKey(row.stack.getItem()).toString();
            line.mouseDown().subscribe((x, y, button) -> {
                PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleTruncation(this.pos, this.side, itemId));
                return true;
            });

            this.treeFlow.child(line);
        }
    }

    // ---------- 玩家物品栏 ----------

    @Override
    public void tick() {
        super.tick();
        var player = Minecraft.getInstance().player;
        if (player == null || this.playerInvFlow == null) {
            return;
        }
        StringBuilder signature = new StringBuilder();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            signature.append(stack.isEmpty() ? '-' : BuiltInRegistries.ITEM.getKey(stack.getItem())).append(',');
        }
        String value = signature.toString();
        if (!value.equals(this.lastInvSignature)) {
            this.lastInvSignature = value;
            this.rebuildPlayerInv();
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
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (col == 9) {
                this.playerInvFlow.child(row);
                row = Containers.horizontalFlow(Sizing.content(), Sizing.content());
                col = 0;
            }
            var comp = Components.item(stack);
            comp.setTooltipFromStack(true);
            String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            comp.mouseDown().subscribe((x, y, button) -> {
                PacketDistributor.sendToServer(new SmartTreeNetwork.SetTarget(this.pos, this.side, itemId));
                return true;
            });
            row.child(comp);
            col++;
        }
        this.playerInvFlow.child(row);
    }

    // ---------- 按键 ----------

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // E 键关闭（owo 输入框聚焦时不触发）
        if (keyCode == 69) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}

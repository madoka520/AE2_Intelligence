package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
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
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 智能合成树界面。
 * <p>
 * 树形：多配方物品的每条配方是一条分支，全部同时展开。
 * 树区交互（滚轮缩放、拖拽平移、右键截断、Shift+左键拉黑）由本屏幕
 * 以全屏坐标直接路由到 TreeGraphComponent，不依赖 UI 框架的事件派发。
 */
public class SmartTreeScreen extends BaseOwoScreen<FlowLayout> {

    private record Row(int depth, ItemStack stack, @Nullable ResourceLocation branchRecipe,
                      @Nullable ResourceLocation recipeId, boolean truncated, boolean cycle,
                      int bytes, String inputsSummary, boolean blacklisted, int amount) {
    }

    private static final Color FLUIX = Color.ofRgb(0xE2A3E3);
    private static final Color DIM = Color.ofRgb(0x9E9E9E);
    private static final Color SLOT_BG = Color.ofRgb(0x37373B);
    private static final int GRID_W = 162; // 9 列格子的宽度
    /** 面板内容宽（屏幕宽的 70%，下限 260），build 时计算 */
    private int contentW = 280;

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
    private SlotComponent targetItem;
    /** 空白样板格（阶段 C 批量编码的样板来源，不限数量） */
    private SlotComponent blankPatternSlot;
    private String lastInvSignature = "";
    private int treeViewportH = 100;
    private LabelComponent planSummaryLabel;
    private boolean blacklistVisible = false;
    private final List<String> blacklistItems = new ArrayList<>();
    @Nullable
    private TreeGraphComponent graph;
    private boolean dragging = false;
    /** 树区拖拽平移进行中（区分 JEI 拖拽和树平移，控制 SlotComponent 是否隐藏物品） */
    public static boolean treePanning = false;
    private double lastDragX, lastDragY;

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
        this.updateBlankPatternSlot();
    }

    /** 空白样板格：从 ME 网络查 ae2:blank_pattern 的存量并显示 */
    private void updateBlankPatternSlot() {
        if (this.blankPatternSlot == null) {
            return;
        }
        var pattern = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:blank_pattern")));
        int available = 0;
        for (ItemStack stack : this.storageItems) {
            if (stack.is(pattern.getItem())) {
                available = stack.getCount();
                break;
            }
        }
        if (available > 0) {
            var display = pattern.copy();
            display.setCount(available);
            this.blankPatternSlot.stack(display);
        } else {
            this.blankPatternSlot.stack(pattern); // 显示样板图标但数量为 1（不显示数字）
        }
    }

    public void onTreeData(SmartTreeNetwork.TreeData payload) {
        this.rows.clear();
        this.blacklistItems.clear();
        for (String line : payload.data().split("\n")) {
            if (line.startsWith("#bl;")) {
                this.blacklistItems.add(line.substring(4));
                continue;
            }
            if (line.isBlank()) {
                continue;
            }
            try {
                String[] parts = line.split(";");
                if (parts.length < 9) {
                    continue;
                }
                var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(parts[1]));
                ResourceLocation branch = parts[2].equals("-") ? null : ResourceLocation.parse(parts[2]);
                ResourceLocation own = parts[3].equals("-") ? null : ResourceLocation.parse(parts[3]);
                int bytes = Integer.parseInt(parts[6]);
                String inputs = parts[7].equals("-") ? "" : parts[7];
                int amount = parts.length >= 10 ? Integer.parseInt(parts[9]) : 1;
                this.rows.add(new Row(Integer.parseInt(parts[0]), new ItemStack(item), branch, own,
                        parts[4].equals("1"), parts[5].equals("1"), bytes, inputs, parts[8].equals("1"), amount));
            } catch (Exception e) {
                AE2Intelligence.LOGGER.warn("树数据行解析失败: {}", line, e);
            }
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
        int guiWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        this.contentW = Math.max(240, (int) (guiWidth * 0.55));

        root.horizontalAlignment(io.wispforest.owo.ui.core.HorizontalAlignment.CENTER);
        root.verticalAlignment(io.wispforest.owo.ui.core.VerticalAlignment.CENTER);

        int fixedBudget = 200;
        int treeH = Math.max(36, guiHeight - 4 - fixedBudget);
        this.treeViewportH = treeH;

        FlowLayout panel = Containers.verticalFlow(
                Sizing.fixed(this.contentW + 12), Sizing.fixed(Math.max(200, guiHeight - 4)));
        panel.gap(2);
        panel.surface(new FluxSurface(0xCC0C101A, 0xFFB48CFF, 8));
        panel.padding(Insets.of(8));

        panel.child(Components.label(this.title.copy().withStyle(ChatFormatting.LIGHT_PURPLE)).color(FLUIX));

        // 搜索行：搜索框 + 目标格 + 样板格 + 黑名单按钮（收窄搜索框给按钮腾位）
        var searchRow = Containers.horizontalFlow(Sizing.content(), Sizing.content()).gap(3);
        this.searchBox = Components.textBox(Sizing.fixed(65));
        this.searchBox.onChanged().subscribe(this::onSearchChanged);
        searchRow.child((io.wispforest.owo.ui.core.Component) (Object) this.searchBox);
        this.targetItem = slotItem(ItemStack.EMPTY, null);
        searchRow.child(this.targetItem);
        this.blankPatternSlot = slotItem(ItemStack.EMPTY, null);
        this.blankPatternSlot.frameColor(0xFFE2A3E3);
        searchRow.child(this.blankPatternSlot);
        var blButton = Components.button(
                Component.literal("⛔").withStyle(ChatFormatting.RED),
                btn -> {
                    this.blacklistVisible = !this.blacklistVisible;
                });
        searchRow.child((io.wispforest.owo.ui.core.Component) (Object) blButton);
        var searchCenter = Containers.verticalFlow(Sizing.fixed(GRID_W), Sizing.content());
        searchCenter.horizontalAlignment(io.wispforest.owo.ui.core.HorizontalAlignment.CENTER);
        searchCenter.child(searchRow);
        searchCenter.margins(Insets.bottom(6));

        // 网络物品网格
        var storageSection = Containers.verticalFlow(Sizing.fixed(GRID_W), Sizing.content());
        storageSection.child(searchCenter);
        this.storageFlow = Containers.verticalFlow(Sizing.content(), Sizing.content());
        storageSection.child(Containers.verticalScroll(Sizing.fixed(GRID_W + 2), Sizing.fixed(54), this.storageFlow));
        panel.child(centered(storageSection));

        this.treeFlow = Containers.verticalFlow(Sizing.fixed(this.contentW + 2), Sizing.fixed(treeH));
        panel.child(this.treeFlow);

        // 合成计划摘要（字节 + 材料需求，AE2 下单确认风格）
        this.planSummaryLabel = Components.label(Component.empty());
        this.planSummaryLabel.margins(Insets.top(4));
        panel.child(this.planSummaryLabel);

        var invSection = Containers.verticalFlow(Sizing.fixed(GRID_W), Sizing.content());
        this.playerInvFlow = Containers.verticalFlow(Sizing.content(), Sizing.content());
        invSection.child(this.playerInvFlow);
        panel.child(centered(invSection));

        root.child(panel);

        this.rebuildGrid();
        this.rebuildTree();
        this.rebuildPlayerInv();
        if (this.storageItems.isEmpty()) {
            PacketDistributor.sendToServer(new SmartTreeNetwork.RequestStorage(this.pos, this.side));
        }
    }

    /** 黑名单弹窗区域（渲染时计算） */
    private int blPopupX, blPopupY, blPopupW, blPopupH;

    /** 渲染黑名单弹窗（全屏遮罩 + 居中弹窗 + 右上角关闭） */
    private void renderBlacklistPopup(net.minecraft.client.gui.GuiGraphics g) {
        if (!this.blacklistVisible) {
            this.blPopupH = 0;
            return;
        }
        var font = Minecraft.getInstance().font;
        int rowH = 20;
        int padding = 8;
        int titleH = 16;
        this.blPopupW = Math.min(200, this.width / 2);
        this.blPopupH = Math.min(padding * 2 + titleH + this.blacklistItems.size() * rowH, this.height - 40);
        this.blPopupX = (this.width - this.blPopupW) / 2;
        this.blPopupY = (this.height - this.blPopupH) / 2;

        // 全屏遮罩
        g.fill(0, 0, this.width, this.height, 0x90000000);

        // 弹窗（MUI 圆角，紫色描边与主面板一致）
        var exGr = new icyllis.modernui.mc.ExtendedGuiGraphics(g);
        exGr.setColor(0xF00C0E14);
        exGr.fillRoundRect(this.blPopupX, this.blPopupY, this.blPopupX + this.blPopupW, this.blPopupY + this.blPopupH, 8);
        exGr.setColor(0xFFB48CFF);
        exGr.setStrokeWidth(1.5f);
        exGr.strokeRoundRect(this.blPopupX, this.blPopupY, this.blPopupX + this.blPopupW, this.blPopupY + this.blPopupH, 8);

        // 标题栏 + 右上角 ✕
        g.drawString(font, "黑名单管理", this.blPopupX + padding, this.blPopupY + padding, 0xE2A3E3, false);
        g.drawString(font, "✕", this.blPopupX + this.blPopupW - padding - font.width("✕"), this.blPopupY + padding, 0xFF5555, false);

        // 物品列表
        int listY = this.blPopupY + padding + titleH;
        int maxRows = (this.blPopupY + this.blPopupH - padding - listY) / rowH;
        for (int i = 0; i < this.blacklistItems.size() && i < maxRows; i++) {
            String itemId = this.blacklistItems.get(i);
            int y = listY + i * rowH;
            try {
                var stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(itemId)));
                g.renderItem(stack, this.blPopupX + padding, y);
                g.drawString(font, stack.getHoverName().getString(),
                        this.blPopupX + padding + 20, y + 5, 0xFFFFFF, false);
            } catch (Exception e) {
                g.drawString(font, itemId, this.blPopupX + padding + 20, y + 5, 0x888888, false);
            }
            g.drawString(font, "✕",
                    this.blPopupX + this.blPopupW - padding - font.width("✕"), y + 5, 0xFF5555, false);
        }
    }

    /** 处理黑名单弹窗点击（返回 true = 已处理） */
    private boolean handleBlacklistClick(double mouseX, double mouseY) {
        if (!this.blacklistVisible || this.blPopupH == 0) {
            return false;
        }
        // 弹窗外部 → 关闭
        if (mouseX < this.blPopupX || mouseX >= this.blPopupX + this.blPopupW
                || mouseY < this.blPopupY || mouseY >= this.blPopupY + this.blPopupH) {
            this.blacklistVisible = false;
            return true;
        }
        var font = Minecraft.getInstance().font;
        int padding = 8;
        int titleH = 16;
        int rowH = 20;
        int closeXW = font.width("✕");
        // 右上角关闭按钮
        if (mouseY >= this.blPopupY + padding - 2 && mouseY <= this.blPopupY + padding + 12
                && mouseX >= this.blPopupX + this.blPopupW - padding - closeXW - 4
                && mouseX <= this.blPopupX + this.blPopupW - padding + 4) {
            this.blacklistVisible = false;
            return true;
        }
        // 物品行：点击任意处移除
        int listY = this.blPopupY + padding + titleH;
        int relY = (int) mouseY - listY;
        if (relY >= 0) {
            int maxRows = (this.blPopupY + this.blPopupH - padding - listY) / rowH;
            int index = relY / rowH;
            if (index >= 0 && index < this.blacklistItems.size() && index < maxRows) {
                PacketDistributor.sendToServer(
                        new SmartTreeNetwork.ToggleBlacklist(this.pos, this.side, this.blacklistItems.get(index)));
                return true;
            }
        }
        return true;
    }

    /** 全宽容器内的子块整体水平居中 */
    private FlowLayout centered(io.wispforest.owo.ui.core.Component inner) {
        FlowLayout wrapper = Containers.verticalFlow(Sizing.fixed(this.contentW), Sizing.content());
        wrapper.horizontalAlignment(io.wispforest.owo.ui.core.HorizontalAlignment.CENTER);
        wrapper.child(inner);
        return wrapper;
    }

    private static LabelComponent sectionLabel(String text) {
        var label = Components.label(Component.literal(text).withStyle(ChatFormatting.GRAY));
        label.color(DIM);
        label.margins(Insets.top(4));
        return label;
    }

    private SlotComponent slotItem(ItemStack stack, @Nullable String itemId) {
        var comp = new SlotComponent(stack, 0xFF8B8B8B);
        if (itemId != null) {
            comp.onLeftClick(() ->
                    PacketDistributor.sendToServer(new SmartTreeNetwork.SetTarget(this.pos, this.side, itemId)));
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
            this.graph = null;
            return;
        }

        var entries = new ArrayList<TreeGraphComponent.Entry>();
        for (Row row : this.rows) {
            entries.add(new TreeGraphComponent.Entry(row.depth(), row.stack(), row.branchRecipe(), row.recipeId(),
                    row.truncated(), row.cycle(), row.blacklisted(), row.bytes(), row.inputsSummary(), row.amount()));
        }
        this.graph = new TreeGraphComponent(entries, this.contentW + 2, this.treeViewportH);
        this.treeFlow.child(this.graph);

        // 合成计划摘要（AE2 下单确认风格）：字节 + 材料需求
        if (this.planSummaryLabel != null) {
            long totalBytes = this.rows.isEmpty() ? 0 : this.rows.get(0).bytes();
            var materials = new java.util.LinkedHashMap<String, Integer>();
            for (Row row : this.rows) {
                if (row.recipeId() == null && !row.truncated() && !row.blacklisted() && !row.cycle
                        && row.amount() > 0) {
                    String id = BuiltInRegistries.ITEM.getKey(row.stack.getItem()).toString();
                    materials.merge(id, row.amount(), Integer::sum);
                }
            }
            var text = Component.empty();
            boolean hasContent = false;
            if (totalBytes > 0) {
                text.append("字节: ");
                text.append(Component.literal(java.text.NumberFormat.getInstance().format(totalBytes))
                        .withStyle(ChatFormatting.WHITE));
                hasContent = true;
            }
            if (!materials.isEmpty()) {
                if (hasContent) {
                    text.append("  |  ");
                }
                text.append("材料: ");
                var parts = new ArrayList<Component>();
                for (var entry : materials.entrySet()) {
                    var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(entry.getKey()));
                    parts.add(Component.literal(new ItemStack(item).getHoverName().getString()
                            + "×" + entry.getValue()).withStyle(ChatFormatting.GREEN));
                }
                for (int i = 0; i < parts.size(); i++) {
                    if (i > 0) {
                        text.append(", ");
                    }
                    text.append(parts.get(i));
                }
                hasContent = true;
            }
            if (hasContent) {
                this.planSummaryLabel.text(text);
            } else {
                this.planSummaryLabel.text(Component.empty());
            }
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
            // 统一用 SlotComponent：有物品显示数量，空格也画格子底
            row.child(slotItem(stack.isEmpty() ? ItemStack.EMPTY : stack,
                    stack.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()));
            col++;
        }
        this.playerInvFlow.child(row);
    }

    // ---------- JEI 集成辅助 ----------

    /** 界面面板的边界（JEI 用此定位物品面板） */
    public net.minecraft.client.renderer.Rect2i getGuiBounds() {
        // 用实际 panel 组件（不是 owo 全屏根容器）
        if (this.uiAdapter == null) {
            return null;
        }
        var root = this.uiAdapter.rootComponent;
        if (root == null || root.children().isEmpty()) {
            return null;
        }
        // panel 是 root 的第一个子组件（居中的面板）
        var panel = root.children().get(0);
        return new net.minecraft.client.renderer.Rect2i(
                panel.x(), panel.y(), panel.width(), panel.height());
    }

    /** 目标格的屏幕边界（JEI ghost ingredient 的投放目标） */
    public net.minecraft.client.renderer.Rect2i getTargetSlotBounds() {
        if (this.targetItem == null) {
            return null;
        }
        return new net.minecraft.client.renderer.Rect2i(
                this.targetItem.x(), this.targetItem.y(),
                this.targetItem.width(), this.targetItem.height());
    }

    /** JEI 拖拽物品设为目标 */
    public void setTargetFromJei(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        PacketDistributor.sendToServer(new SmartTreeNetwork.SetTarget(this.pos, this.side, itemId));
    }

    // ---------- 渲染帧背包变化检测 ----------

    @Override
    public void render(net.minecraft.client.gui.GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        // 世界背景压暗（仿通量网络的沉浸感）
        guiGraphics.fillGradient(0, 0, this.width, this.height, 0x900A0A14, 0xB80A0A14);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        // 黑名单弹窗（浮层，渲染在一切内容之上）
        this.renderBlacklistPopup(guiGraphics);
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

    // ---------- 输入：屏幕层直接路由到树画布 ----------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // 黑名单弹窗优先处理
        if (this.handleBlacklistClick(mouseX, mouseY)) {
            return true;
        }
        if (this.graph != null && this.graph.isInsideView(mouseX, mouseY)) {
            var hit = this.graph.hitGlobal(mouseX, mouseY);
            if (hit != null) {
                String itemId = BuiltInRegistries.ITEM.getKey(hit.stack().getItem()).toString();
                AE2Intelligence.LOGGER.info("[TREE] click: button={}, shift={}, item={}",
                        button, net.minecraft.client.gui.screens.Screen.hasShiftDown(), itemId);
                if (button == 1) {
                    // 右键：截断
                    PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleTruncation(this.pos, this.side, itemId));
                } else if (net.minecraft.client.gui.screens.Screen.hasShiftDown() || button == 2) {
                    // Shift+左键 或 中键：拉黑
                    PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleBlacklist(this.pos, this.side, itemId));
                }
                return true;
            }
            // 空白处：接管拖拽平移
            this.dragging = true;
            treePanning = true;
            this.lastDragX = mouseX;
            this.lastDragY = mouseY;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.dragging && this.graph != null) {
            this.graph.panBy(mouseX - this.lastDragX, mouseY - this.lastDragY);
            this.lastDragX = mouseX;
            this.lastDragY = mouseY;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        this.dragging = false;
        treePanning = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.graph != null && this.graph.isInsideView(mouseX, mouseY)) {
            this.graph.zoomBy(scrollY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // ---------- 按键 ----------

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 69 && !(this.getFocused() instanceof EditBox)) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}

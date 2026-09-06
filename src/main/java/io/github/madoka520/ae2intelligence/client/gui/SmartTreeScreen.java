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
import io.wispforest.owo.ui.container.OverlayContainer;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Positioning;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.VerticalAlignment;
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

    private static final Color FLUIX = Color.ofRgb(0xE2A3E3);
    private static final Color DIM = Color.ofRgb(0x9E9E9E);
    private static final Color SLOT_BG = Color.ofRgb(0x37373B);
    private static final int GRID_W = 162; // 9 列格子的宽度
    /** 面板内容宽（屏幕宽的 70%，下限 260），build 时计算 */
    private int contentW = 280;

    final BlockPos pos;
    final Direction side;

    private final List<io.github.madoka520.ae2intelligence.crafting.TreeData.Row> rows = new ArrayList<>();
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
    final List<String> blacklistItems = new ArrayList<>();
    /** 黑名单弹窗（owo 官方 OverlayContainer：全屏遮罩 + 居中内容 + 点外部/ESC 关闭） */
    /** 黑名单弹窗控制器（UI 构建/开关/条目重建，见 BlacklistPanel） */
    private final BlacklistPanel blacklistPanel = new BlacklistPanel(this);
    /** 当前生效的配方选择（服务端 #sel 行：物品 id → 配方 id），锁定节点可左键恢复全展开 */
    private final java.util.Map<String, String> recipeSelections = new java.util.LinkedHashMap<>();
    @Nullable
    private TreeGraphComponent graph;
    private boolean dragging = false;
    /** 树区拖拽平移进行中（区分 JEI 拖拽和树平移，控制 SlotComponent 是否隐藏物品） */
    public static boolean treePanning = false;
    private double lastDragX, lastDragY;
    /** 双击节点检测：上次点击的节点物品与时间戳 */
    @Nullable
    private String lastNodeClickId;
    private long lastNodeClickTime;
    /** 挂起的单击动作（延迟到双击窗口结束再执行，双击时取消） */
    @Nullable
    private Runnable pendingNodeClick;
    private long pendingNodeClickDeadline;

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

    public void onTreeData(String data) {
        this.rows.clear();
        this.blacklistItems.clear();
        this.recipeSelections.clear();
        var parsed = io.github.madoka520.ae2intelligence.crafting.TreeData.parse(data);
        this.rows.addAll(parsed.rows());
        this.blacklistItems.addAll(parsed.blacklist());
        this.recipeSelections.putAll(parsed.selections());
        this.rebuildTree();
        // 黑名单变化时同步刷新弹窗条目
        this.blacklistPanel.rebuildRows();
        // JEI 外部配方收割：树上出现"无配方/无材料"节点时，从 JEI（任意模组的机器配方）
        // 收割补充发给服务端重解析，最多 3 轮直到收敛（树展开可能暴露新的未解析物品）
        JeiRecipeHarvester.harvestAndSend(this.pos, this.side, this.rows);
    }

    /** 依次截断按钮的标签与热区（左键截断/右键展开，服务端为权威） */
    @Nullable
    private io.wispforest.owo.ui.component.LabelComponent collapseLabel;
    @Nullable
    private io.wispforest.owo.ui.core.Component collapseBtnRef;

    /** 点击是否落在"依次截断"按钮上（屏幕层树输入路由让位给 owo 按钮） */
    private boolean insideCollapseButton(double mouseX, double mouseY) {
        if (this.collapseBtnRef == null) {
            return false;
        }
        var btn = this.collapseBtnRef;
        return mouseX >= btn.x() && mouseX < btn.x() + btn.width()
                && mouseY >= btn.y() && mouseY < btn.y() + btn.height();
    }

    // ---------- owo UI ----------

    @Override
    protected OwoUIAdapter<FlowLayout> createAdapter() {
        return OwoUIAdapter.create(this, Containers::verticalFlow);
    }

    @Override
    public void resize(Minecraft minecraft, int width, int height) {
        // 窗口最大化/还原时必须整体重建：面板宽、树视口高都是 build() 时按窗口算的固定尺寸，
        // owo 的 init() 对已有适配器只 moveAndResize、不重跑 build——不置空适配器界面就停在旧尺寸（缩一小圈）。
        // 搜索文字跨重建保留；树的行数据/视口状态在字段里，build→rebuildTree 会带过去
        String search = this.searchBox != null ? this.searchBox.getValue() : "";
        this.uiAdapter = null;
        super.resize(minecraft, width, height);
        if (this.searchBox != null && !search.isEmpty()) {
            this.searchBox.text(search);
        }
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
        // vanilla EditBox 的边框向四周各溢出 1px（部件 16px → 视觉 18px），
        // 再包一个 18px 高的裁剪容器居中放置，保证视觉高度与格子严格一致
        ((io.wispforest.owo.ui.core.Component) (Object) this.searchBox).verticalSizing(Sizing.fixed(16));
        this.searchBox.onChanged().subscribe(this::onSearchChanged);
        var searchClip = Containers.horizontalFlow(Sizing.fixed(67), Sizing.fixed(18));
        searchClip.horizontalAlignment(io.wispforest.owo.ui.core.HorizontalAlignment.CENTER);
        searchClip.verticalAlignment(VerticalAlignment.CENTER);
        searchClip.child((io.wispforest.owo.ui.core.Component) (Object) this.searchBox);
        searchRow.child(searchClip);
        this.targetItem = slotItem(ItemStack.EMPTY, null);
        searchRow.child(this.targetItem);
        this.blankPatternSlot = slotItem(ItemStack.EMPTY, null);
        this.blankPatternSlot.frameColor(0xFFE2A3E3);
        searchRow.child(this.blankPatternSlot);
        // 黑名单按钮：纯 owo 热区（18×18 与格子同尺寸），不用 vanilla Button
        var blButton = Containers.horizontalFlow(Sizing.fixed(18), Sizing.fixed(18));
        blButton.horizontalAlignment(io.wispforest.owo.ui.core.HorizontalAlignment.CENTER);
        blButton.verticalAlignment(VerticalAlignment.CENTER);
        blButton.child(Components.label(Component.literal("禁")).color(Color.ofRgb(0xFFCC5555)));
        blButton.tooltip(Component.literal("黑名单管理"));
        blButton.mouseDown().subscribe((mx, my, btn) -> {
            if (btn == 0) {
                if (this.blacklistPanel.isOpen()) {
                    this.blacklistPanel.close();
                } else {
                    this.blacklistPanel.open();
                }
                return true;
            }
            return false;
        });
        searchRow.child(blButton);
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

        // 树视口 + 左上角"依次截断"按钮（带边框，绝对定位悬浮在树上，不占流式空间；
        // 屏幕层的树输入路由会对按钮区域让位，见 mouseClicked 的让位守卫）。
        // 左键 = 再截一层（金色截断），右键 = 展开一层；手动截断的物品不受展开影响
        var treeArea = Containers.verticalFlow(Sizing.fixed(this.contentW + 2), Sizing.fixed(treeH));
        this.treeFlow = Containers.verticalFlow(Sizing.fixed(this.contentW + 2), Sizing.fixed(treeH));
        treeArea.child(this.treeFlow);
        this.collapseLabel = Components.label(Component.literal("截"))
                .color(Color.ofRgb(0xFFB48CFF));
        var collapseBtn = Containers.horizontalFlow(Sizing.fixed(16), Sizing.fixed(16));
        collapseBtn.surface(io.wispforest.owo.ui.core.Surface.flat(0xCC0C101A)
                .and(io.wispforest.owo.ui.core.Surface.outline(0xFFB48CFF)));
        collapseBtn.horizontalAlignment(io.wispforest.owo.ui.core.HorizontalAlignment.CENTER);
        collapseBtn.verticalAlignment(VerticalAlignment.CENTER);
        collapseBtn.child(this.collapseLabel);
        collapseBtn.positioning(Positioning.absolute(2, 2));
        collapseBtn.tooltip(Component.literal("左键：依次截断一层 / 右键：依次展开一层（手动截断不受影响）"));
        collapseBtn.mouseDown().subscribe((mx, my, btn) -> {
            if (btn == 0 || btn == 1) {
                PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleCollapse(
                        this.pos, this.side, (byte) (btn == 0 ? -1 : 1)));
                return true;
            }
            return false;
        });
        this.collapseBtnRef = collapseBtn;
        treeArea.child(collapseBtn);
        panel.child(treeArea);

        // 常驻图例（一排小色块+说明）：只列需要解释的特殊状态——
        // 青(普通配方)/蓝灰(配方节点)一眼可辨，深红(黑名单)在树上根本不会出现，均不列
        var legendRow = Containers.horizontalFlow(Sizing.content(), Sizing.content()).gap(7);
        legendRow.verticalAlignment(VerticalAlignment.CENTER);
        this.legendPair(legendRow, 0xFFFFD75E, "多配方");
        this.legendPair(legendRow, 0xFFE5B54B, "截断");
        this.legendPair(legendRow, 0xFF3FD97F, "已有样板");
        this.legendPair(legendRow, 0xFFE2A3E3, "已锁定");
        this.legendPair(legendRow, 0xFF5555FF, "环");
        this.legendPair(legendRow, 0xFF8B8B8B, "原料");
        panel.child(centered(legendRow));

        // 合成计划摘要（字节 + 材料需求，AE2 下单确认风格）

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

    // ---------- 黑名单弹窗（owo 原生 OverlayContainer） ----------

    // ---------- 图例（常驻一排，见 build()） ----------

    /** 图例单元：6×6 色块 + 说明文字 */
    private void legendPair(FlowLayout parent, int color, String text) {
        var pair = Containers.horizontalFlow(Sizing.content(), Sizing.content()).gap(3);
        pair.verticalAlignment(VerticalAlignment.CENTER);
        var swatch = Containers.horizontalFlow(Sizing.fixed(6), Sizing.fixed(6));
        swatch.surface(io.wispforest.owo.ui.core.Surface.flat(color));
        pair.child(swatch);
        pair.child(Components.label(Component.literal(text)));
        parent.child(pair);
    }

    // }

    /** 全宽容器内的子块整体水平居中 */
    /** UI 根容器（供 BlacklistPanel 等同包协作者挂/卸 overlay） */
    FlowLayout uiRoot() {
        return this.uiAdapter.rootComponent;
    }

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
        InventorySections.rebuildStorageGrid(this.storageFlow, this.storageItems,
                this.searchBox == null ? "" : this.searchBox.getValue(), this::slotItem);
    }

    private void rebuildPlayerInv() {
        InventorySections.rebuildPlayerInventory(this.playerInvFlow, this::slotItem);
    }

    private void rebuildTree() {
        if (this.treeFlow == null) {
            return;
        }
        this.treeFlow.clearChildren();
        if (!this.rows.isEmpty() && this.targetItem != null) {
            this.targetItem.stack(this.rows.get(0).stack());
        }
        if (this.rows.isEmpty()) {
            this.treeFlow.child(Components.label(
                    Component.literal("（空）点击上方物品设为目标").withStyle(ChatFormatting.GRAY)));
            this.graph = null;
            return;
        }

        // 行 → 展示条目（JEI 机器名/图标增强 + 机器槽组装），见 TreeEntries
        var entries = TreeEntries.build(this.rows, this.recipeSelections);
        // 截断/选配方/样板展开等操作都会让服务端重发整棵树并重建组件——
        // 携带旧视口（缩放/平移），否则每次操作视口跳回居中 100%，严重影响连续操作
        TreeGraphComponent.ViewState prevView = this.graph != null ? this.graph.viewState() : null;
        this.graph = new TreeGraphComponent(entries, this.contentW + 2, this.treeViewportH);
        if (prevView != null) {
            this.graph.applyViewState(prevView);
        }
        this.treeFlow.child(this.graph);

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
        // 双击窗口结束 → 执行挂起的单击动作（双击时已被取消）
        if (this.pendingNodeClick != null && System.currentTimeMillis() >= this.pendingNodeClickDeadline) {
            var action = this.pendingNodeClick;
            this.pendingNodeClick = null;
            action.run();
        }
        // 世界背景压暗（仿通量网络的沉浸感）
        guiGraphics.fillGradient(0, 0, this.width, this.height, 0x900A0A14, 0xB80A0A14);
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

    // ---------- 输入：屏幕层直接路由到树画布 ----------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // 黑名单弹窗打开时，屏幕层不得拦截输入——弹窗盖在树区上方，
        // 这里的树区处理必须让位给 owo 的 overlay（否则弹窗内点击全被树吃掉）；
        // "收起/展开"按钮悬浮在树视口内，同样让位给 owo 按钮自身
        if (!this.blacklistPanel.isOpen() && !this.insideCollapseButton(mouseX, mouseY)
                && this.graph != null && this.graph.isInsideView(mouseX, mouseY)) {
            var hit = this.graph.hitGlobal(mouseX, mouseY);
            if (hit != null) {
                String itemId = BuiltInRegistries.ITEM.getKey(hit.stack().getItem()).toString();
                // 配方节点/水是展示层：不参与截断、拉黑、样板编辑（左键"选用配方"仍可用）
                boolean labelNode = !hit.label().isEmpty();
                // 双击检测：同一节点 400ms 内连点 → 进入处理样板编辑（取消挂起的单击）。
                // 配方已确定的非合成节点（熔炼/切石等）+ 截断节点（配方 id 未定，
                // 由服务端按产物自行查找处理配方）：合成样板由智能树批量生成，不手工编辑
                long now = System.currentTimeMillis();
                boolean editorCapable = !labelNode
                        && ((hit.recipeId() != null && hit.processingRecipe()) || hit.truncated());
                if (editorCapable && itemId.equals(this.lastNodeClickId)
                        && now - this.lastNodeClickTime < 400) {
                    this.pendingNodeClick = null;
                    this.lastNodeClickId = null;
                    PacketDistributor.sendToServer(new SmartTreeNetwork.OpenPatternEditor(
                            this.pos, this.side, itemId,
                            hit.recipeId() != null ? hit.recipeId().toString() : ""));
                    return true;
                }
                this.lastNodeClickId = itemId;
                this.lastNodeClickTime = now;
                if (button == 1) {
                    // 右键：绿色样板节点 = 展开/收起子树；普通节点 = 截断；配方节点/水不响应
                    if (labelNode) {
                        return true;
                    } else if (hit.patternCovered()) {
                        PacketDistributor.sendToServer(new SmartTreeNetwork.TogglePatternExpand(
                                this.pos, this.side, itemId));
                    } else {
                        PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleTruncation(
                                this.pos, this.side, itemId));
                    }
                } else if (!labelNode && (net.minecraft.client.gui.screens.Screen.hasShiftDown() || button == 2)) {
                    // Shift+左键 或 中键：拉黑
                    PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleBlacklist(this.pos, this.side, itemId));
                } else if (button == 0) {
                    // 左键：机器图标点选 / 分支选用 / 解锁。延迟到双击窗口结束再执行，避免双击时误触发
                    if (labelNode && !hit.machines().isEmpty() && hit.pickParentItemId() != null) {
                        var slot = this.graph.hitMachineSlot(mouseX, mouseY);
                        if (slot != null) {
                            String parentId = hit.pickParentItemId();
                            String machineRecipe = slot.recipeId().toString();
                            this.pendingNodeClick = () -> PacketDistributor.sendToServer(
                                    new SmartTreeNetwork.SelectRecipe(this.pos, this.side, parentId, machineRecipe));
                            this.pendingNodeClickDeadline = now + 400;
                        }
                    } else if (hit.pickParentItemId() != null && hit.branchRecipe() != null) {
                        String parentId = hit.pickParentItemId();
                        String recipeId = hit.branchRecipe().toString();
                        this.pendingNodeClick = () -> PacketDistributor.sendToServer(
                                new SmartTreeNetwork.SelectRecipe(this.pos, this.side, parentId, recipeId));
                        this.pendingNodeClickDeadline = now + 400;
                    } else if (hit.selectionLocked()) {
                        this.pendingNodeClick = () -> PacketDistributor.sendToServer(
                                new SmartTreeNetwork.SelectRecipe(this.pos, this.side, itemId, ""));
                        this.pendingNodeClickDeadline = now + 400;
                    }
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
        if (!this.blacklistPanel.isOpen() && this.graph != null && this.graph.isInsideView(mouseX, mouseY)) {
            this.graph.zoomBy(scrollY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // ---------- 按键 ----------

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // 弹窗打开时 ESC 只关弹窗（在屏幕层消费，避免 overlay 自移除导致状态失真）
        if (keyCode == 256 && this.blacklistPanel.isOpen()) {
            this.blacklistPanel.close();
            return true;
        }
        if (keyCode == 69 && !(this.getFocused() instanceof EditBox)) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}

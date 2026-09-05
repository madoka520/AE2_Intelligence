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

    private record Row(int depth, ItemStack stack, @Nullable ResourceLocation branchRecipe,
                      @Nullable ResourceLocation recipeId, boolean truncated, boolean cycle,
                      int bytes, String inputsSummary, boolean blacklisted, int amount,
                      boolean processing, boolean patternCovered, boolean patternCollapsed,
                      String label, java.util.List<String> machines) {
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
    private final List<String> blacklistItems = new ArrayList<>();
    /** 黑名单弹窗（owo 官方 OverlayContainer：全屏遮罩 + 居中内容 + 点外部/ESC 关闭） */
    @Nullable
    private OverlayContainer<FlowLayout> blacklistOverlay;
    @Nullable
    private FlowLayout blacklistRows;
    /** 弹窗开关的显式状态（不依赖 owo 内部的 parent/mount 时序，输入守卫用它判断） */
    private boolean blacklistOpen = false;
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
        for (String line : data.split("\n")) {
            if (line.startsWith("#bl;")) {
                this.blacklistItems.add(line.substring(4));
                continue;
            }
            if (line.startsWith("#sel;")) {
                String[] seg = line.substring(5).split(";");
                if (seg.length >= 2) {
                    this.recipeSelections.put(seg[0], seg[1]);
                }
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
                boolean processing = parts.length >= 11 && parts[10].equals("1");
                boolean patternCovered = parts.length >= 12 && parts[11].equals("1");
                boolean patternCollapsed = parts.length >= 13 && parts[12].equals("1");
                // 第 14 列：配方/方式节点（「工作台」…）或伪材料（「水」）的文字标签
                String label = parts.length >= 14 && !parts[13].equals("-") ? parts[13] : "";
                // 第 15 列：此材料组合的全部可用机器（"配方id@类型uid" 引用，逗号分隔）
                var machines = new ArrayList<String>();
                if (parts.length >= 15 && !parts[14].equals("-")) {
                    for (String ref : parts[14].split(",")) {
                        if (!ref.isBlank()) {
                            machines.add(ref.trim());
                        }
                    }
                }
                this.rows.add(new Row(Integer.parseInt(parts[0]), new ItemStack(item), branch, own,
                        parts[4].equals("1"), parts[5].equals("1"), bytes, inputs, parts[8].equals("1"), amount,
                        processing, patternCovered, patternCollapsed, label, machines));
            } catch (Exception e) {
                AE2Intelligence.LOGGER.warn("树数据行解析失败: {}", line, e);
            }
        }
        this.rebuildTree();
        // 黑名单变化时同步刷新弹窗条目
        this.rebuildBlacklistPopupRows();
        // JEI 外部配方收割：树上出现"无配方/无材料"节点时，从 JEI（任意模组的机器配方）
        // 收割补充发给服务端重解析，最多 3 轮直到收敛（树展开可能暴露新的未解析物品）
        this.harvestExternalRecipes();
    }

    /** JEI 收割轮数（防未收敛循环） */
    private int harvestRounds = 0;
    @Nullable
    private String lastHarvestRoot;

    /** 依次截断按钮的标签与热区（左键截断/右键展开，服务端为权威） */
    @Nullable
    private io.wispforest.owo.ui.component.LabelComponent collapseLabel;
    @Nullable
    private io.wispforest.owo.ui.core.Component collapseBtnRef;

    /** 旧版客户端收起态（已由服务端"依次截断"取代，保留字段防回退参考） */
    @SuppressWarnings("unused")
    private boolean treeCollapsed = false;

    /** 点击是否落在"依次截断"按钮上（屏幕层树输入路由让位给 owo 按钮） */
    private boolean insideCollapseButton(double mouseX, double mouseY) {
        if (this.collapseBtnRef == null) {
            return false;
        }
        var btn = this.collapseBtnRef;
        return mouseX >= btn.x() && mouseX < btn.x() + btn.width()
                && mouseY >= btn.y() && mouseY < btn.y() + btn.height();
    }

    private void harvestExternalRecipes() {
        // 目标变化时重置收割轮数
        String rootId = this.rows.isEmpty() ? ""
                : BuiltInRegistries.ITEM.getKey(this.rows.get(0).stack.getItem()).toString();
        if (!rootId.equals(this.lastHarvestRoot)) {
            this.lastHarvestRoot = rootId;
            this.harvestRounds = 0;
        }
        if (this.harvestRounds >= 3) {
            return;
        }
        // JEI 已是前置模组：只挡 runtime 未就绪（加载极早期）
        if (!JeiRecipeHarvester.available()) {
            return;
        }
        // 收集未解析物品：无配方原料 + 有配方但提不出材料的节点
        var unresolved = new java.util.LinkedHashSet<net.minecraft.world.item.Item>();
        for (Row row : this.rows) {
            if (!row.label().isEmpty()) {
                continue;   // 配方节点/「水」是展示层，不参与 JEI 收割
            }
            boolean noRecipe = row.recipeId() == null && !row.truncated() && !row.cycle() && !row.blacklisted();
            boolean noInputs = row.recipeId() != null && (row.inputsSummary().isEmpty() || row.inputsSummary().equals("-"));
            if (noRecipe || noInputs) {
                unresolved.add(row.stack.getItem());
            }
        }
        if (unresolved.isEmpty()) {
            return;
        }
        var defs = io.github.madoka520.ae2intelligence.client.gui.JeiRecipeHarvester.harvest(unresolved);
        if (defs.isEmpty()) {
            return;
        }
        this.harvestRounds++;
        PacketDistributor.sendToServer(new SmartTreeNetwork.ExternalRecipes(this.pos, this.side, defs));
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
                if (this.isBlacklistOpen()) {
                    this.closeBlacklistPopup();
                } else {
                    this.openBlacklistPopup();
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
        // 合成计划摘要（字节 + 材料需求）：用户要求去除该文本，字段与更新逻辑保留备查
        // this.planSummaryLabel = Components.label(Component.empty());
        // this.planSummaryLabel.margins(Insets.top(4));
        // panel.child(this.planSummaryLabel);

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

    /** 弹窗是否打开（显式标记，open/close 时维护） */
    private boolean isBlacklistOpen() {
        return this.blacklistOpen;
    }

    private void openBlacklistPopup() {
        if (this.isBlacklistOpen()) {
            return;
        }
        var content = Containers.verticalFlow(Sizing.fixed(220), Sizing.content());
        content.surface(new FluxSurface(0xF00C0E14, 0xFFB48CFF, 8));
        content.padding(Insets.of(6));
        content.gap(2);

        // 标题行：标题居左，右上角 X（绝对定位，不占流式空间）
        var titleRow = Containers.horizontalFlow(Sizing.fixed(208), Sizing.fixed(18));
        titleRow.child(Components.label(
                Component.literal("黑名单管理").withStyle(ChatFormatting.LIGHT_PURPLE)).color(FLUIX));
        // 纯 owo 的关闭热区（14×14 容器 + 居中红字 X），不用 vanilla Button——
        // vanilla 按钮经 wrapper 同步位置，曾出现视觉与命中区错位
        var closeArea = Containers.horizontalFlow(Sizing.fixed(14), Sizing.fixed(14));
        closeArea.horizontalAlignment(io.wispforest.owo.ui.core.HorizontalAlignment.CENTER);
        closeArea.verticalAlignment(VerticalAlignment.CENTER);
        closeArea.child(Components.label(
                Component.literal("X").withStyle(ChatFormatting.RED)).color(Color.ofRgb(0xFF6A6A)));
        closeArea.positioning(Positioning.absolute(208 - 14, 2));
        closeArea.mouseDown().subscribe((mx, my, btn) -> {
            if (btn == 0) {
                this.closeBlacklistPopup();
                return true;
            }
            return false;
        });
        titleRow.child(closeArea);
        content.child(titleRow);

        // 条目列表：最多 8 行可见，超出滚动
        this.blacklistRows = Containers.verticalFlow(Sizing.content(), Sizing.content());
        this.blacklistRows.gap(2);
        int listH = Math.min(8, Math.max(1, this.blacklistItems.size())) * 20;
        content.child(Containers.verticalScroll(Sizing.fixed(208), Sizing.fixed(listH), this.blacklistRows));
        this.rebuildBlacklistPopupRows();

        // 底部提示
        content.child(Components.label(
                Component.literal("点击条目移除 · 点击外部关闭").withStyle(ChatFormatting.GRAY))
                .color(DIM).margins(Insets.top(4)));

        // 全屏 overlay：遮罩 + 内容自动居中（owo 官方容器）
        var overlay = Containers.overlay(content);
        overlay.surface(Surface.flat(0x90000000));
        // z 层级：物品图标渲染在 z=100、数量角标 z=200（深度测试开启），
        // 默认 zIndex=0 的遮罩会被底下界面的物品穿透 → 抬到 301 盖住一切；
        // 弹窗内物品的 tooltip 会渲染在 300+400=700，仍在弹窗之上
        overlay.zIndex(300);
        // 关闭逻辑全部自己接管（closeOnClick=false + ESC 在屏幕层拦截），
        // 保证 blacklistOpen 标记与实际状态严格同步——输入守卫依赖它
        overlay.closeOnClick(false);
        overlay.mouseDown().subscribe((mx, my, btn) -> {
            // overlay 位于 (0,0)，相对坐标即屏幕坐标。
            // 子组件已处理的点击（条目行、X）不会走到这里（|| 短路）；
            // 走到这里的一律消费：内容外 → 关闭，内容内空白 → 挡住，绝不穿透到底下 UI
            if (btn == 0 && !content.isInBoundingBox(mx, my)) {
                this.closeBlacklistPopup();
            }
            return true;
        });
        this.uiAdapter.rootComponent.child(overlay);
        this.blacklistOverlay = overlay;
        this.blacklistOpen = true;
    }

    private void closeBlacklistPopup() {
        this.blacklistOpen = false;
        if (this.blacklistOverlay == null) {
            return;
        }
        var root = this.uiAdapter.rootComponent;
        if (this.blacklistOverlay.parent() == root) {
            root.removeChild(this.blacklistOverlay);
        }
        this.blacklistOverlay = null;
        this.blacklistRows = null;
    }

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

    // （上一版：图例做成「图」按钮 + 弹窗——用户反馈应常驻界面且精简条目，已改为 build() 里的一排色块）
    // private boolean legendOpen = false;
    // @Nullable
    // private OverlayContainer<FlowLayout> legendOverlay;
    //
    // private void legendRow(FlowLayout parent, int color, String text) {
    //     var row = Containers.horizontalFlow(Sizing.content(), Sizing.fixed(12)).gap(4);
    //     row.verticalAlignment(VerticalAlignment.CENTER);
    //     var swatch = Containers.horizontalFlow(Sizing.fixed(10), Sizing.fixed(10));
    //     swatch.surface(io.wispforest.owo.ui.core.Surface.flat(color));
    //     row.child(swatch);
    //     row.child(Components.label(Component.literal(text)).margins(Insets.right(4)));
    //     parent.child(row);
    // }
    //
    // private void openLegendPopup() {
    //     if (this.legendOpen) {
    //         return;
    //     }
    //     var content = Containers.verticalFlow(Sizing.fixed(230), Sizing.content());
    //     content.surface(new FluxSurface(0xF00C0E14, 0xFFB48CFF, 8));
    //     content.padding(Insets.of(6));
    //     content.gap(2);
    //     content.child(Components.label(
    //             Component.literal("图例：方框颜色").withStyle(ChatFormatting.LIGHT_PURPLE)).color(FLUIX));
    //     this.legendRow(content, 0xFF8B8B8B, "原料（无配方，叶子）");
    //     this.legendRow(content, 0xFF45D6E0, "配方物品（配方已确定）");
    //     this.legendRow(content, 0xFF9BB0C9, "配方节点（机器/方式，可点机器选用）");
    //     this.legendRow(content, 0xFFFFD75E, "多配方物品（材料组未定，选后收拢）");
    //     this.legendRow(content, 0xFFE5B54B, "截断（不展开、不生成样板）");
    //     this.legendRow(content, 0xFF3FD97F, "网络已有样板（右键展开/收起）");
    //     this.legendRow(content, 0xFFE2A3E3, "已锁定配方（左键恢复全展开）");
    //     this.legendRow(content, 0xFF5555FF, "环（该材料在上层已出现）");
    //     this.legendRow(content, 0xFFAA0000, "黑名单（已排除）");
    //     var overlay = Containers.overlay(content);
    //     overlay.zIndex(300);
    //     overlay.closeOnClick(false);
    //     overlay.mouseDown().subscribe((mx, my, btn) -> {
    //         if (btn == 0 && !content.isInBoundingBox(mx, my)) {
    //             this.closeLegendPopup();
    //         }
    //         return true;
    //     });
    //     this.uiAdapter.rootComponent.child(overlay);
    //     this.legendOverlay = overlay;
    //     this.legendOpen = true;
    // }
    //
    // private void closeLegendPopup() {
    //     this.legendOpen = false;
    //     if (this.legendOverlay == null) {
    //         return;
    //     }
    //     var root = this.uiAdapter.rootComponent;
    //     if (this.legendOverlay.parent() == root) {
    //         root.removeChild(this.legendOverlay);
    //     }
    //     this.legendOverlay = null;
    // }

    /** 重建弹窗条目（打开时、服务端黑名单变化后调用） */
    private void rebuildBlacklistPopupRows() {
        if (this.blacklistRows == null) {
            return;
        }
        this.blacklistRows.clearChildren();
        if (this.blacklistItems.isEmpty()) {
            this.blacklistRows.child(Components.label(
                    Component.literal("（黑名单为空）").withStyle(ChatFormatting.GRAY)).color(DIM));
            return;
        }
        for (String itemId : this.blacklistItems) {
            ItemStack stack = ItemStack.EMPTY;
            String name = itemId;
            try {
                stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(itemId)));
                name = stack.getHoverName().getString();
            } catch (Exception ignored) {
            }
            var row = Containers.horizontalFlow(Sizing.fixed(208), Sizing.fixed(20));
            row.verticalAlignment(VerticalAlignment.CENTER);
            row.child(new SlotComponent(stack, 0xFF8B8B8B));
            var label = Components.label(Component.literal(name));
            label.margins(Insets.left(4));
            row.child(label);
            row.mouseDown().subscribe((mx, my, button) -> {
                if (button == 0) {
                    PacketDistributor.sendToServer(
                            new SmartTreeNetwork.ToggleBlacklist(this.pos, this.side, itemId));
                    return true;
                }
                return false;
            });
            this.blacklistRows.child(row);
        }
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
        // GridLayout（owo 官方网格容器）：子组件按 (row, column) 严格矩形排布，
        // 取代手工 horizontalFlow 分行（旧方案网格呈阶梯状错位，见 .bak 备份）
        var slots = new ArrayList<SlotComponent>();
        for (ItemStack stack : this.storageItems) {
            if (!filter.isEmpty() && !stack.getHoverName().getString().toLowerCase().contains(filter)) {
                continue;
            }
            slots.add(slotItem(stack, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()));
        }
        int cols = 9;
        int rows = Math.max(1, (slots.size() + cols - 1) / cols);
        // 注意参数顺序：Containers.grid(…, rows, columns) —— 行在前！
        var grid = Containers.grid(Sizing.content(), Sizing.content(), rows, cols);
        // 补齐最后一行的空白格子：种类数不足 9 的倍数时也渲染成完整矩形
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int i = r * cols + c;
                grid.child(i < slots.size() ? slots.get(i) : slotItem(ItemStack.EMPTY, null), r, c);
            }
        }
        this.storageFlow.child(grid);
    }

    /** 配方节点的 JEI 显示覆盖（分类标题 + 催化剂图标） */
    private record MethodDisplay(String label, ItemStack icon) {
    }

    /** 行配方 id → JEI 分类信息；runtime 未就绪或查询失败（分类未注册/无催化剂）返回 null */
    @Nullable
    private MethodDisplay lookupMethodDisplay(ResourceLocation recipeId) {
        return this.lookupMethodDisplay(recipeId, "");
    }

    /** 同上，但优先按配方类型 uid（JEI 分类 uid）直接查询——外部收割配方也能解析机器名/图标 */
    @Nullable
    private MethodDisplay lookupMethodDisplay(ResourceLocation recipeId, String typeUid) {
        if (!JeiRecipeHarvester.available()) {
            return null;
        }
        if (typeUid != null && !typeUid.isEmpty()) {
            var uid = ResourceLocation.tryParse(typeUid);
            if (uid != null) {
                var info = JeiMethodLookup.byRecipeTypeId(uid);
                return info == null ? null : new MethodDisplay(info.title(), info.icon());
            }
        }
        var conn = Minecraft.getInstance().getConnection();
        if (conn == null) {
            return null;
        }
        var holder = conn.getRecipeManager().byKey(recipeId);
        if (holder.isEmpty()) {
            return null;
        }
        var id = BuiltInRegistries.RECIPE_TYPE.getKey(holder.get().value().getType());
        if (id == null) {
            return null;
        }
        var info = JeiMethodLookup.byRecipeTypeId(id);
        return info == null ? null : new MethodDisplay(info.title(), info.icon());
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
        // 深度栈找父行：行按 DFS 序排列，最近一条 depth-1 的行即父行
        var lastAtDepth = new ArrayList<Row>();
        for (Row row : this.rows) {
            while (lastAtDepth.size() > row.depth()) {
                lastAtDepth.remove(lastAtDepth.size() - 1);
            }
            Row parent = row.depth() > 0 && lastAtDepth.size() == row.depth()
                    ? lastAtDepth.get(row.depth() - 1) : null;
            String itemId = BuiltInRegistries.ITEM.getKey(row.stack.getItem()).toString();
            // 父为多配方 hub（recipeId 空）时，本节点就是一条可点选的配方分支；
            // 配方节点（label 非空且带机器列表）的父物品始终可点选——点机器图标为父物品选用该机器。
            // 注意「水」这类伪材料虽然 label 非空但没有机器列表，不得给点选标记
            String pickParent = null;
            if (row.branchRecipe() != null && parent != null
                    && !parent.truncated() && !parent.cycle() && !parent.blacklisted()
                    && (parent.recipeId() == null || !row.machines().isEmpty())) {
                pickParent = BuiltInRegistries.ITEM.getKey(parent.stack.getItem()).toString();
            }
            // 配方节点：优先用 JEI 分类的标题（本地化机器名）+ 催化剂图标，
            // 整合包任意模组通用；查询失败（如分类无催化剂）时沿用服务端随树带来的静态标签
            ItemStack entryStack = row.stack();
            String entryLabel = row.label();
            if (!entryLabel.isEmpty() && row.recipeId() != null) {
                MethodDisplay display = this.lookupMethodDisplay(row.recipeId());
                if (display != null) {
                    entryLabel = display.label;
                    if (display.icon != null && !display.icon.isEmpty()) {
                        entryStack = display.icon;
                    }
                }
            }
            // 机器槽：同材料组合的全部可用机器。图标/名称优先 JEI 分类（催化剂），
            // 查不到时用服务端兜底图标 + 图标物品的本地化名（AE2 无 JEI 插件全靠兜底）；
            // 选中态按配方选择记忆判断
            var machineSlots = new ArrayList<TreeGraphComponent.MachineSlot>();
            if (!row.label().isEmpty() && !row.machines().isEmpty()) {
                String selectedRecipe = pickParent != null ? this.recipeSelections.get(pickParent) : null;
                // 唯一机器 = 默认选用（树本就按它展开），不需要玩家手动选择
                boolean onlyMachine = row.machines().size() == 1;
                for (String ref : row.machines()) {
                    String[] parts3 = ref.split("@", 3);
                    var machineId = ResourceLocation.tryParse(parts3[0]);
                    if (machineId == null) {
                        continue;
                    }
                    String typeUid = parts3.length > 1 ? parts3[1] : "";
                    String iconId = parts3.length > 2 ? parts3[2] : "";
                    MethodDisplay display = this.lookupMethodDisplay(machineId, typeUid);
                    ItemStack icon = display != null && display.icon() != null && !display.icon().isEmpty()
                            ? display.icon : ItemStack.EMPTY;
                    String name = display != null ? display.label : null;
                    if (icon.isEmpty() && !iconId.isEmpty()) {
                        var iconRl = ResourceLocation.tryParse(iconId);
                        net.minecraft.world.item.Item iconItem = iconRl != null
                                ? BuiltInRegistries.ITEM.get(iconRl) : net.minecraft.world.item.Items.AIR;
                        if (iconItem != net.minecraft.world.item.Items.AIR) {
                            icon = new ItemStack(iconItem);
                            if (name == null) {
                                name = icon.getHoverName().getString();
                            }
                        }
                    }
                    if (name == null) {
                        name = machineId.getPath();
                    }
                    machineSlots.add(new TreeGraphComponent.MachineSlot(machineId, icon, name,
                            onlyMachine || machineId.toString().equals(selectedRecipe)));
                }
            }
            entries.add(new TreeGraphComponent.Entry(row.depth(), entryStack, row.branchRecipe(), row.recipeId(),
                    row.truncated(), row.cycle(), row.blacklisted(), row.bytes(), row.inputsSummary(), row.amount(),
                    pickParent, this.recipeSelections.containsKey(itemId), row.processing(),
                    row.patternCovered(), row.patternCollapsed(), entryLabel, machineSlots));
            lastAtDepth.add(row);
        }
        // 截断/选配方/样板展开等操作都会让服务端重发整棵树并重建组件——
        // 携带旧视口（缩放/平移），否则每次操作视口跳回居中 100%，严重影响连续操作
        TreeGraphComponent.ViewState prevView = this.graph != null ? this.graph.viewState() : null;
        this.graph = new TreeGraphComponent(entries, this.contentW + 2, this.treeViewportH);
        if (prevView != null) {
            this.graph.applyViewState(prevView);
        }
        this.treeFlow.child(this.graph);

        // 合成计划摘要（AE2 下单确认风格）：字节 + 材料需求。
        // 字节为 0 = 服务端检测到存在未指定配方的多分支物品，计划未定，只给提示
        if (this.planSummaryLabel != null) {
            long totalBytes = this.rows.isEmpty() ? 0 : this.rows.get(0).bytes();
            if (totalBytes == 0 && !this.rows.isEmpty()) {
                this.planSummaryLabel.text(Component.literal("存在多配方分支未指定，左键分支选用后计算字节")
                        .withStyle(ChatFormatting.YELLOW));
            } else {
                var materials = new java.util.LinkedHashMap<String, Integer>();
                for (Row row : this.rows) {
                    // 只统计真正的原料叶子；label 非空 = 展示层节点（配方节点/水标记），
                    // 之前把「水」的传输标记（水桶物品）当材料统计了
                    if (row.label().isEmpty() && row.recipeId() == null && !row.truncated()
                            && !row.blacklisted() && !row.cycle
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
                this.planSummaryLabel.text(hasContent ? text : Component.empty());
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
        // 与存储网格一致：GridLayout 9 列 × 4 行（注意 grid() 参数是 行在前、列在后）
        int cols = 9;
        var grid = Containers.grid(Sizing.content(), Sizing.content(), 4, cols);
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            grid.child(slotItem(stack, stack.isEmpty() ? null
                            : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()),
                    i / cols, i % cols);
        }
        this.playerInvFlow.child(grid);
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
        if (!this.blacklistOpen && !this.insideCollapseButton(mouseX, mouseY)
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
        if (!this.blacklistOpen && this.graph != null && this.graph.isInsideView(mouseX, mouseY)) {
            this.graph.zoomBy(scrollY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // ---------- 按键 ----------

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // 弹窗打开时 ESC 只关弹窗（在屏幕层消费，避免 overlay 自移除导致状态失真）
        if (keyCode == 256 && this.blacklistOpen) {
            this.closeBlacklistPopup();
            return true;
        }
        if (keyCode == 69 && !(this.getFocused() instanceof EditBox)) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}

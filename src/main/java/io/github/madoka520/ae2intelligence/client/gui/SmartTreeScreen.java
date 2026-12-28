package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.ui.HoloPanelDecor;
import io.github.madoka520.ae2intelligence.client.ui.ItemSlot;
import io.github.madoka520.ae2intelligence.client.ui.LoadingBar;
import io.github.madoka520.ae2intelligence.client.gui.browser.TreeHarvest;
import io.github.madoka520.ae2intelligence.client.gui.tree.NodeClicks;
import io.github.madoka520.ae2intelligence.client.gui.tree.NodeKind;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData;
import io.github.madoka520.ae2intelligence.client.gui.tree.SmartTreePresenter;
import io.github.madoka520.ae2intelligence.client.gui.tree.TreeEntries;
import io.github.madoka520.ae2intelligence.client.ui.widget.CanvasComponent;
import io.github.madoka520.ae2intelligence.client.ui.widget.TreeGraph;
import io.github.madoka520.ae2intelligence.crafting.TreeData;
import io.wispforest.owo.ui.base.BaseOwoHandledScreen;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.component.TextBoxComponent;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Positioning;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import io.github.madoka520.ae2intelligence.network.records.BatchEncodePatterns;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import io.github.madoka520.ae2intelligence.network.records.OpenScreen;
import io.github.madoka520.ae2intelligence.network.records.StorageItems;
import io.github.madoka520.ae2intelligence.network.records.RequestStorage;
import io.github.madoka520.ae2intelligence.network.records.SetTarget;
import io.github.madoka520.ae2intelligence.network.records.SwitchEncodingTerminal;
/**
 * 智能合成树界面（纯客户端视图，挂空容器菜单 {@link SmartTreeDummyMenu}——
 * EMI 在 NeoForge 上的侧边栏只认容器屏，见该类说明）。
 * <p>
 * 本类是界面的"壳"：数据回调（S2C 载荷到达）、owo 生命周期（build/resize/render）、
 * 各区块重建。具体职责已拆给同包协作类——
 * 输入语义见 {@link NodeClicks}，控件构建见 {@link ScreenWidgets}，黑名单弹窗见
 * {@link BlacklistPanel}，网格铺格见 {@link InventorySections}，树视图见
 * {@link CanvasComponent} + {@link TreeGraph}（通用组件，呈现/事件经
 * {@link SmartTreePresenter} / {@link NodeClicks} 注入；数据流：行 → TreeEntries → 布局 → 绘制）。
 */
public class SmartTreeScreen extends BaseOwoHandledScreen<FlowLayout, SmartTreeDummyMenu>
        implements UiSettingsPanel.Host {

    /** 9 列格子的宽度（18px × 9，网格与搜索行的统一宽度基准） */
    static final int GRID_W = 162;

    /** 底部作业坞并排判定（innerW 放得下两列网格 + 8px 间隙）：build 的 fixedBudget
     *  与 ScreenWidgets.bottomDock 共用——此前两处谓词重复必须人工保持一致，
     *  失谐是实锤过的回归类别（预算差导致内容溢出面板），收敛为单一权威 */
    static boolean wideBottom(int innerW) {
        return innerW >= GRID_W * 2 + 8;
    }

    /**
     * 客户端树行数保险丝：超过即拒绝重建（防布局冻结）。正常情况轮不到它——服务端按行预算
     * 截在它以下（TREE_SPEC S-57，RecipeTreeResolver.ROW_BUDGET），触发即服务端预算失效
     */
    private static final int MAX_TREE_ROWS = 10000;
    /** 通用树组件的视觉常量注入（连线/悬停/状态底/选中描边/定义框/组块框——组块框
     *  仅样板管理图使用，合成树无分组，色值仅占位），取自 UiStyle 色板。
     *  <b>是方法不是常量</b>：连线/悬停/文字色随配色主题实时求值，static final 会在
     *  类加载期把当时那一套色板焊死（每次重建树组件时现取） */
    static TreeGraph.Style treeStyle() {
        return new TreeGraph.Style(
                UiStyle.line(), UiStyle.hoverTint(), UiStyle.statusAlpha(), UiStyle.flux(), UiStyle.function(),
                UiStyle.hub(), 3, UiStyle.multiRecipeMark(), UiStyle.text());
    }
    /** 空白样板的物品 id（样板格显示网络存量） */
    private static final String BLANK_PATTERN_ID = "ae2:blank_pattern";
    /** 面板内容宽（屏幕宽的 55%，下限 240），build 时计算 */
    int contentW = 280;

    public final TerminalAnchor anchor;
    /** 本次会话经万能终端打开（WUT 切换按钮只在此时显示，2026-09-12 用户定稿） */
    public final boolean viaWut;
    /** 打开本界面的那台无线通用终端在背包里的槽位（经 WUT 打开才有；-1 = 无）——切换按钮的
     *  tooltip 与终端选择小窗都取<b>同一台</b> WUT（对齐 ae2wtlib 用菜单宿主堆；
     *  新版列出已装终端、旧版算下一/上一个终端名） */
    public final int wutSlot;

    /** 服务端推来的树行数据（onTreeData 整体替换） */
    private final List<TreeData.Row> rows = new ArrayList<>();
    /** ME 网络存储清单快照（onStorageItems 整体替换） */
    private final List<ItemStack> storageItems = new ArrayList<>();

    // owo 控件句柄（ScreenWidgets 构建时赋值，同包直写）
    @Nullable
    TextBoxComponent searchBox;
    @Nullable
    FlowLayout storageFlow;
    /** 存储网格滚动容器（偏移可在重建子件时保留，防 2s 轮询钳回顶部） */
    @Nullable
    ScreenWidgets.OffsetScrollContainer storageScroll;
    /** 存储网格滚动偏移的跨重建/跨 resize 存档（重建前捕获，重建后恢复；
     *  resize 重建 UI 时 bottomDock 用它种子新容器，防被新容器的 0 偏移覆盖） */
    double storageScrollKeep;
    @Nullable
    FlowLayout treeFlow;
    @Nullable
    FlowLayout playerInvFlow;
    /** 空白样板格（阶段 C 批量编码的样板来源，不限数量） */
    ItemSlot blankPatternSlot;

    /** 存储清单轮询间隔（空白样板格随网络实际存量刷新——屏幕开着期间的增删不再 stale） */
    private static final long STORAGE_POLL_MS = 2000;
    /** 上次存储清单轮询时间戳 */
    private long lastStoragePollMs;
    /** 系统状态行 label（图例行尾端，:: 终端风数据流——真实数据叙事内一致） */
    io.github.madoka520.ae2intelligence.client.ui.ScaledLabel statusLabel;
    /** "依次截断"悬浮按钮的热区（左键截断/右键展开，服务端为权威） */
    @Nullable
    public io.wispforest.owo.ui.core.Component collapseBtnRef;
    /** 万能终端切换悬浮按钮引用（仅 WUT 会话非空，画布左上"收"下方；输入让位守卫同"收"按钮） */
    @Nullable
    public io.wispforest.owo.ui.core.Component wutBtnRef;
    /** 检查卡（inspector hover card）引用：树视口右上角悬浮，收起 18px/悬停展开；
     *  输入让位守卫同"收"按钮（NodeClicks.insideCollapseButton） */
    /** 检查卡（inspector hover card）引用：输入让位守卫/悬停阻断/拖放投放区经它取占据区 */
    @Nullable
    public InspectorCard inspectorRef;
    /** 加载进度条：开屏挂树画布中央常驻。等服务端算树期间流光循环；数据到齐后的分帧
     *  组装期间按真实进度填充；首棵树落屏后满格淡出（显隐归组件自管） */
    @Nullable
    private LoadingBar loadingBar;
    /** 首棵树已落屏（跨 resize 重建保留——重建会 new 新进度条且默认 loading=true，
     *  不带此状态恢复的话加载条会在已渲染的树上复活，2026-09-18 用户实锤） */
    private boolean treeLoaded;

    // ---------- 首棵树的分帧组装（数据到达后不一口气处理完，进度条才有机会动） ----------

    /** 首棵树的行组装游标（非空 = 分帧进行中；期间又到的树数据直接换新游标） */
    @Nullable
    private TreeEntries.Builder firstTreeBuilder;
    /** 每帧分给行组装的时间预算（一帧 16ms 里留一小段，其余留给绘制） */
    private static final long FIRST_TREE_SLICE_NANOS = 6_000_000L;
    /** 进度条刻度：解析完成记一成，行组装占八成，其余留给布局与首帧 */
    private static final float FIRST_TREE_PARSED_FRACTION = 0.10f;
    private static final float FIRST_TREE_ASSEMBLE_FRACTION = 0.80f;
    /** 首开耗时埋点（debug 日志 [首开]）：首帧请求发出的时刻 / 行组装的起点与帧数 /
     *  下一帧是否为树的首帧（量一次绘制耗时） */
    private long firstOpenRequestedAtMs;
    private long firstTreeAssembleStartNanos;
    private int firstTreeSlices;
    private boolean firstTreeFramePending;

    // ---------- 检查卡数据（refreshInspectorData 维护，InspectorCard 读取） ----------

    /** 检查卡展示的目标物品（树根物品；空树 = EMPTY → 卡显示占位） */
    ItemStack inspectorStack = ItemStack.EMPTY;
    /** 流体/化学品顶级目标（树根为材料行时的规格；物品目标 = null——检查卡按键空间渲染） */
    @Nullable
    io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec inspectorMaterial;
    /** 目标物品在 ME 网络的存量 */
    int inspectorStored;
    /** 当前树行数（卡上"树节点"参数） */
    int inspectorRowCount;
    /** 根物品的配方是否被显式锁定（#sel 有记录） */
    boolean inspectorRecipeLocked;

    /** 服务端推来的部件黑名单（onTreeData 整体替换；BlacklistPanel 读取渲染条目） */
    final List<String> blacklistItems = new ArrayList<>();
    /** 服务端推来的机器黑名单（#mbl 头行；工作台位过滤与黑名单弹窗用，TREE_SPEC S-20） */
    public final List<String> machineBlacklistItems = new ArrayList<>();
    /** 黑名单弹窗控制器（UI 构建/开关/条目重建，见 BlacklistPanel） */
    public final BlacklistPanel blacklistPanel = new BlacklistPanel(this);
    /** 无线通用终端的终端选择小窗（切换按钮打开；屏幕层输入让位与 ESC 关闭的依据） */
    public final WutSelectPanel wutSelectPanel = new WutSelectPanel();
    /** 界面设置弹窗（标题行齿轮按钮打开；屏幕层输入让位与 ESC 关闭的依据） */
    public final UiSettingsPanel uiSettingsPanel = new UiSettingsPanel(this);
    /** 界面设置变化后的重建待办：弹窗关闭发生在 owo 事件派发里，重建推迟到下一帧 render */
    private boolean uiRebuildPending;
    /** 当前生效的配方选择（服务端 #sel 行：物品 id → 配方 id），锁定节点可左键恢复全展开 */
    final Map<String, String> recipeSelections = new LinkedHashMap<>();
    /** 当前生效的机器选择（#sel 第 4 列：物品 id → 机器键），同配方下"用哪台机器" */
    final Map<String, String> machineChoices = new LinkedHashMap<>();

    /** 机器级选择的本地覆盖（服务端已写入记忆但尚未被任何树快照确认的条目）——
     *  收割合并等在途树数据是点击<b>前</b>序列化的快照，machines 段没有刚写入记忆的
     *  机器选择，直接整表覆盖会把本地高亮抹回旧状态定格（机器级选择又不重发树）；
     *  2026-10-21 dev 日志实锤"灌注机器怎么选都没反应"的根因。树数据到达时：快照已含
     *  该键 = 服务端确认，撤销覆盖；未含 = 快照更旧，保留本地值 */
    private final Map<String, String> localMachineChoices = new LinkedHashMap<>();
    /** 树画布（行数据到达后由 rebuildTree 重建；视口状态/拖拽/缩放归它） */
    @Nullable
    public CanvasComponent canvas;
    /** 画布上的通用树组件（呈现/事件经 SmartTreePresenter/NodeClicks 注入；
     *  public：NodeClicks（gui.tree 子包）滚轮拦截等要访问） */
    @Nullable
    public TreeGraph<SmartNodeData> tree;
    /** 树视区的输入路由（点击语义/拖拽平移/双击判定） */
    private final NodeClicks nodeClicks = new NodeClicks(this);
    /** 树会话状态（跨重建存活，逐 TreeGraph 实例转交）：揭示的定义组/跳转后退栈/
     *  落地高亮/展开目标/点击锚点——曾逐字段经 Carry 搬运漏一个字段就是一次状态
     *  丢失 bug（三轮实锤），收敛后新增状态默认跟走（2026-09-19） */
    private final TreeGraph.Session treeSession = new TreeGraph.Session();
    /** S-52 分页视图态（会话级，不持久化不跨终端——显隐是瞬态）：hub 键 → 可见分支数，
     *  无条目 = 首页 5。服务端分页记忆 2026-09-19 拆除后由客户端自持（用户定稿
     *  "一般不会有太多分支，服务端分页属过度设计"），本地重建瞬时生效不发包 */
    private final java.util.Map<String, Integer> branchPages = new java.util.HashMap<>();
    private String lastInvSignature = "";
    private int treeViewportH = 100;
    /**
     * "收"按钮的显示深度上限（纯视图状态：行深 ≥ 此值的行不渲染；MAX_VALUE = 不限）。
     * 上限恒落在奇数层（机器行层）：收起 = 机器行连同其下全部材料一起收进父物品，
     * 不产生"只留机器行"的中间态
     */
    private int displayDepth = Integer.MAX_VALUE;
    /** 上一次树数据的根键（物品 id 或材料键；换目标检测：视口随目标切换重置） */
    private String lastRootId = "";
    /** 换目标（根物品变化）触发的树更新：不携带旧视口（重建走顶级节点居中，SPEC S-30） */
    boolean pendingViewportReset = false;
    /** "收"按钮触发的树更新：重建时整树纵向适配（层数变化一目了然） */
    boolean pendingViewportFit = false;
    /** 收割级联进行中（上次树更新派发了收割，服务端还会重发）：期间保持顶级节点居中（SPEC S-30） */
    private boolean harvestCascade = false;
    /** 用户动作（选配方/选机器/截断/拉黑…）触发的树更新在途：到达时不重定位视口。
     *  收割级联标记会在服务端"全部已知不重发"后滞留 true——若不区分动作来源，
     *  之后每次点选机器/切换选择都会被误判成收割重发而拉回居中（视口重置回归的根因） */
    private boolean pendingUserUpdate = false;
    /** 本次用户动作是否需要视口锚定（结构变化类才有：布局坐标漂移须补偿；机器级
     *  选择行集合不变，锚了反而把画面拽去点击位——2026-09-18 用户实锤后与
     *  pendingUserUpdate 拆开单独管理）。rebuildTree 窥读，presentTree 消费 */
    private boolean pendingUserAnchor = false;
    /** 待居中节点 id（2026-12-13 用户定稿"选中分支后视图中心=当前分支；拉黑机器致
     *  分支消失则中心锁定上级节点"——居中语义与点击锚定[拉回点击位]并存且优先）。
     *  rebuildTree 消费，presentTree 兜底清 */
    private String pendingCenterNode = null;

    /** @param payload 服务端的打开指令（携带部件位置，后续 C2S 都定位回这个部件） */
    public SmartTreeScreen(OpenScreen payload) {
        super(new SmartTreeDummyMenu(), Minecraft.getInstance().player.getInventory(),
                Component.translatable("gui.ae2intelligence.smart_tree"));
        this.anchor = payload.anchor();
        TerminalBackButtonHook.noteSelfScreen(TerminalBackButtonHook.SelfScreen.TREE);
        this.viaWut = payload.viaWut();
        this.wutSlot = payload.wutSlot();
    }

    /** S2C 打开载荷的客户端入口：切换到智能树屏幕 */
    public static void open(OpenScreen payload) {
        Minecraft.getInstance().setScreen(new SmartTreeScreen(payload));
    }

    /** 仅当智能树屏幕正处于打开状态时执行动作（S2C 数据投递的入口守卫） */
    public static void ifOpen(java.util.function.Consumer<SmartTreeScreen> action) {
        if (Minecraft.getInstance().screen instanceof SmartTreeScreen screen) {
            action.accept(screen);
        }
    }

    // ---------- 数据回调 ----------

    /** S2C 网络存储清单到达：替换本地快照，重建网格并刷新空白样板格存量 */
    public void onStorageItems(StorageItems payload) {
        this.storageItems.clear();
        this.storageItems.addAll(payload.stacks());
        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                "[存储清单] 到达 {} 条（空白样板格已创建: {}）",
                payload.stacks().size(), this.blankPatternSlot != null);
        this.rebuildGrid();
        this.updateBlankPatternSlot();
        this.refreshInspectorData();
        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug("[存储清单] 空白样板格已更新");
    }

    /** 检查卡数据刷新（目标物品/流体目标/网络存量/树行数/配方锁定态）：树数据与存储清单到达时调用 */
    private void refreshInspectorData() {
        var row0 = this.rows.isEmpty() ? null : this.rows.get(0);
        this.inspectorStack = row0 == null ? ItemStack.EMPTY : row0.stack();
        // 流体/化学品目标：树根是材料行（stack 空 + material 列非空）
        this.inspectorMaterial = row0 != null && this.inspectorStack.isEmpty() && !row0.material().isEmpty()
                ? io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.parse(row0.material())
                : null;
        this.inspectorRowCount = this.rows.size();
        this.inspectorStored = 0;
        this.inspectorRecipeLocked = false;
        if (this.inspectorMaterial != null) {
            // 材料选择的 #sel 键 = 自描述材料键（与物品选择同一张客户端映射）
            this.inspectorRecipeLocked = this.recipeSelections.containsKey(this.inspectorMaterial.truncationKey());
        } else if (!this.inspectorStack.isEmpty()) {
            for (ItemStack st : this.storageItems) {
                if (st.is(this.inspectorStack.getItem())) {
                    this.inspectorStored += st.getCount();
                }
            }
            this.inspectorRecipeLocked = this.recipeSelections.containsKey(
                    BuiltInRegistries.ITEM.getKey(this.inspectorStack.getItem()).toString());
        }
    }

    /** ME 网络里空白样板（ae2:blank_pattern）的存量：首个命中格的数量，无则 0 */
    private int blankPatternCount() {
        var pattern = BuiltInRegistries.ITEM.get(ResourceLocation.parse(BLANK_PATTERN_ID));
        for (ItemStack stack : this.storageItems) {
            if (stack.is(pattern)) {
                return stack.getCount();
            }
        }
        return 0;
    }

    /** 空白样板格：从 ME 网络查 ae2:blank_pattern 的存量并显示 */
    private void updateBlankPatternSlot() {
        if (this.blankPatternSlot == null) {
            return;
        }
        var pattern = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(BLANK_PATTERN_ID)));
        int available = this.blankPatternCount();
        if (available > 0) {
            var display = pattern.copy();
            display.setCount(available);
            this.blankPatternSlot.stack(display);
            this.blankPatternSlot.warningBadge(false);
        } else {
            this.blankPatternSlot.stack(pattern);   // 图标无数字
            this.blankPatternSlot.warningBadge(true); // + 右上角警告角标
        }
    }

    /** S2C 树数据（分块已组装成整棵）到达：解析行/黑名单/选择落入本地状态，随后重建树组件
     *  并按需触发 EMI 收割。首棵树的"行 → 展示条目"不在这里做（最重的一段，一口气做完
     *  进度条动不了）——建游标交给 render 逐帧推进，见 {@link #advanceFirstTree} */
    public void onTreeData(String data) {
        // 保险丝（先解析后动状态）：服务端预算失效时树可能爆炸（实锤 11 万行，
        // 布局/绘制直接冻结客户端）——超限拒绝重建，保住当前画面并留下日志定位
        long parseStart = System.nanoTime();
        var parsed = TreeData.parse(data);
        if (parsed.rows().size() > MAX_TREE_ROWS) {
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.error(
                    "[树] 数据 {} 行超过客户端上限 {}，拒绝重建（服务端预算疑似失效）",
                    parsed.rows().size(), MAX_TREE_ROWS);
            if (!this.treeLoaded) {
                // 首开就被拒 = 这棵树不会落屏：收掉分帧游标与进度条，树区回到"（空）"提示
                this.firstTreeBuilder = null;
                if (this.loadingBar != null) {
                    this.loadingBar.setLoading(false);
                }
                this.rebuildTree();
            }
            return;
        }
        this.applyTreeState(parsed);
        if (!this.treeLoaded) {
            // 首棵树：组装交给 render 分帧推进（游标取的选择/拉黑快照 = rebuildTree 现场
            // 组装时会用的同一批状态；首载视图折叠恒未生效，全量行即可见行）
            this.firstTreeBuilder = new TreeEntries.Builder(parsed.rows(), this.recipeSelections,
                    this.machineChoices, java.util.Set.copyOf(this.machineBlacklistItems), this.branchPages);
            this.firstTreeAssembleStartNanos = System.nanoTime();
            this.firstTreeSlices = 0;
            if (this.loadingBar != null) {
                this.loadingBar.setProgress(FIRST_TREE_PARSED_FRACTION);
            }
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[首开] 请求→到达 {}ms，解析 {}ms，{} 行",
                    System.currentTimeMillis() - this.firstOpenRequestedAtMs,
                    (System.nanoTime() - parseStart) / 1_000_000L, parsed.rows().size());
            return;
        }
        this.presentTree(null);
    }

    /** 树数据落入本地状态：行/两类黑名单/两级选择整体替换，视图折叠复位，本地机器选择覆盖合并 */
    private void applyTreeState(TreeData.Parsed parsed) {
        this.rows.clear();
        this.blacklistItems.clear();
        this.machineBlacklistItems.clear();
        this.recipeSelections.clear();
        this.machineChoices.clear();
        // 视图折叠随新树数据复位："截"只该是临时看全貌的镜头，
        // 跨更新保留会让材料行（深层）一直被过滤，看起来像数据丢了
        this.displayDepth = Integer.MAX_VALUE;
        this.rows.addAll(parsed.rows());
        this.blacklistItems.addAll(parsed.blacklist());
        this.machineBlacklistItems.addAll(parsed.machineBlacklist());
        this.recipeSelections.putAll(parsed.selections());
        this.machineChoices.putAll(parsed.machines());
        // 本地机器级选择覆盖合并（见 localMachineChoices 注释）：服务端确认的键撤销覆盖
        var localIt = this.localMachineChoices.entrySet().iterator();
        while (localIt.hasNext()) {
            var e = localIt.next();
            if (this.machineChoices.containsKey(e.getKey())) {
                localIt.remove();   // 快照已含此键：服务端权威
            } else {
                this.machineChoices.put(e.getKey(), e.getValue());
            }
        }
    }

    /** 树状态落定后的呈现：状态行、进度条、树组件重建、黑名单弹窗、视口语义、收割派发。
     *  @param prebuiltSeeds 首棵树分帧组装好的展示条目（对应全量行）；null = 重建时现场组装 */
    private void presentTree(@Nullable List<TreeGraph.Seed<SmartNodeData>> prebuiltSeeds) {
        // 系统状态行：真实数据流（树行数 / 空白样板存量）
        if (this.statusLabel != null) {
            this.statusLabel.text(Component.literal(
                    "::NODES:" + this.rows.size() + " BLANK:" + this.blankPatternCount()));
        }
        // 首棵树到达：进度条走完——有树 = 满格后淡出（淡出盖在已落屏的树上，不拖慢树出现）；
        // 空树 = 直接收。之后换目标/收割重发期间树上已有内容，不再盖加载条（它只属于
        // "开屏空窗"这一段）。treeLoaded 落字段：resize 整体重建的新进度条按它恢复正确状态
        boolean first = !this.treeLoaded;
        this.treeLoaded = true;
        if (this.loadingBar != null) {
            if (first && !this.rows.isEmpty()) {
                this.loadingBar.finish();
            } else {
                this.loadingBar.setLoading(false);
            }
        }
        this.refreshInspectorData();
        // 换目标（根键变化）重置视口：旧树的缩放/平移对新树毫无意义，
        // 携带过去只会把新树摇出视野（"切物品后树消失，右键收起才回来"的根因）。
        // 根键覆盖材料根（流体顶级目标 stack 恒空，按物品判会把不同流体判成同一
        // "minecraft:air"——换流体目标不重置的实锤隐患）
        var row0 = this.rows.isEmpty() ? null : this.rows.get(0);
        String rootId;
        if (row0 == null) {
            rootId = "";
        } else if (row0.stack().isEmpty() && !row0.material().isEmpty()) {
            var rootSpec = io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.parse(row0.material());
            rootId = rootSpec != null ? rootSpec.truncationKey() : row0.material();
        } else {
            rootId = BuiltInRegistries.ITEM.getKey(row0.stack().getItem()).toString();
        }
        if (!rootId.equals(this.lastRootId)) {
            this.lastRootId = rootId;
            this.pendingViewportReset = true;
        }
        this.rebuildTree(prebuiltSeeds);
        // 黑名单变化时同步刷新弹窗条目
        this.blacklistPanel.rebuildRows();
        // 收割重发期间的同目标更新：携带旧视口重建后再把顶级节点拉回中心
        // （重发的树在变宽，根的布局坐标会漂移；SPEC S-30）。
        // 用户动作触发的重发除外——那只是内容微调，视点应该原地不动
        boolean userUpdate = this.pendingUserUpdate;
        this.pendingUserUpdate = false;
        this.pendingUserAnchor = false;
        this.pendingCenterNode = null;
        if (this.harvestCascade && !userUpdate && this.tree != null) {
            this.tree.requestCenterRoot();
        }
        // 查看器外部配方收割：树上出现"无配方/无材料"节点时，从当前查看器
        // （EMI/JEI，任意模组的机器配方）收割补充发给服务端重解析，最多 3 轮直到收敛
        // （树展开可能暴露新的未解析物品）。派发了收割 = 级联进行中（下一次更新继续居中）
        this.harvestCascade = TreeHarvest.harvestAndSend(this.anchor, this.rows, this.recipeSelections);
    }

    // ---------- owo UI ----------

    @Override
    protected OwoUIAdapter<FlowLayout> createAdapter() {
        return OwoUIAdapter.create(this, Containers::verticalFlow);
    }

    /** 窗口尺寸变化时整体重建界面（面板宽/树视口高是 build 时算定的；见方法体内的原因说明） */
    @Override
    public void resize(Minecraft minecraft, int width, int height) {
        // 窗口最大化/还原时必须整体重建：面板宽、树视口高都是 build() 时按窗口算的固定尺寸，
        // owo 的 init() 对已有适配器只 moveAndResize、不重跑 build——不置空适配器界面就停在旧尺寸（缩一小圈）。
        // 搜索文字跨重建保留；树的行数据/视口状态在字段里，build→rebuildTree 会带过去
        String search = this.searchBox != null ? this.searchBox.getValue() : "";
        // 窗口重建会换掉 uiAdapter，先关小窗防 open 标记滞留锁死画布点击
        this.wutSelectPanel.close();
        // 设置弹窗开着时窗口变了：同样先摘掉；它挂起的重建由本次 resize 一并完成
        this.uiSettingsPanel.close();
        this.uiRebuildPending = false;
        this.uiAdapter = null;
        super.resize(minecraft, width, height);
        if (this.searchBox != null && !search.isEmpty()) {
            this.searchBox.text(search);
        }
    }

    /**
     * 构建 owo 界面（窗口尺寸变化时整体重建，见 resize）。编排顺序自上而下：
     * 标题 → header 分隔线 → 工具行（ScreenWidgets.searchRow：全宽搜索 + 按钮组）→
     * 树视口（+依次截断悬浮按钮）→ 图例（ScreenWidgets.legendRow）→
     * 页脚分隔线 → 底部作业坞（ScreenWidgets.bottomDock：网络存储 + 玩家背包并排）。
     */
    @Override
    protected void build(FlowLayout root) {
        int guiHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        int guiWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        this.contentW = Math.max(240, (int) (guiWidth * 0.55));

        root.horizontalAlignment(HorizontalAlignment.CENTER);
        root.verticalAlignment(VerticalAlignment.CENTER);

        // 面板高 = 窗口高 - 4 - 查看器底部预留（EMI 搜索条避让，见 ScreenWidgets.
        // viewerBottomReserve；JEI/无查看器不预留——UI 与此前一致）
        int panelH = Math.max(200, guiHeight - 4 - ScreenWidgets.viewerBottomReserve());
        // 树视口以外的固定竖向开销（2026-09-13 布局重排：工具行全宽 + 存储网格移到
        // 底部与背包并排，顶部不再有 162px 窄列）。明细：标题行18 + header分隔线1 +
        // 工具行18 + 工具行下边距4 + 图例9 + 页脚分隔线1 + 底部坞83（并排：
        // max(存储列65, 背包列83)）或152（窄窗堆叠）+ 面板内边距11 + 子块间隙12。
        // 改布局必须同步此预算（曾漏加 9px 导致内容溢出面板底缘、背包撞进 EMI 底栏）；
        // 并排/堆叠判定与 ScreenWidgets.bottomDock 共用 wideBottom（单一权威）
        int fixedBudget = 18 + 1 + 18 + 4 + 9 + 1 + (wideBottom(this.contentW - 4) ? 83 : 152) + 11 + 12;
        int treeH = Math.max(36, panelH - fixedBudget);
        this.treeViewportH = treeH;

        // 面板经 UI 门面构造（主题底/描边/全息动效/间距收口在组件）；顶部内边距收窄
        // 是本屏定稿的个性化覆盖（标题贴近视口顶，2026-09-13）
        FlowLayout panel = io.github.madoka520.ae2intelligence.client.ui.UI.Panel(
                this.contentW + 12, panelH, Insets.of(3, 8, 8, 8),
                body -> this.buildBody(body, treeH));
        root.child(panel);

        this.rebuildGrid();
        this.rebuildTree();
        this.rebuildPlayerInv();
        // 初始数据请求移到首帧 render（requestInitialDataIfFirstFrame）：build 时发会
        // 抢在面板首帧渲染之前，服务端回应可能同帧到达——加载动画没有窗口
    }

    /** 面板内容（UI.Panel 的 slot）：标题行 → 工具行 → 树区（悬浮件绝对定位）→ 图例 → 底部作业坞
     *  （treeH/innerW 是 build() 按窗口算出的局部量，经 lambda 传入） */
    private void buildBody(FlowLayout panel, int treeH) {

        // 标题行：标题定宽占满左侧余量 + "切换终端"/"界面设置"两枚按钮贴行右缘（与
        // 管理终端标题行同款观感/布局，2026-09-12 用户定稿"参考管理终端的切换"）——
        // 切换是固定单一目标：
        // AE2 原版样板编码终端界面（本部件继承原版编码终端，代开即原生工作；手动
        // 自由挑输入做自定义样板的缺口由原版界面补齐）。返回 = 原版界面里的返回
        // 按钮（TerminalBackButtonHook 注入）或关掉重右键本部件
        int innerW = this.contentW - 4;
        {
            var titleRow = Containers.horizontalFlow(Sizing.fixed(innerW), Sizing.fixed(18));
            titleRow.gap(4);
            titleRow.verticalAlignment(VerticalAlignment.CENTER);
            // 全息风标题：加粗 + 主题青（颜色随 UiStyle.flux()）
            // 终端式标题：:: 前缀 + 加粗 + 主题青（cosmicbroth 式伪代码语言）
            titleRow.child(Components.label(
                            Component.literal("::").append(this.title.copy()).withStyle(ChatFormatting.BOLD))
                    .color(Color.ofRgb(UiStyle.flux()))
                    .horizontalSizing(Sizing.fixed(innerW - 2 * (ItemSlot.SIZE + 4))));
            var switchIcon = new ItemStack(BuiltInRegistries.ITEM.get(
                    ResourceLocation.parse("ae2:pattern_encoding_terminal")));
            var switchButton = new ItemSlot(switchIcon, UiStyle.hub())
                    .onLeftClick(() -> PacketDistributor.sendToServer(
                            new SwitchEncodingTerminal(this.anchor)));
            switchButton.tooltip(List.of(
                    Component.translatable("gui.ae2intelligence.switch_terminal")
                            .withStyle(ChatFormatting.YELLOW),
                    switchIcon.getHoverName().copy().withStyle(ChatFormatting.GRAY)));
            titleRow.child(switchButton);
            // 界面设置（菱形物品框 / 白色仿 AE 风格背景）：再点齿轮 = 关弹窗
            titleRow.child(ScreenWidgets.settingsButton(() -> {
                if (this.uiSettingsPanel.isOpen()) {
                    this.uiSettingsPanel.close();
                } else {
                    this.uiSettingsPanel.open();
                }
            }));
            panel.child(titleRow);
            // header 分隔线（2026-09-13 用户定稿）：标题区与内容区的全息分区线
            panel.child(ScreenWidgets.holoDivider(innerW));
        }

        // 工具行（2026-09-13 布局重排）：搜索框占满左侧余量 + 按钮组贴右缘（ScreenWidgets）
        var toolbar = ScreenWidgets.searchRow(this, innerW);
        toolbar.margins(Insets.bottom(4));
        panel.child(toolbar);

        // 树视口 + 悬浮按钮：全部<b>绝对定位直接挂树区</b>，不套覆盖层——全尺寸
        // 容器层会被 owo 的 tooltip 候选链当作"最深的悬停目标"截断（候选遍历按
        // isInBoundingBox 而非 childAt，盖在画布上的层永远排在链末端），树节点的
        // tooltip 全部渲染不到（2026-09-14 实锤两次：childAt 穿透无效）。悬浮件
        // 各自 18px 小区域，天然不挡画布；树视口的点击/拖拽/滚轮走 NodeClicks
        // 屏幕级直路由（mouseClicked 等覆写），不经 owo childAt 派发
        var treeArea = Containers.verticalFlow(Sizing.fixed(this.contentW + 2), Sizing.fixed(treeH));
        this.treeFlow = Containers.verticalFlow(Sizing.fixed(this.contentW + 2), Sizing.fixed(treeH));
        // 双向居中：空目标占位提示画在树区中心（2026-09-18 用户定稿"未选择物品时
        // 提示放中心"）——画布子件恒等于容器尺寸，对齐设置对其无影响
        this.treeFlow.horizontalAlignment(HorizontalAlignment.CENTER);
        this.treeFlow.verticalAlignment(VerticalAlignment.CENTER);
        treeArea.child(this.treeFlow);
        treeArea.child(ScreenWidgets.collapseButton(this));
        // 万能终端切换（仅经 WUT 会话）：悬浮在"收"按钮正下方——左侧一列，2026-09-12
        // 用户定稿"和别的无线终端的按钮一样放左边"（早前误读截图挪过右侧，已否决）；
        // 点击行为按 ae2wtlib 版本分流（2026-12-14）：新版（≥19.5.0）打开终端选择小窗、
        // 旧版左键下一个 / 右键上一个（见 WutCycleUi）；
        // 外包 tooltip 容器（画布悬浮位 ItemSlot 自带 tooltip 不显示，实锤），
        // 输入让位守卫见 NodeClicks.insideCollapseButton
        var wutButton = this.viaWut
                ? WutCycleUi.button(this.wutSlot, false,
                        terminals -> this.wutSelectPanel.open(this.uiRoot(), this.wutBtnRef, terminals, false))
                : null;
        if (wutButton != null) {
            var wutHolder = Containers.horizontalFlow(Sizing.fixed(18), Sizing.fixed(18));
            wutHolder.child(wutButton);
            wutHolder.positioning(Positioning.absolute(2, 22));   // "收"(2,2) 的下一行
            wutHolder.tooltip(WutCycleUi.floatingTooltip(this.wutSlot));
            this.wutBtnRef = wutHolder;
            treeArea.child(wutHolder);
        }
        // 检查卡（inspector hover card，2026-09-13 用户构想）：18px 小方框（与工具行
        // 按钮同尺寸），绝对定位贴树区右缘——x = 树区宽-右距6-框宽18，右缘与工具行
        // 最右按钮右缘对齐。组件 = 可见框本体（展开卡是小框 draw 里的纯绘制层），
        // 定位的就是看得见的东西。（曾在 overlay 里走流式右对齐，实锤未生效——框
        // 被排到左上角压着"收"按钮，截图+日志双重确认，故回绝对定位；勿再试流式）
        var inspector = new InspectorCard(this);
        inspector.positioning(Positioning.absolute(
                this.contentW + 2 - 6 - InspectorCard.COLLAPSED, 2));
        this.inspectorRef = inspector;
        treeArea.child(inspector);
        // 加载进度条：开屏期树画布中央悬浮，首棵树落屏后淡出——与"收"/WUT/检查卡同为
        // 绝对定位单元素悬浮件（不套覆盖层，同前述 tooltip 候选链教训）；加载期间无输入
        // 无 tooltip，不与画布交互冲突
        var loading = new LoadingBar();
        loading.setLoading(!this.treeLoaded);   // resize 重建恢复正确状态（首开 = 加载中）
        loading.positioning(Positioning.absolute(
                (this.contentW + 2 - LoadingBar.WIDTH) / 2,
                (treeH - LoadingBar.HEIGHT) / 2));
        this.loadingBar = loading;
        treeArea.child(loading);
        panel.child(treeArea);

        panel.child(ScreenWidgets.legendRow(this, innerW));

        // 底部作业坞（2026-09-13 布局重排）：页脚分隔线与 header 对称，框住底部；
        // 网络存储 + 玩家背包并排成对（窄窗回退堆叠），树画布换来约 50px 高度
        panel.child(ScreenWidgets.holoDivider(innerW));
        panel.child(ScreenWidgets.bottomDock(this, innerW));
    }

    /** UI 根容器（供 BlacklistPanel 等同包协作者挂/卸 overlay） */
    @Override
    public FlowLayout uiRoot() {
        return this.uiAdapter.rootComponent;
    }

    /** 界面设置变化（UiSettingsPanel 关闭时调用）：挂起重建，下一帧 render 开头执行 */
    @Override
    public void requestUiRebuild() {
        this.uiRebuildPending = true;
    }

    /** 造一个物品格子；itemId 非空时左键 = 把该物品设为合成树目标 */
    ItemSlot slotItem(ItemStack stack, @Nullable String itemId) {
        var comp = new ItemSlot(stack, UiStyle.raw());
        // 树画布拖拽中格子物品照常显示（与查看器拖放区分，见 SlotComponent.draw）
        comp.treePanning(() -> this.canvas != null && this.canvas.isDragging());
        if (itemId != null) {
            comp.onLeftClick(() ->
                    PacketDistributor.sendToServer(new SetTarget(this.anchor, itemId)));
        }
        return comp;
    }

    /** 搜索框内容变化 → 按名称过滤重建存储网格 */
    void onSearchChanged(String query) {
        this.rebuildGrid();
    }

    // ---------- 重建各区块 ----------

    /** 重建网络存储网格（搜索过滤 + 9 列矩形铺格）。
     *  存储清单 2s 轮询/搜索过滤都会走到这里整体重建子件——重建前捕获滚动偏移、
     *  重建后恢复（owo 在内容塌 0 的瞬间会把偏移钳回 0，"总自己跳回顶部"的根因，
     *  见 ScreenWidgets.OffsetScrollContainer 注释） */
    private void rebuildGrid() {
        if (this.storageScroll != null) {
            this.storageScrollKeep = this.storageScroll.offset();
        }
        InventorySections.rebuildStorageGrid(this.storageFlow, this.storageItems,
                this.searchBox == null ? "" : this.searchBox.getValue(), this::slotItem);
        if (this.storageScroll != null) {
            this.storageScroll.restore(this.storageScrollKeep);
        }
    }

    /** 重建玩家背包网格（36 格 = 9 列 × 4 行） */
    private void rebuildPlayerInv() {
        InventorySections.rebuildPlayerInventory(this.playerInvFlow, this::slotItem);
    }

    /** 用户动作发包前调用：其触发的树重发到达时不重定位视口（SPEC S-30 携带旧视口） */
    /**
     * 批量编码样板（阶段 C）：按当前树行组计划——每个还没有样板的物品节点一条
     * （材料叶子/函数引用/截断/环跳过，函数定义组照收），配方取节点选定/首个分支，
     * 机器提示取机器行的选中/首个机器（服务端据此匹配贴机器的供应器）；
     * 128 条一包分块发送。服务端统计回报聊天栏并重发树（新样板物品变绿）。
     * 闸门次序：树上有未加载节点（S-58）→ 未指定分支 → 没有可编码项 → 没有空白样板。
     */
    public void onBatchEncode() {
        if (this.rows.isEmpty()) {
            return;
        }
        var seeds = TreeEntries.build(this.rows, this.recipeSelections, this.machineChoices,
                java.util.Set.copyOf(this.machineBlacklistItems), this.branchPages);
        var player = Minecraft.getInstance().player;
        // 未加载节点（S-58）：子树没算 = 这棵树还没看完，编出来的样板会缺它们下面的配方——
        // 整批拒绝（零编码），左键加载或右键截断之后才能批量。按展示条目数：S-52 分页
        // 收起的分支本就不在计划里，不计。排在其余闸门之前——没看完的树谈不上"未指定分支"
        int unloaded = 0;
        for (var seed : seeds) {
            if (seed.data().kind() == NodeKind.UNLOADED) {
                unloaded++;
            }
        }
        if (unloaded > 0) {
            if (player != null) {
                player.displayClientMessage(Component.translatable(
                                "message.ae2intelligence.batch.unloaded", unloaded)
                        .withStyle(ChatFormatting.RED), false);
            }
            return;
        }
        var entries = new ArrayList<BatchEncodePatterns.Entry>();
        var seen = new java.util.HashSet<String>();
        var unselected = new ArrayList<String>();
        // 遍历展示条目（seeds）而非原始行（rows）：条目表经 S-52 分页过滤后与行表**不同长**，
        // 用行下标去取条目必错位——要么越界崩溃、要么静默读错行的数据（2026-10-12 用户实锤
        // "没有样板时点生成样板崩溃"：无样板大树分支多、分页生效，778 长条目表取下标 788 越界）。
        // 条目即玩家当前所见（分页收起的分支本就不在计划里），机器槽/样板覆盖等增强数据齐备
        for (int i = 0; i < seeds.size(); i++) {
            var data = seeds.get(i).data();
            if ("r".equals(data.fn()) || "x".equals(data.fn())
                    || (!data.label().isEmpty() && !data.machines().isEmpty())) {
                continue;   // 函数引用 / 展开节点（S-52 伪节点不可编码）/ 机器行（机器行物品是占位空气，只作下面物品行的配方与机器提示来源）
            }
            // 材料配方（化学品/流体输出）与物品同构参与批量：单配方/已选直接编，
            // 多配方未选走同一闸门；Entry.itemId 用自描述材料键（服务端按键空间路由），
            // 真实需求量由服务端从配方定义读取（客户端不传）
            var materialSpec = data.material().isEmpty() ? null
                    : io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.parse(data.material());
            if (!data.material().isEmpty() && materialSpec == null) {
                continue;   // 材料规格解析失败：按不可编码处理
            }
            // 绿节点（已有样板，含缓存器口径）不在此预筛——服务端是唯一裁决方
            // （covered 供应器口径跳过 / 缓存命中走部署链），客户端筛会把缓存部署饿死
            // （2026-10-18 缓存样板也变绿后两口径在客户端不可分，统一交服务端报告跳过原因）
            // 未指定的配方（多配方物品/材料未选分支）：拒绝整个批量——数 depth+1 机器行的分支数
            if (data.recipeId() == null) {
                // 扫完整棵子树数 depth+1 的机器行（分支 DFS 交错——分支1→材料→分支2→材料…，
                // 在首个更深行就停的话永远只数到 1 个分支，闸门失效的根因）；
                // 分页视图下只数得见可见机器行（min(分支数, BRANCH_PAGE=5)），阈值 >1 判定不受影响
                int branches = 0;
                for (int j = i + 1; j < seeds.size()
                        && seeds.get(j).depth() > seeds.get(i).depth(); j++) {
                    if (seeds.get(j).depth() == seeds.get(i).depth() + 1
                            && !seeds.get(j).data().machines().isEmpty()) {
                        branches++;
                    }
                }
                if (branches > 1) {
                    // 材料节点用键空间描述符的本地化标题（裸 id 如 mekanism:hydrogen 对玩家不友好）
                    unselected.add(materialSpec != null
                            ? io.github.madoka520.ae2intelligence.client.gui.browser.MaterialKinds
                                    .of(materialSpec.kind()).title(materialSpec, data.label()).getString()
                            : data.stack().getHoverName().getString());
                    continue;
                }
                // 排障：闸门放行/拦截的判定依据（多配方未选却放行时看 branches 数与行形态）
                io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug("[批量闸门] {} recipeId={} 分支数={} 判定={}",
                        materialSpec != null ? materialSpec.truncationKey()
                                : data.stack().getHoverName().getString(),
                        data.recipeId(), branches, branches > 1 ? "拦截" : "放行");
            }
            String recipeId = data.recipeId() == null ? null : data.recipeId().toString();
            // 机器清单 = 子机器行（depth+1）携带的全部机器槽图标（选中/首选排首位——
            // 服务端按序匹配贴机器供应器；2026-10-18 用户定稿"没有首选机器时自动放入
            // 列表里其它机器"，同一条配方这些机器都能执行）
            var machineItems = new ArrayList<String>();
            if (i + 1 < seeds.size() && seeds.get(i + 1).depth() == seeds.get(i).depth() + 1
                    && !seeds.get(i + 1).data().machines().isEmpty()) {
                var machineRow = seeds.get(i + 1).data();
                if (recipeId == null && machineRow.recipeId() != null) {
                    recipeId = machineRow.recipeId().toString();
                }
                var slots = machineRow.machines();
                if (slots != null && !slots.isEmpty()) {
                    var pick = slots.stream().filter(s -> s.selected()).findFirst().orElse(slots.get(0));
                    if (pick != null && !pick.icon().isEmpty()) {
                        machineItems.add(BuiltInRegistries.ITEM.getKey(pick.icon().getItem()).toString());
                    }
                    for (var slot : slots) {
                        if (slot != pick && !slot.icon().isEmpty()) {
                            machineItems.add(BuiltInRegistries.ITEM.getKey(slot.icon().getItem()).toString());
                        }
                    }
                }
            }
            if (recipeId == null) {
                continue;   // 原料/截断/环：没有可编码配方
            }
            // 物品行 → 物品 id；材料行 → 自描述材料键（"键空间:id"，服务端按形态路由到材料配方编码）
            var itemId = materialSpec != null ? materialSpec.truncationKey()
                    : BuiltInRegistries.ITEM.getKey(data.stack().getItem()).toString();
            if (!seen.add(itemId)) {
                continue;
            }
            entries.add(new BatchEncodePatterns.Entry(itemId, recipeId, machineItems));
        }
        // 有未指定的配方：禁止生成（左键点选分支后再试），一条都不发
        if (!unselected.isEmpty()) {
            if (player != null) {
                player.displayClientMessage(Component.translatable(
                                "message.ae2intelligence.batch.cancelled", unselected.size(),
                                joinNames(unselected, 5))
                        .withStyle(ChatFormatting.RED), false);
            }
            return;
        }
        if (entries.isEmpty()) {
            if (player != null) {
                player.displayClientMessage(Component.translatable("message.ae2intelligence.batch.all_encoded")
                        .withStyle(ChatFormatting.GRAY), false);
            }
            return;
        }
        // 空白样板一张都没有：编码必然全部失败，客户端直接拦下不发包
        //（数量以服务端耗用为准，这里只是预检——0 张时没有部分成功可言）
        if (this.blankPatternCount() <= 0) {
            if (player != null) {
                player.displayClientMessage(Component.translatable("message.ae2intelligence.batch.no_blanks")
                        .withStyle(ChatFormatting.RED), false);
            }
            return;
        }
        // markUserAction(false)：批量按钮是工具栏按钮不是画布节点点击——锚定会用
        // treeSession.lastClick 里的陈旧节点锚点把视口拽回旧位置（用户实锤"生成样板
        // 按钮会重置视图"，2026-09-19）；批量编码不改行集合（节点只变绿），纯携带视口
        this.markUserAction(false);
        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                "[批量编码] 客户端计划 {} 条: {}", entries.size(),
                entries.stream().map(e -> e.itemId() + "@" + e.recipeId()).toList());
        for (int from = 0; from < entries.size(); from += 128) {
            PacketDistributor.sendToServer(new BatchEncodePatterns(this.anchor,
                    new ArrayList<>(entries.subList(from, Math.min(entries.size(), from + 128)))));
        }
        if (player != null) {
            player.displayClientMessage(Component.translatable(
                            "message.ae2intelligence.batch.requested", entries.size())
                    .withStyle(ChatFormatting.GRAY), false);
        }
    }

    /** 名字清单 → 本地化列表（前 limit 个 + "等 N 个"折叠；分隔符/折叠尾缀随语言）——
     *  与服务端 PatternBatchEncoder.appendDetail 同构，聊天列表口径两处一致 */
    private static Component joinNames(List<String> names, int limit) {
        var joined = Component.empty();
        int shown = Math.min(limit, names.size());
        for (int i = 0; i < shown; i++) {
            if (i > 0) {
                joined.append(Component.translatable("message.ae2intelligence.sep"));
            }
            joined.append(Component.literal(names.get(i)));
        }
        if (names.size() > shown) {
            joined.append(Component.translatable("message.ae2intelligence.list_more", names.size()));
        }
        return joined;
    }

    /** 标记用户动作：本次重发到达后不重置视口（选择/截断等点击不应拉回居中），
     *  且按默认需要视口锚定（结构变化类动作布局坐标会漂移） */
    public void markUserAction() {
        this.markUserAction(true);
    }

    /**
     * 标记用户动作（可关闭视口锚定）。
     *
     * @param anchorViewport 重发后是否把视口锚定到被操作节点——机器级选择不改
     *                      行集合、节点不动，锚定纯属多余的一次拖拽（把行中心拽去
     *                      点击位，2026-09-18 用户实锤"选择机器不应触发重置视图"），
     *                      此类动作用 false：纯携带旧视口，画面纹丝不动
     */
    public void markUserAction(boolean anchorViewport) {
        this.pendingUserUpdate = true;
        this.pendingUserAnchor = anchorViewport;
    }

    /**
     * 标记用户动作并指定<b>居中目标</b>（2026-12-13 用户定稿）：重发到达后把该节点
     * 对齐到视口中心——选中分支=当前分支（收拢后它就是视线的主体，锚回点击位会让
     * 它偏在角落）；拉黑机器致当前分支消失=上级物品节点（分支没了视线不该跟着树洞
     * 跑）。优先于点击锚定（两者语义互斥：一个对准中心一个对准点击位）。
     */
    public void centerOnNode(String nodeId) {
        this.markUserAction(false);
        this.pendingCenterNode = nodeId;
    }

    /** S-52 本地展开（+5 条）：纯视图态——行数据本来就在本地，改分页映射后本地重建
     *  树视图，瞬时生效不发包（2026-09-19 服务端分页拆除） */
    public void expandBranchesLocal(String hubKey) {
        int page = Math.max(TreeEntries.BRANCH_PAGE, this.branchPages.getOrDefault(hubKey, TreeEntries.BRANCH_PAGE));
        this.branchPages.put(hubKey, page + TreeEntries.BRANCH_STEP);
        this.rebuildTree();
    }

    /**
     * 机器级选择本地落地（2026-10-18 用户定稿"选择机器仅仅只是选择机器，不应该对
     * 视图有影响"）：更新选择表 + <b>就地</b>翻转该父节点全部机器行的槽位选中态——
     * 不重发整树、不重建组件。此前机器选择也走 resendTree：整树重建导致悬浮展开框
     * 收回再弹出（闪烁）、视口被携带/锚定拖动，高亮变化被闪烁吞掉像"点了没反应"
     * （用户实锤三连）。服务端在同条件（配方未变只换机器）下跳过重发，与此配对。
     */
    public void applyMachineChoiceLocal(String parentKey, String machineKey) {
        this.machineChoices.put(parentKey, machineKey);
        this.localMachineChoices.put(parentKey, machineKey);
        if (this.tree != null) {
            this.tree.forEachData(data -> {
                if (!parentKey.equals(data.pickParentItemId()) || data.machines().isEmpty()) {
                    return;
                }
                data.machines().replaceAll(slot -> new io.github.madoka520.ae2intelligence.client.gui.tree.records.MachineSlot(
                        slot.recipeId(), slot.key(), slot.icon(), slot.name(),
                        slot.key().equals(machineKey)));
            });
            this.tree.refreshOptions();
        }
    }

    /** S-52 本地收回（-5 条，下限 5 删条目回到默认） */
    public void collapseBranchesLocal(String hubKey) {
        int page = this.branchPages.getOrDefault(hubKey, TreeEntries.BRANCH_PAGE);
        if (page <= TreeEntries.BRANCH_PAGE) {
            return;
        }
        if (page - TreeEntries.BRANCH_STEP > TreeEntries.BRANCH_PAGE) {
            this.branchPages.put(hubKey, page - TreeEntries.BRANCH_STEP);
        } else {
            this.branchPages.remove(hubKey);
        }
        this.rebuildTree();
    }

    /** 左键点函数引用节点 → 视口平移到该物品的定义框（缩放不变；找不到静默） */
    public void focusFunctionDefinition(String key) {
        if (this.tree != null) {
            this.tree.focusDefinition(key);
        }
    }

    /**
     * 单配方组物品节点中键拉黑的键：其<b>子机器行首选机器</b>的图标物品 id
     * （TREE_SPEC S-20 2026-12-13——拉黑机器而非配方）。行按 DFS 序：物品行下一条
     * depth+1 即机器行；machines 列槽格式 recipeId@typeUid@methodIcon，取首个非空
     * methodIcon。机器行缺失/全部无图标（原版熔炼类无类型同名物品）退回 fallback
     * （配方 id）——此时拉黑退化为拉黑配方，分支消失。
     */
    public String firstMachineKeyOf(String itemKey, String fallback) {
        for (int i = 0; i < this.rows.size(); i++) {
            var row = this.rows.get(i);
            if (!row.label().isEmpty() || !row.material().isEmpty()) {
                continue;   // 只匹配物品行（label/material 非空是机器行/材料行）
            }
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .getKey(row.stack().getItem()).toString();
            if (!id.equals(itemKey)) {
                continue;
            }
            if (i + 1 < this.rows.size()) {
                var next = this.rows.get(i + 1);
                if (next.depth() == row.depth() + 1 && !next.label().isEmpty()
                        && !next.machines().isEmpty()) {
                    for (String machine : next.machines()) {
                        String[] parts = machine.split("@", 3);
                        if (parts.length == 3 && !parts[2].isEmpty()) {
                            return parts[2];
                        }
                    }
                }
            }
            break;   // 找到物品行但子机器行没有可用图标：走 fallback
        }
        return fallback;
    }

    /**
     * 重建树视图：行 → 展示条目（EMI 增强）→ 画布 + 通用树组件。
     * 关键点：携带旧画布的视口（缩放/平移）到新画布——截断/选配方等操作都会让
     * 服务端重发整棵树并走这里，不带视口的话每次操作画面都会跳回居中 100%。
     */
    private void rebuildTree() {
        this.rebuildTree(null);
    }

    /**
     * 同上；首棵树可以带上游先分帧组装好的展示条目。
     * @param prebuiltSeeds 首棵树分帧组装的结果（全量行、视图折叠未生效时的条目——只有
     *                      首载满足）；null = 在这里一次性组装
     */
    private void rebuildTree(@Nullable List<TreeGraph.Seed<SmartNodeData>> prebuiltSeeds) {
        if (this.treeFlow == null) {
            return;
        }
        this.treeFlow.clearChildren();
        if (this.rows.isEmpty()) {
            // 开屏加载期间（首棵树数据未到）不显示"（空）"占位——树区只留中央进度条；
            // 空提示属于"确认无目标"之后的状态（首次数据到达、进度条已关时才出现）
            if (this.loadingBar == null || !this.loadingBar.isLoading()) {
                this.treeFlow.child(io.github.madoka520.ae2intelligence.client.ui.UI.Label(
                        Component.translatable("gui.ae2intelligence.tree.empty").withStyle(ChatFormatting.GRAY)));
            }
            this.canvas = null;
            this.tree = null;
            return;
        }

        // 行 → 展示条目（EMI 机器名/图标增强 + 机器槽组装 + 节点种类判定），见 TreeEntries；
        // "收"按钮的视图折叠在此过滤行——纯显示层控制，数据与截断标记不受影响
        var visibleRows = this.displayDepth == Integer.MAX_VALUE
                ? this.rows
                : this.rows.stream().filter(r -> r.depth() < this.displayDepth).toList();
        var seeds = prebuiltSeeds != null ? prebuiltSeeds
                : TreeEntries.build(visibleRows, this.recipeSelections, this.machineChoices,
                        java.util.Set.copyOf(this.machineBlacklistItems), this.branchPages);
        // 常规更新携带旧视口（缩放/平移不跳）；换目标/首载不携带——setData 默认
        // 顶级节点居中（SPEC S-30）；"收"按钮改为整树纵向适配视口——深树的收起
        // 发生在视野外，只有缩放到全貌每次点击的变化才可见
        boolean rootReset = this.pendingViewportReset;
        boolean fitReset = this.pendingViewportFit;
        this.pendingViewportReset = false;
        this.pendingViewportFit = false;
        CanvasComponent.ViewState prevView = rootReset || this.canvas == null
                ? null : this.canvas.viewState();
        // 用户动作触发的重发：视口锚定到被操作节点（仅结构变化类——选配方收拢分支
        // 后节点布局坐标大幅漂移，裸携带旧 pan 会把视口留在新布局的空白处，2026-09-18
        // 用户实锤"视图不知道跑哪去了"；机器级选择行集合不变，经 pendingUserAnchor
        // 关掉锚定纯携带视口）。换目标不锚定（走顶级居中语义）；两个标志在此只窥读，
        // 仍由 presentTree 消费（收割级联的重定位判定不受影响）
        TreeGraph.ClickAnchor clickAnchor = !rootReset && this.pendingUserAnchor && this.tree != null
                ? this.treeSession.lastClick : null;
        // 重建换的是全新树组件实例，但交互状态（揭示/高亮/展开目标/后退栈）住在
        // 共享 Session 里逐实例转交——新增状态默认跟走，不再逐字段搬运
        this.canvas = new CanvasComponent(this.contentW + 2, this.treeViewportH);
        this.tree = new TreeGraph<>(this.canvas, SmartTreePresenter.INSTANCE, treeStyle(), this.treeSession);
        this.tree.setListener(this.nodeClicks);
        this.tree.setHoverBlock(this::inspectorHoverBlock);
        long layoutStart = prebuiltSeeds != null ? System.nanoTime() : 0L;
        this.tree.setData(seeds);
        if (prebuiltSeeds != null) {
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[首开] 布局 {}ms", (System.nanoTime() - layoutStart) / 1_000_000L);
        }
        if (prevView != null) {
            this.canvas.applyViewState(prevView);
        } else if (fitReset) {
            this.tree.fitVertically();
        } else {
            // 首载/换目标：顶级节点居中——定位推迟到首帧渲染后执行（SPEC S-30）
            this.tree.requestCenterRoot();
        }
        if (this.pendingCenterNode != null) {
            // 居中语义（2026-12-13 定稿）：把目标节点对齐到视口中心——选分支=当前
            // 分支、拉黑致分支消失=上级节点。节点不在新树（罕见：目标自身被拉黑）
            // = 不挂起，保底携带 pan。用完即清
            this.tree.requestCenterNode(this.pendingCenterNode);
            this.pendingCenterNode = null;
        } else if (clickAnchor != null) {
            // 视口锚定到被操作节点（下一帧 draw 施放；锚点不在新树 = 节点已消失，
            // 保底保持携带 pan）
            this.tree.requestAnchorViewport(clickAnchor.nodeId(), clickAnchor.x(), clickAnchor.y());
        }
        this.treeFlow.child(this.canvas);
    }

    // ---------- 查看器集成辅助（EMI/JEI 共用，只含 MC 类型） ----------

    /** 界面面板的边界（查看器用此定位物品面板） */
    public net.minecraft.client.renderer.Rect2i getGuiBounds() {
        return ScreenWidgets.guiBounds(this.uiAdapter);
    }

    /**
     * 目标格的屏幕边界（查看器拖放的投放目标）。目标格已并入检查卡
     * （2026-09-13 合并定稿）：投放区 = 检查卡收起态的 18px 小方框——
     * 拖放期间卡片保持收起（InspectorCard 内抑制展开），投放目标稳定。
     */
    public net.minecraft.client.renderer.Rect2i getTargetSlotBounds() {
        if (this.inspectorRef == null) {
            return null;
        }
        // 投放容差 ±8px：目标格只有 18px，拖放松手点极易脱靶（2026-10-25 用户拖盐水
        // 实锤无任何反馈——日志零 SetTarget 记录），EMI/JEI 两个拖放入口共用本边界
        var b = this.inspectorRef.targetDropBounds();
        int pad = 8;
        return new net.minecraft.client.renderer.Rect2i(
                b.getX() - pad, b.getY() - pad, b.getWidth() + pad * 2, b.getHeight() + pad * 2);
    }

    /** 树组件悬停阻断区：终端选择小窗/界面设置弹窗打开时整屏阻断（画布节点不响应
     *  悬停/展开）；检查卡展开时阻断卡区域（收起时 18px 小框不阻断） */
    @Nullable
    net.minecraft.client.renderer.Rect2i inspectorHoverBlock() {
        if (this.wutSelectPanel.isOpen() || this.uiSettingsPanel.isOpen()) {
            return new net.minecraft.client.renderer.Rect2i(0, 0, this.width, this.height);
        }
        return this.inspectorRef != null && this.inspectorRef.isCardShown()
                ? this.inspectorRef.interactBounds() : null;
    }

    /** 查看器（EMI/JEI）拖拽物品设为目标 */
    public void setTargetFromBrowser(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        PacketDistributor.sendToServer(new SetTarget(this.anchor, itemId));
    }

    /**
     * 查看器拖拽流体设为目标（2026-10-23 用户定稿"液体可作顶级合成目标"）：
     * key 为自描述材料键（{@code fluid:<id>}），服务端按键形态路由材料主体。
     */
    public void setTargetFromMaterialKey(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        PacketDistributor.sendToServer(new SetTarget(this.anchor, key));
    }

    // ---------- 渲染帧 ----------

    /** 初始数据已请求（resize 重建不重发——实例字段在屏幕对象上，跨 build 存活） */
    private boolean initialDataRequested;

    /** 首帧 render 主动请求树数据（客户端驱动开屏）：面板+进度条已经上屏；请求在
     *  render 里发保证至少一帧进度条可见后才可能有数据到达（2026-09-19 用户定稿
     *  "先打开面板再去请求数据"） */
    private void requestInitialDataIfFirstFrame() {
        if (!this.initialDataRequested) {
            this.initialDataRequested = true;
            this.firstOpenRequestedAtMs = System.currentTimeMillis();
            PacketDistributor.sendToServer(new io.github.madoka520.ae2intelligence.network.records.RequestTree(
                    this.anchor));
            if (this.storageItems.isEmpty()) {
                PacketDistributor.sendToServer(new RequestStorage(this.anchor));
            }
        }
    }

    /** 首棵树的分帧组装（render 每帧推进一片；游标非空 = 进行中）：进度条按已处理行数
     *  填充，组装完当场落屏。重建发生在本帧 owo 绘制之前——与数据回调在帧间重建是同一
     *   时机，不在 owo 事件派发中途（那里的重建才必须推迟，见 uiRebuildPending） */
    private void advanceFirstTree() {
        var builder = this.firstTreeBuilder;
        if (builder == null) {
            return;
        }
        builder.advance(FIRST_TREE_SLICE_NANOS);
        this.firstTreeSlices++;
        if (this.loadingBar != null) {
            this.loadingBar.setProgress(FIRST_TREE_PARSED_FRACTION
                    + FIRST_TREE_ASSEMBLE_FRACTION * builder.progress());
        }
        if (!builder.done()) {
            return;
        }
        this.firstTreeBuilder = null;
        var seeds = builder.seeds();
        this.firstTreeFramePending = true;
        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                "[首开] 行组装 {}ms / {} 帧，{} 行 → {} 条目",
                (System.nanoTime() - this.firstTreeAssembleStartNanos) / 1_000_000L,
                this.firstTreeSlices, this.rows.size(), seeds.size());
        this.presentTree(seeds);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        // 界面设置变化后的重建（弹窗关闭时挂起）：颜色/外框是 build 时定进组件的，整体
        // 重建才换肤——走窗口 resize 同一条路径（搜索词/树数据/视口状态都带得过去）
        if (this.uiRebuildPending) {
            this.uiRebuildPending = false;
            this.resize(this.minecraft, this.width, this.height);
        }
        this.requestInitialDataIfFirstFrame();
        this.advanceFirstTree();
        // 活性刷新：每 2s 请求一次存储清单（对齐样板管理总览的轮询惯例）——批量编码
        // 耗空白样板/玩家再放入后，空白样板格与底部物品栏跟着网络实际状态走
        long now = System.currentTimeMillis();
        if (now - this.lastStoragePollMs >= STORAGE_POLL_MS) {
            this.lastStoragePollMs = now;
            PacketDistributor.sendToServer(new RequestStorage(this.anchor));
        }
        // 世界背景压暗（仿通量网络的沉浸感）；挂起单击的结算在树组件 draw 里
        guiGraphics.fillGradient(0, 0, this.width, this.height, UiStyle.screenBgTop(), UiStyle.screenBgBottom());
        // 面板棋盘格的鼠标点亮特效：坐标每帧喂入装饰层（cosmicbroth/checkerboard 式交互）
        HoloPanelDecor.mouse(mouseX, mouseY);
        long frameStart = this.firstTreeFramePending ? System.nanoTime() : 0L;
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        if (this.firstTreeFramePending) {
            // 树的首帧：图标烘焙/贴图上传都落在这一帧，单独量一笔
            this.firstTreeFramePending = false;
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[首开] 树首帧绘制 {}ms", (System.nanoTime() - frameStart) / 1_000_000L);
        }
        this.rebuildPlayerInvIfChanged();
    }

    /** 玩家背包物品变化（增删/换位）时刷新背包网格 */
    private void rebuildPlayerInvIfChanged() {
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        String signature = inventorySignature(player.getInventory());
        if (!signature.equals(this.lastInvSignature)) {
            this.lastInvSignature = signature;
            this.rebuildPlayerInv();
        }
    }

    /** 背包 36 格的物品指纹（逐格物品 id 拼接） */
    private static String inventorySignature(Inventory inv) {
        var signature = new StringBuilder(36 * 8);
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            signature.append(stack.isEmpty() ? '-' : BuiltInRegistries.ITEM.getKey(stack.getItem())).append(',');
        }
        return signature.toString();
    }

    // ---------- 输入：树视口直接路由，其余交回 owo ----------

    /** 树视口内的点击由屏幕层直接接管（绕过 owo 事件派发），语义路由见 {@link NodeClicks}。
     *  画布消费的点击手动清 owo 焦点：直路由绕过了 super.mouseClicked 里的
     *  updateClickFocus，不主动清的话搜索框会一直保持焦点吸走键盘输入（E 键也关不掉界面） */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.nodeClicks.mouseClicked(mouseX, mouseY, button)) {
            // BaseOwoHandledScreen 没有 focusHandler() 访问器，经根组件取共享
            // FocusHandler（Component 接口的公开方法）
            this.uiAdapter.rootComponent.focusHandler().focus(null,
                    io.wispforest.owo.ui.core.Component.FocusSource.MOUSE_CLICK);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** 拖拽平移进行中：按鼠标增量移动树内容（拖拽状态由 NodeClicks 持有） */
    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.nodeClicks.mouseDragged(mouseX, mouseY)) {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    /** 松开鼠标：结束拖拽平移（无论落点在哪都复位标记） */
    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        this.nodeClicks.mouseReleased();
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /** 树视口内的滚轮 = 缩放（以视口中心为锚点）；弹窗打开时不抢 */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.nodeClicks.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // ---------- 视图折叠（"收"按钮：纯视图控制，不发包、不持久化、不影响截断标记） ----------

    /**
     * 收起/展开一层"配方层"。树的层深有奇偶规律：物品恒在偶数层、机器行恒在奇数层，
     * 收起就是把显示上限收到某个奇数层——机器行连同其下全部材料一起收进父物品
     * （下限 1 = 只剩根），展开反向 +2，不再隐藏任何行时恢复不限。
     */
    void foldTree(int delta) {
        int maxDepth = this.rows.stream().mapToInt(TreeData.Row::depth).max().orElse(0);
        if (delta < 0) {
            int limit = this.displayDepth == Integer.MAX_VALUE
                    ? (maxDepth % 2 == 1 ? maxDepth : maxDepth - 1)
                    : this.displayDepth - 2;
            this.displayDepth = Math.max(1, limit);
        } else {
            int next = this.displayDepth == Integer.MAX_VALUE ? Integer.MAX_VALUE : this.displayDepth + 2;
            this.displayDepth = next > maxDepth ? Integer.MAX_VALUE : next;
        }
        this.pendingViewportFit = true;
        this.rebuildTree();
    }

    // ---------- 按键 ----------

    /** 按键：弹窗打开时 ESC 只关弹窗；E 在非输入焦点时关界面（与物品栏一致的习惯） */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // 弹窗打开时 ESC 只关弹窗（在屏幕层消费，避免 overlay 自移除导致状态失真）
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && this.blacklistPanel.isOpen()) {
            this.blacklistPanel.close();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && this.wutSelectPanel.isOpen()) {
            this.wutSelectPanel.close();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && this.uiSettingsPanel.isOpen()) {
            this.uiSettingsPanel.close();
            return true;
        }
        if (ScreenWidgets.eKeyClose(this, keyCode)) {
            this.onClose();
            return true;
        }
        // Alt+← = 返回上一次函数跳转前的视口（浏览器后退习惯；HUD 返回按钮同款）
        if (keyCode == GLFW.GLFW_KEY_LEFT && (modifiers & GLFW.GLFW_MOD_ALT) != 0
                && this.tree != null) {
            this.tree.goBack();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}

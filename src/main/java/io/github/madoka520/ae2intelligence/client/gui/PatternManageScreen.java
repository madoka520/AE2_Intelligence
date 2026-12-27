package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.ui.HoloPanelDecor;
import io.github.madoka520.ae2intelligence.client.ui.ItemSlot;
import io.github.madoka520.ae2intelligence.client.gui.browser.RecipeBrowsers;
import io.github.madoka520.ae2intelligence.client.ui.widget.CanvasComponent;
import io.github.madoka520.ae2intelligence.client.ui.widget.TreeGraph;
import io.github.madoka520.ae2intelligence.compat.FusableTerminals;
import io.wispforest.owo.ui.base.BaseOwoHandledScreen;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.Positioning;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.VerticalAlignment;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraftforge.resource.ResourcePackLoader;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import io.github.madoka520.ae2intelligence.network.records.EditExistingPattern;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternManager;
import io.github.madoka520.ae2intelligence.network.records.PatternDef;
import io.github.madoka520.ae2intelligence.network.records.PatternLink;
import io.github.madoka520.ae2intelligence.network.records.PatternGraph;
import io.github.madoka520.ae2intelligence.network.records.RequestPatternList;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternCache;
import io.github.madoka520.ae2intelligence.network.records.SwitchPatternTerminal;
import io.github.madoka520.ae2intelligence.network.records.TakePattern;
/**
 * 智能样板管理终端界面：<b>样板总览</b>——节点 = 网络里的每条样板（图标 = 产物），
 * 按<b>产物模组</b>分组框展示（每模组一框，框顶 = 模组图标 + 名字，无 logo 回退名字文字），
 * 同模组样板间"产物 → 输入"的关系连线。数据是服务端发来的样板清单 + 下标对连线
 * （PatternGraph 分块），视图在客户端自建——不复用合成树的行协议/节点管线。
 * <p>
 * 悬停 tooltip 显示 类型（配方类型名，查看器分类查询）/ 输入清单 / 产物×N；
 * 画布拖拽缩放照常（通用树组件能力）。两个节点手势：<b>右键 = 取出该条样板</b>
 * （TakePattern：右键不参与双击判定、立即送达——供应器移除 → 入背包，服务端
 * 改完立即重发清单，节点滑移补位动画）；<b>双击 = 就地编辑</b>（EditExistingPattern：
 * 服务端匹配真实样板堆 → 载入同网络编码终端，打开 SmartPatternEditMenu——编码保存
 * 写回供应器原槽位，不耗空白样板）。
 * 右上角"样板缓存"按钮打开<b>全局样板缓存容器</b>（PatternCacheMenu 真实物品栏操作）。
 * <p>
 * 活性刷新：界面开着每 2s 轮询（服务端按清单签名比对，未变不重发）；刷新携带视口。
 */
public class PatternManageScreen extends BaseOwoHandledScreen<FlowLayout, SmartTreeDummyMenu>
        implements UiSettingsPanel.Host {

    private final TerminalAnchor anchor;

    /** 可切换终端清单（内置原版样板访问终端 + 融合所得；恒非空 → 切换按钮常驻）与轮换光标 */
    private final java.util.List<String> switchable;
    private int fusedCursor;
    /** 本次会话经万能终端打开（WUT 切换按钮只在此时显示，2026-09-12 用户定稿） */
    private final boolean viaWut;
    /** 打开本界面的那台无线通用终端在背包里的槽位（经 WUT 打开才有；-1 = 无）——切换按钮的
     *  tooltip 与终端选择小窗都取<b>同一台</b> WUT（对齐 ae2wtlib 用菜单宿主堆；
     *  新版列出已装终端、旧版算下一/上一个终端名） */
    private final int wutSlot;
    /** 无线通用终端的终端选择小窗（切换按钮打开；屏幕层输入让位与 ESC 关闭的依据） */
    private final WutSelectPanel wutSelectPanel = new WutSelectPanel();
    /** 界面设置弹窗（标题行齿轮按钮打开；屏幕层输入让位与 ESC 关闭的依据） */
    private final UiSettingsPanel uiSettingsPanel = new UiSettingsPanel(this);
    /** 界面设置变化后的重建待办：弹窗关闭发生在 owo 事件派发里，重建推迟到下一帧 render */
    private boolean uiRebuildPending;

    /** 分块累积中的样板（全序列下标 → 定义；收到末块重建） */
    private final Map<Integer, PatternDef> pendingDefs = new TreeMap<>();
    /** 分块累积中的连线（只随末块到达） */
    private final List<PatternLink> pendingLinks = new ArrayList<>();

    /** 最近一份完整清单（全序列）+ 连线：搜索过滤是纯视图层，文本变化即时重筛 */
    private List<PatternDef> lastDefs = List.of();
    private List<PatternLink> lastLinks = List.of();
    /** 搜索词（小写；空 = 不过滤） */
    private String searchQuery = "";
    /** 物品 id → 小写显示名（搜索匹配缓存，跨轮询复用） */
    private final Map<String, String> nameCache = new LinkedHashMap<>();
    /** 搜索框（标题行右侧；空 = 未构建） */
    @Nullable
    private io.wispforest.owo.ui.component.TextBoxComponent searchBox;

    /** 模组 id → 分组框标题/图标（rebuild 时解析一次；paintGroupHeader 消费） */
    private final Map<String, GroupDisplay> modDisplays = new LinkedHashMap<>();
    /** 类型 id → 本地化类型名（节点 tooltip 用，懒解析缓存） */
    private final Map<String, String> typeTitles = new LinkedHashMap<>();

    /** 是否已收到第一份清单（首次居中定位；之后轮询刷新<b>携带视口</b>，不再拉回中心） */
    private boolean firstData = true;
    /** 上次轮询时刻（毫秒）：AbstractContainerScreen.tick 是 final，改在 render 里按时间轮询 */
    private long lastPollMs;
    /** 轮询间隔（毫秒）：2s——网络样板增删后最迟 2 秒反映到总览（用户定稿）；
     *  内容未变化时服务端签名比对直接跳过，轮询本身只是一个小 C2S 包 */
    private static final long POLL_INTERVAL_MS = 2000;

    // ---------- 样板总览的树样式：两套主题通用的几项是本屏自有色；随主题变的（悬停高亮/
    // 状态色/文字）不在这里，建树时从 UiStyle 现取（见 graphStyle） ----------
    /** 树线（蓝灰——总览重在陈列，比合成树的流程线更淡） */
    private static final int GRAPH_LINE = 0xFF6B7686;
    /** 状态色底的 alpha（总览节点比合成树略实一档） */
    private static final int GRAPH_STATUS_ALPHA = 0x40000000;
    /** 节点选中描边（紫）与函数定义框（品红） */
    private static final int GRAPH_SELECTED_TINT = 0xFF9F6BFF;
    private static final int GRAPH_FUNCTION_BOX = 0xFFE058C8;
    /** 机器行内选项每行图标数 */
    private static final int GRAPH_OPTION_WRAP = 3;

    /** WUT 切换悬浮按钮（仅 WUT 会话非空，画布左上角；画布点击路由让位守卫用） */
    @Nullable
    private io.wispforest.owo.ui.core.Component wutBtnRef;

    @Nullable
    private CanvasComponent canvas;
    @Nullable
    private TreeGraph<PatternNode> tree;

    /** 从 S2C 打开载荷构造：记录部件位置/可切换终端清单/WUT 会话标记 */
    public PatternManageScreen(OpenPatternManager payload) {
        super(new SmartTreeDummyMenu(), Minecraft.getInstance().player.getInventory(),
                Component.translatable("gui.ae2intelligence.pattern_manager"));
        this.anchor = payload.anchor();
        io.github.madoka520.ae2intelligence.client.gui.TerminalBackButtonHook.noteSelfScreen(
                io.github.madoka520.ae2intelligence.client.gui.TerminalBackButtonHook.SelfScreen.MANAGER);
        this.switchable = payload.switchable();
        this.viaWut = payload.viaWut();
        this.wutSlot = payload.wutSlot();
    }

    /** S2C 打开载荷的客户端入口 */
    public static void open(OpenPatternManager payload) {
        Minecraft.getInstance().setScreen(new PatternManageScreen(payload));
    }

    /** S2C 样板清单分块到达：按下标累积到末块重建 */
    public static void onPatternGraph(PatternGraph payload) {
        if (Minecraft.getInstance().screen instanceof PatternManageScreen screen) {
            screen.acceptPayload(payload);
        }
    }

    /** owo 布局适配器：纵向流根容器 */
    @Override
    protected OwoUIAdapter<FlowLayout> createAdapter() {
        return OwoUIAdapter.create(this, Containers::verticalFlow);
    }

    /** 组装界面：面板 / 三段式标题行（标题+居中搜索+按钮组，全定宽布局）/ 画布 / 网络物品栏 */
    @Override
    protected void build(FlowLayout root) {
        int guiHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        int guiWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        int contentW = Math.max(240, (int) (guiWidth * 0.55));

        root.horizontalAlignment(HorizontalAlignment.CENTER);
        root.verticalAlignment(VerticalAlignment.CENTER);

        // 与编码终端同款面板：同尺寸/底色描边/标题样式；高度扣掉查看器底部预留
        //（EMI 搜索条避让，见 ScreenWidgets.viewerBottomReserve——JEI/无查看器不预留）
        int panelH = Math.max(200, guiHeight - 4 - ScreenWidgets.viewerBottomReserve());
        // 面板经 UI 门面构造（主题底/描边/全息动效/间距收口在组件），内容在 buildBody
        FlowLayout panel = io.github.madoka520.ae2intelligence.client.ui.UI.Panel(
                contentW + 12, panelH, Insets.of(8),
                body -> this.buildBody(body, contentW, panelH));
        root.child(panel);

        PacketDistributor.sendToServer(
                new RequestPatternList(this.anchor, false));
    }

    /** 面板内容（UI.Panel 的 slot）：标题行（三段式）→ 样板总览画布（WUT 悬浮件）
     *  （contentW/panelH 是 build() 的局部量，经 lambda 传入） */
    private void buildBody(FlowLayout panel, int contentW, int panelH) {

        // 标题行（三段式）：标题占左 + 搜索框<b>相对整个面板水平居中</b>（2026-09-12
        // 用户定稿；起点 = (innerW-搜索宽)/2，标题定宽占其左）+ 按钮组贴行右缘——
        // 搜索框与按钮组之间的余量用<b>定宽</b>空容器占位（fill 弹簧勿用，
        // ScreenWidgets.spacer 实测教训；全定宽确定性布局）。切换按钮图标 = 下一个
        // 切换目标的终端物品（清单恒含内置原版终端，按钮常驻）；缓存按钮 = 空白样板
        int innerW = contentW - 4;
        int searchW = 110;   // 搜索框本体，外层裁剪容器 +2（EditBox 边框各溢出 1px）
        int searchClipW = searchW + 2;
        int buttonCount = (this.switchable.isEmpty() ? 0 : 1) + 2;   // 切换(可选) + 缓存 + 界面设置
        int labelW = (innerW - searchClipW) / 2 - 4;
        // 搜索框右缘到按钮组左缘之间的定宽占位（children = 标题+搜索+占位+按钮组，
        // 相邻 gap 4；极端小窗余量为负时从标题定宽里扣，不让行溢出面板）
        int spacerW = innerW - labelW - searchClipW
                - buttonCount * ItemSlot.SIZE - (2 + buttonCount) * 4;
        if (spacerW < 0) {
            labelW = Math.max(24, labelW + spacerW);
            spacerW = 0;
        }
        var titleRow = Containers.horizontalFlow(Sizing.fixed(innerW), Sizing.fixed(18));
        titleRow.gap(4);
        titleRow.verticalAlignment(VerticalAlignment.CENTER);
        titleRow.child(Components.label(this.title.copy().withStyle(ChatFormatting.LIGHT_PURPLE))
                .color(Color.ofRgb(UiStyle.flux()))
                .horizontalSizing(Sizing.fixed(labelW)));
        // 搜索框：树屏同款做法（边框溢出的裁剪容器治法在 ScreenWidgets.searchBox/clipSearch），
        // 文本变化即时重筛（纯客户端）
        this.searchBox = ScreenWidgets.searchBox(searchW, this::onSearchChanged);
        titleRow.child(ScreenWidgets.clipSearch(this.searchBox, searchClipW));
        // 居中搜索框与右缘按钮组之间的定宽占位（无内容无事件，纯撑开）
        titleRow.child(Containers.horizontalFlow(Sizing.fixed(spacerW), Sizing.fixed(18)));
        if (!this.switchable.isEmpty()) {
            // 轮换切换：图标与发包目标都是"下一个"终端（多终端连点逐个轮过去）
            String next = this.switchable.get(this.fusedCursor % this.switchable.size());
            var nextEntry = FusableTerminals.byId(next);
            var switchTips = new ArrayList<Component>();
            switchTips.add(Component.translatable("gui.ae2intelligence.switch_terminal")
                    .withStyle(ChatFormatting.YELLOW));
            for (String id : this.switchable) {
                var entry = FusableTerminals.byId(id);
                switchTips.add(Component.literal("· " + (entry != null
                        ? entry.title().getString() : id)).withStyle(ChatFormatting.GRAY));
            }
            var switchButton = new ItemSlot(nextEntry == null ? ItemStack.EMPTY : nextEntry.icon(),
                    UiStyle.hub())
                    .onLeftClick(() -> {
                        this.fusedCursor++;
                        PacketDistributor.sendToServer(new SwitchPatternTerminal(
                                this.anchor, next));
                    });
            switchButton.tooltip(switchTips);
            titleRow.child(switchButton);
        }
        var cacheButton = new ItemSlot(new ItemStack(BuiltInRegistries.ITEM.get(
                ResourceLocation.parse("ae2:blank_pattern"))), UiStyle.pattern())
                .onLeftClick(() -> PacketDistributor.sendToServer(
                        new OpenPatternCache(this.anchor)));
        cacheButton.tooltip(List.of(
                Component.translatable("gui.ae2intelligence.pattern_cache")
                        .withStyle(ChatFormatting.YELLOW),
                Component.translatable("gui.ae2intelligence.pattern_cache.hint")
                        .withStyle(ChatFormatting.GRAY)));
        titleRow.child(cacheButton);
        // 界面设置（菱形物品框 / 白色仿 AE 风格背景）：再点齿轮 = 关弹窗
        titleRow.child(ScreenWidgets.settingsButton(() -> {
            if (this.uiSettingsPanel.isOpen()) {
                this.uiSettingsPanel.close();
            } else {
                this.uiSettingsPanel.open();
            }
        }));
        panel.child(titleRow);

        this.canvas = new CanvasComponent(contentW + 2, Math.max(36, panelH - 40));
        this.tree = new TreeGraph<>(this.canvas, new Presenter(), graphStyle());
        // 定义组常显（2026-09-20 用户定稿）：管理界面的职责是陈列全部样板——
        // 函数定义组不做"点击引用才出现"的惰性揭示（那是树屏聚焦语义），
        // 引用节点左键跳转定义框仍然可用
        this.tree.setBoxedAlwaysVisible(true);
        // 终端选择小窗 / 界面设置弹窗打开时阻断画布悬停（防止弹层底下的样板节点响应悬停高亮）
        this.tree.setHoverBlock(() -> this.wutSelectPanel.isOpen() || this.uiSettingsPanel.isOpen()
                ? new net.minecraft.client.renderer.Rect2i(0, 0, this.width, this.height) : null);
        this.tree.setListener(new TreeGraph.Listener<>() {
            @Override
            public boolean onNodeLeftClick(PatternNode data, @Nullable TreeGraph.NodeOption option, boolean shift) {
                if (data.isReference()) {
                    // 引用节点左键 = 视口跳转到定义框（树屏 fn="r" 同语义；立即直达
                    // 不吃双击窗口——跳转不是编辑动作）。目标 nodeId = 本身份 + "d"
                    PatternManageScreen.this.tree.focusDefinition(
                            "pattern:" + data.def().outputItemId() + "/" + data.def().typeId()
                                    + "#" + data.ordinal() + "d");
                }
                return false;   // 普通节点左键不动作（单击若动作须经 400ms 双击窗口挂起
                // ——取出延迟的来源，2026-09-12 用户实锤"还是需要花点时间"；取出移到右键立即送达）
            }

            @Override
            public void onNodeRightClick(PatternNode data) {
                if (data.isReference()) {
                    return;   // 引用节点无实体操作（取出/编辑在定义框做）
                }
                // 右键 = 取出该条样板（供应器移除 → 入背包）：右键不参与双击判定，
                // 按下立即送达——延迟只剩网络往返，与双击编辑天然不冲突
                PacketDistributor.sendToServer(new TakePattern(
                        PatternManageScreen.this.anchor,
                        data.def(), data.index()));
            }

            @Override
            public void onNodeMiddleClick(PatternNode data, @Nullable TreeGraph.NodeOption option) {
            }

            @Override
            public boolean onNodeDoubleClick(PatternNode data) {
                // 双击 = 编辑该条已有样板：带上节点清单定义 + 全序列下标，
                // 服务端重扫按下标/内容匹配真实样板堆后载入编码终端（详见部件 javadoc）
                PacketDistributor.sendToServer(new EditExistingPattern(
                        PatternManageScreen.this.anchor,
                        data.def(), data.index()));
                return true;
            }
        });
        // 画布外包一层（承载悬浮按钮）；WUT 切换按钮仅经 WUT 打开的会话显示，悬浮在
        // 画布左上角——与树屏"收"按钮同列同侧（2026-09-12 用户定稿"和别的无线终端的
        // 按钮一样放左边"；早前误读截图放过右侧，已否决）；外包 tooltip 容器
        // （画布悬浮位 ItemSlot 自带 tooltip 不显示，实锤教训）
        var treeArea = Containers.horizontalFlow(
                Sizing.fixed(contentW + 2), Sizing.fixed(Math.max(36, panelH - 40)));
        treeArea.child(this.canvas);
        if (this.viaWut) {
            var wutHolder = Containers.horizontalFlow(Sizing.fixed(18), Sizing.fixed(18));
            // 点击行为按 ae2wtlib 版本分流（2026-12-14）：新版打开终端选择小窗、旧版循环切换
            wutHolder.child(WutCycleUi.button(this.wutSlot, true,
                    terminals -> this.wutSelectPanel.open(
                            this.uiAdapter.rootComponent, this.wutBtnRef, terminals, true)));
            wutHolder.positioning(Positioning.absolute(2, 2));
            wutHolder.tooltip(WutCycleUi.floatingTooltip(this.wutSlot));
            treeArea.child(wutHolder);
            this.wutBtnRef = wutHolder;
        }
        panel.child(treeArea);
    }

    /** 活性刷新：界面开着时每 {@link #POLL_INTERVAL_MS} 轮询一次——网络里增删/修改样板后
     *  总览自动更新（服务端按清单签名比对，内容未变化不重发，无带宽浪费）。
     *  AbstractContainerScreen#tick 是 final，挂在 render 的时间检查里（tick 语义，帧率无关） */
    private void pollIfDue() {
        long now = System.currentTimeMillis();
        if (now - this.lastPollMs < POLL_INTERVAL_MS) {
            return;
        }
        this.lastPollMs = now;
        PacketDistributor.sendToServer(
                new RequestPatternList(this.anchor, true));
    }

    /** 界面面板边界（EMI 面板避让/侧栏定位用；树屏同款实现） */
    public net.minecraft.client.renderer.Rect2i getGuiBounds() {
        return ScreenWidgets.guiBounds(this.uiAdapter);
    }

    /** 组装样板总览的树样式：每次建树现取（配色主题可切换，NEVER 缓存成 static final） */
    private static TreeGraph.Style graphStyle() {
        return new TreeGraph.Style(GRAPH_LINE, UiStyle.patternHoverTint(), GRAPH_STATUS_ALPHA,
                GRAPH_SELECTED_TINT, GRAPH_FUNCTION_BOX, UiStyle.hub(), GRAPH_OPTION_WRAP,
                UiStyle.multiRecipeMark(), UiStyle.text());
    }

    /** UI 根容器（设置弹窗挂/卸 overlay 用） */
    @Override
    public FlowLayout uiRoot() {
        return this.uiAdapter.rootComponent;
    }

    /** 界面设置变化（UiSettingsPanel 关闭时调用）：挂起重建，下一帧 render 开头执行 */
    @Override
    public void requestUiRebuild() {
        this.uiRebuildPending = true;
    }

    /** 界面设置变化后的整体重建（颜色是 build 时定进组件的，重建才换肤）：置空适配器
     *  让 init 重跑 build；搜索词保留，清单数据在 lastDefs 直接重画（不等轮询回包） */
    private void rebuildUi() {
        String search = this.searchBox != null ? this.searchBox.getValue() : "";
        this.wutSelectPanel.close();
        this.uiAdapter = null;
        super.resize(this.minecraft, this.width, this.height);
        if (this.searchBox != null && !search.isEmpty()) {
            this.searchBox.text(search);
        }
        this.rebuildFromStore();
    }

    // ---------- 渲染帧与输入路由（树视口：拖拽/缩放/悬停） ----------

    @Override
    public void render(net.minecraft.client.gui.GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        if (this.uiRebuildPending) {
            this.uiRebuildPending = false;
            this.rebuildUi();
        }
        this.pollIfDue();
        guiGraphics.fillGradient(0, 0, this.width, this.height, UiStyle.screenBgTop(), UiStyle.screenBgBottom());
        // 面板棋盘格鼠标点亮特效：坐标每帧喂入装饰层（树屏同款）
        HoloPanelDecor.mouse(mouseX, mouseY);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
    }

    /** 窗口缩放时关掉终端选择小窗（锚点绝对坐标随按钮位置变化，防残留在旧坐标） */
    @Override
    public void resize(Minecraft minecraft, int width, int height) {
        this.wutSelectPanel.close();
        // 设置弹窗开着时窗口变了：同样先摘掉；它挂起的重建由本次 resize 一并完成
        this.uiSettingsPanel.close();
        this.uiRebuildPending = false;
        super.resize(minecraft, width, height);
    }

    /** 关掉原版容器标签：面板内已有自己的标题行 */
    @Override
    protected void renderLabels(net.minecraft.client.gui.GuiGraphics guiGraphics, int mouseX, int mouseY) {
        // 关掉原版容器标签（标题/物品栏）：面板内已有自己的标题行
    }

    /** 按键：终端选择小窗打开时 ESC 只关小窗；E 在非输入焦点时关界面（树屏同款） */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // 小窗打开时 ESC 只关小窗（在屏幕层消费，避免 overlay 自移除导致状态失真）
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && this.wutSelectPanel.isOpen()) {
            this.wutSelectPanel.close();
            return true;
        }
        // 界面设置弹窗同理
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && this.uiSettingsPanel.isOpen()) {
            this.uiSettingsPanel.close();
            return true;
        }
        // 搜索框输入中 E 不关界面（树屏同款守卫）：E 走原版物品栏键会直接关屏
        if (ScreenWidgets.eKeyClose(this, keyCode)) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** 画布点击让位守卫：WUT 按钮区域不透传画布，其余先问画布再交超类；
     *  画布消费的点击手动清 owo 焦点（事件走屏幕层直路由绕过了 super 的
     *  updateClickFocus，不主动清的话搜索框会一直保持焦点吸走键盘输入）；
     *  终端选择小窗 / 界面设置弹窗打开时画布不收点击（交给 owo 弹层） */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!this.wutSelectPanel.isOpen() && !this.uiSettingsPanel.isOpen()
                && (this.wutBtnRef == null || !this.wutBtnRef.isInBoundingBox(mouseX, mouseY))) {
            if (this.canvas != null && this.canvas.mouseClicked(mouseX, mouseY, button)) {
                // BaseOwoHandledScreen 没有 focusHandler() 访问器，经根组件取共享
                // FocusHandler（Component 接口的公开方法）
                this.uiAdapter.rootComponent.focusHandler().focus(null,
                        io.wispforest.owo.ui.core.Component.FocusSource.MOUSE_CLICK);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** 画布拖拽优先（平移树图） */
    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.canvas != null && this.canvas.mouseDragged(mouseX, mouseY)) {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    /** 释放画布拖拽 */
    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (this.canvas != null) {
            this.canvas.mouseReleased();
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /** 滚轮优先缩放画布（终端选择小窗 / 界面设置弹窗打开时不缩） */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!this.wutSelectPanel.isOpen() && !this.uiSettingsPanel.isOpen()
                && this.canvas != null && this.canvas.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // ---------- 视图构建（样板清单 + 连线 → 分类型树，纯客户端） ----------

    /** 分块接收：末块触发重建 */
    private void acceptPayload(PatternGraph payload) {
        for (int i = 0; i < payload.defs().size(); i++) {
            this.pendingDefs.put(payload.offset() + i, payload.defs().get(i));
        }
        if (!payload.last()) {
            return;
        }
        this.pendingLinks.addAll(payload.links());
        this.lastDefs = new ArrayList<>(this.pendingDefs.values());
        this.lastLinks = new ArrayList<>(this.pendingLinks);
        this.pendingDefs.clear();
        this.pendingLinks.clear();
        this.rebuildFromStore();
    }

    /** 按当前搜索词重筛重建（轮询刷新与文本变化共用入口）：过滤是<b>纯视图层</b>——
     *  defs 恒为全序列（样板下标/节点身份键不变，编辑/取出载荷与补位动画不受影响），
     *  连线只保留两端都可见的；空词 = 全量 */
    private void rebuildFromStore() {
        if (this.tree == null) {
            return;
        }
        Set<Integer> visible = null;
        List<PatternLink> links = this.lastLinks;
        if (!this.searchQuery.isEmpty()) {
            visible = new LinkedHashSet<>();
            for (int i = 0; i < this.lastDefs.size(); i++) {
                if (this.matchesQuery(this.lastDefs.get(i))) {
                    visible.add(i);
                }
            }
            Set<Integer> vis = visible;
            links = links.stream()
                    .filter(l -> vis.contains(l.from()) && vis.contains(l.to()))
                    .toList();
        }
        this.rebuild(this.lastDefs, links, visible);
    }

    /** 搜索框文本变化：小写归一 → 重筛 → 结果拉回视野中心（搜索的目的是"找到"，视口留在别处没有意义） */
    private void onSearchChanged(String query) {
        this.searchQuery = query == null ? "" : query.toLowerCase();
        this.rebuildFromStore();
        if (this.tree != null) {
            this.tree.requestCenterRoot();
        }
    }

    /** 样板是否命中搜索词：产物或任一输入的显示名/物品 id（不区分大小写） */
    private boolean matchesQuery(PatternDef def) {
        if (this.nameOf(def.outputItemId()).contains(this.searchQuery)) {
            return true;
        }
        for (String id : def.inputs()) {
            if (this.nameOf(id).contains(this.searchQuery)) {
                return true;
            }
        }
        return false;
    }

    /** 物品 id → "显示名 + 原始 id"的小写串（匹配缓存；查不到注册表回落 id 本身） */
    private String nameOf(String itemId) {
        return this.nameCache.computeIfAbsent(itemId, id -> {
            var loc = ResourceLocation.tryParse(id);
            var item = loc != null ? BuiltInRegistries.ITEM.get(loc) : Items.AIR;
            String name = item != Items.AIR ? new ItemStack(item).getHoverName().getString() : id;
            return (name + " " + id).toLowerCase();
        });
    }

    /** 样板清单 + 连线 → 深度序列：按产物模组分组（框），组内"未被引用的样板"为根、
     *  连线挂子链（同模组才连，服务端已过滤）；全被引用时退取首个防丢显示。
     *  {@code visible} = 搜索命中的全序列下标集合（null = 不过滤）——defs/ordinals 恒为
     *  全序列（身份稳定），只在此处跳过不可见的下标 */
    private void rebuild(List<PatternDef> defs, List<PatternLink> links, @Nullable Set<Integer> visible) {
        if (this.tree == null) {
            return;
        }
        Map<String, List<Integer>> byMod = new TreeMap<>();
        for (int i = 0; i < defs.size(); i++) {
            if (visible != null && !visible.contains(i)) {
                continue;
            }
            var loc = ResourceLocation.tryParse(defs.get(i).outputItemId());
            byMod.computeIfAbsent(loc != null ? loc.getNamespace() : "unknown", k -> new ArrayList<>()).add(i);
        }
        Map<Integer, List<Integer>> childrenOf = new LinkedHashMap<>();
        Set<Integer> referenced = new LinkedHashSet<>();
        for (var link : links) {
            childrenOf.computeIfAbsent(link.from(), k -> new ArrayList<>()).add(link.to());
            referenced.add(link.to());
        }
        // 分组框标题/图标解析：图标优先取模组的创造物品栏图标（创造物品栏里的"模组图标"
        // 就是它——模组注册物品栏时指定的代表物品堆，渲染清晰且与框内物品同观感）；
        // 无自建物品栏的模组回退 logo；原版固定草方块；两者皆无回退名字文字
        this.modDisplays.clear();
        for (var modId : byMod.keySet()) {
            // 标题优先 = 物品栏显示名（原版 itemGroup.<ns>.<path> 翻译键，AE2 等模组自带
            // 中英语言文件，悬停/文字随客户端语言）；无自建栏回退 mods.toml 显示名（仅英文）
            Component title = Component.literal(ModList.get().getModContainerById(modId)
                    .map(c -> c.getModInfo().getDisplayName()).orElse(modId));
            ItemStack icon;
            if ("minecraft".equals(modId)) {
                icon = new ItemStack(Items.GRASS_BLOCK);
            } else {
                var tab = primaryCreativeTab(modId);
                if (tab != null) {
                    icon = tab.getIconItem();
                    title = tab.getDisplayName();
                } else {
                    icon = ItemStack.EMPTY;
                }
            }
            ModLogos.Logo logo = icon.isEmpty() ? ModLogos.of(modId) : null;
            this.modDisplays.put(modId, new GroupDisplay(title, logo, icon));
        }
        // 同内容样板的区分序号（nodeId 用，见 PatternNode）：全序列顺序计数
        var ordinals = new int[defs.size()];
        {
            var seen = new HashMap<String, Integer>();
            for (int i = 0; i < defs.size(); i++) {
                var def = defs.get(i);
                String key = def.outputItemId() + "|" + def.typeId() + "|" + def.outputAmount()
                        + "|" + String.join(",", def.inputs());
                ordinals[i] = seen.merge(key, 1, Integer::sum) - 1;
            }
        }
        // 函数折叠（S-42 同语义，2026-09-19 补）：DAG 展开成树时同一条样板会作为
        // 多条链的输入重复出现——先数出现次数，多次出现的样板在原地全部换成引用节点
        //（品红、左键跳转），它的模组组内额外挂一条独立定义根（定义框 + 完整输入链）
        var occurrence = new int[defs.size()];
        for (var entry : byMod.entrySet()) {
            var roots = rootsOf(entry.getValue(), referenced);
            for (int root : roots) {
                countChain(root, childrenOf, occurrence, new LinkedHashSet<>());
            }
        }
        var seeds = new ArrayList<TreeGraph.Seed<PatternNode>>();
        for (var entry : byMod.entrySet()) {
            for (int root : rootsOf(entry.getValue(), referenced)) {
                appendChain(seeds, root, defs, ordinals, childrenOf, occurrence, new LinkedHashSet<>(), 0);
            }
            // 多次出现的样板：定义根挂在本模组组内（引用出现在消费链的位置，跨组也成立）
            for (int idx : entry.getValue()) {
                if (occurrence[idx] > 1) {
                    appendChain(seeds, idx, defs, ordinals, childrenOf, occurrence, new LinkedHashSet<>(), 0, true);
                }
            }
        }
        this.tree.setData(seeds);
        // 首次数据 = 居中定位；轮询刷新 = 携带视口（不把用户拉回中心，与合成树 S-30 同思想）
        if (this.firstData) {
            this.firstData = false;
            this.tree.requestCenterRoot();
        }
    }

    /** 模组的创造物品栏：命名空间匹配的栏里<b>注册序号最小</b>（=创造物品栏界面顺序的
     *  首个，如 AE2 的 main 而非 facades）。注意不能用 Registry.entrySet 迭代取"首个"——
     *  底层是 HashMap，迭代序是哈希序不是注册序（AE2 取到 facades 的根因）。
     *  无自建物品栏的模组返回 null（走 logo/文字回退） */
    @Nullable
    private static net.minecraft.world.item.CreativeModeTab primaryCreativeTab(String modId) {
        var registry = BuiltInRegistries.CREATIVE_MODE_TAB;
        net.minecraft.world.item.CreativeModeTab best = null;
        int bestId = Integer.MAX_VALUE;
        for (var tab : registry) {
            if (registry.getKey(tab).getNamespace().equals(modId)) {
                int id = registry.getId(tab);
                if (id < bestId) {
                    bestId = id;
                    best = tab;
                }
            }
        }
        return best;
    }

    /** 组内根集合：未被引用（非任何样板的输入）的样板为根；组内全被引用（环）退取首个 */
    private static List<Integer> rootsOf(List<Integer> groupIdx, Set<Integer> referenced) {
        var roots = new ArrayList<Integer>();
        for (int idx : groupIdx) {
            if (!referenced.contains(idx)) {
                roots.add(idx);
            }
        }
        if (roots.isEmpty() && !groupIdx.isEmpty()) {
            roots.add(groupIdx.get(0));
        }
        return roots;
    }

    /** 计数遍历（与 appendChain 同路径语义）：同一条祖先路径上出现过的样板直接停（保险） */
    private static void countChain(int idx, Map<Integer, List<Integer>> childrenOf,
                                   int[] occurrence, Set<Integer> path) {
        occurrence[idx]++;
        if (path.contains(idx)) {
            return;
        }
        path.add(idx);
        for (int child : childrenOf.getOrDefault(idx, List.of())) {
            countChain(child, childrenOf, occurrence, path);
        }
        path.remove(idx);
    }

    /**
     * 递归挂链：多次出现的样板（occurrence > 1）在原地全部是引用节点（无子树），
     * 定义根（definitionRoot = true 的那次调用，挂在本模组组内）带完整输入链。
     * 同一条祖先路径上出现过的样板直接停（保险，正常是 DAG）
     */
    private void appendChain(List<TreeGraph.Seed<PatternNode>> seeds, int idx,
                             List<PatternDef> defs, int[] ordinals,
                             Map<Integer, List<Integer>> childrenOf, int[] occurrence,
                             Set<Integer> path, int depth) {
        this.appendChain(seeds, idx, defs, ordinals, childrenOf, occurrence, path, depth, false);
    }

    private void appendChain(List<TreeGraph.Seed<PatternNode>> seeds, int idx,
                             List<PatternDef> defs, int[] ordinals,
                             Map<Integer, List<Integer>> childrenOf, int[] occurrence,
                             Set<Integer> path, int depth, boolean definitionRoot) {
        boolean multi = occurrence[idx] > 1;
        // 多次出现的样板：定义根带 "d"（boxed 定义框），其余出现位置一律引用（"r"，无子树）
        String fn = multi ? (definitionRoot ? "d" : "r") : "";
        seeds.add(new TreeGraph.Seed<>(depth, PatternNode.of(defs.get(idx), idx, ordinals[idx], fn)));
        if (multi && !definitionRoot) {
            return;   // 引用节点无子树——子树只在定义框里展开一次
        }
        if (path.contains(idx)) {
            return;
        }
        path.add(idx);
        for (int child : childrenOf.getOrDefault(idx, List.of())) {
            appendChain(seeds, child, defs, ordinals, childrenOf, occurrence, path, depth + 1);
        }
        path.remove(idx);
    }

    /** 类型显示名（tooltip 用）：查看器分类标题 → "自定义样板"/类型路径兜底；懒解析缓存 */
    private String typeTitle(String typeId) {
        return this.typeTitles.computeIfAbsent(typeId, id -> {
            var display = RecipeBrowsers.byRecipe(null, id);
            if (display != null) {
                return display.title();
            }
            if ("ae2intelligence:custom".equals(id)) {
                return Component.translatable("gui.ae2intelligence.pattern_type.custom").getString();
            }
            var loc = ResourceLocation.tryParse(id);
            return loc != null ? loc.getPath() : id;
        });
    }

    /** 分组框显示（标题[物品栏显示名=随语言本地化] + logo/图标，两者皆空 = 只画名字文字） */
    private record GroupDisplay(Component title, @Nullable ModLogos.Logo logo, ItemStack icon) {
    }

    // ---------- 视图模型与呈现 ----------

    /** 树节点：一条样板（图标 = 产物物品）+ 所属模组（组键）+ 完整清单定义
     *  （类型/产物×数量/输入，tooltip 与双击编辑载荷共用）。index = 清单全序列下标
     *  （服务端匹配用，增删会移位）；ordinal = 同内容样板的区分序号（nodeId 用，
     *  增删只影响同组后续，身份基本稳定——重建布局动画依赖它接续旧位置） */
    record PatternNode(ItemStack icon, int index, String modId, PatternDef def, int ordinal, String fn) {

        static PatternNode of(PatternDef def, int index, int ordinal) {
            return of(def, index, ordinal, "");
        }

        /** fn = 函数折叠标记（S-42 同语义，2026-09-19 补）："" 普通节点 / "r" 引用
         *  （多位置出现之一的替身，左键跳转定义，品红）/ "d" 定义（独立定义框根） */
        static PatternNode of(PatternDef def, int index, int ordinal, String fn) {
            var id = ResourceLocation.tryParse(def.outputItemId());
            var item = id != null ? BuiltInRegistries.ITEM.get(id) : Items.AIR;
            return new PatternNode(new ItemStack(item), index,
                    id != null ? id.getNamespace() : "unknown", def, ordinal, fn);
        }

        /** 引用/定义标记（树屏的 fn 列同语义；普通节点空串） */
        boolean isReference() {
            return "r".equals(this.fn);
        }
    }

    /** 极简呈现器：样板 = 绿色图标节点（网络已有样板的语义色）；类型分组框顶题 = 机器图标 + 类型名 */
    private final class Presenter implements TreeGraph.Presenter<PatternNode> {

        @Override
        public ItemStack icon(PatternNode data) {
            return data.icon();
        }

        @Override
        public String text(PatternNode data) {
            return "";
        }

        @Override
        public boolean customPaint(PatternNode data) {
            return false;
        }

        @Override
        public void paint(OwoUIDrawContext context, PatternNode data, int sx, int sy, int size, float zoom) {
        }

        @Override
        public int badge(PatternNode data) {
            return 0;
        }

        @Override
        public int color(PatternNode data) {
            return data.isReference() ? UiStyle.function() : UiStyle.pattern();
        }

        @Override
        public List<TreeGraph.NodeOption> options(PatternNode data) {
            return List.of();
        }

        @Nullable
        @Override
        public Object branchGroup(PatternNode data) {
            return null;
        }

        @Override
        public String groupTitle(PatternNode data) {
            return data.modId();
        }

        /** 函数折叠（S-42 同语义）：fn="d" 的节点子树画进独立定义框 */
        @Override
        public boolean boxed(PatternNode data) {
            return "d".equals(data.fn());
        }

        /** 组块框顶题自绘：物品图标（模组创造物品栏图标，原版=草方块）→ logo → 名字文字 三级回退 */
        @Override
        public boolean paintGroupHeader(OwoUIDrawContext context, String group, int x, int y,
                                        int height, float zoom) {
            GroupDisplay display = PatternManageScreen.this.modDisplays.get(group);
            if (display == null) {
                return false;
            }
            if (!display.icon().isEmpty()) {
                int ih = Math.min(height, Math.max(8, Math.round(16 * zoom)));
                var pose = context.pose();
                pose.pushPose();
                pose.translate(x, y + (height - ih) / 2.0f, 0);
                float s = ih / 16.0f;
                pose.scale(s, s, 1);
                context.renderItem(display.icon(), 0, 0);
                pose.popPose();
                return true;
            }
            ModLogos.Logo logo = display.logo();
            if (logo != null) {
                int h = Math.max(1, height);
                int w = Math.max(1, (int) Math.round(h * (logo.width() / (double) logo.height())));
                context.blit(logo.texture(), x, y + Math.max(0, (height - h) / 2), w, h,
                        0, 0, logo.width(), logo.height(), logo.width(), logo.height());
                return true;
            }
            float scale = Math.max(0.6f, zoom);
            context.drawText(display.title(),
                    x + 2, y + (height - 9 * scale) / 2.0f, scale, UiStyle.hub());
            return true;
        }

        /** 框顶悬停：显示模组名（物品栏显示名，随客户端语言；logo 无文字说明时的补充） */
        @Override
        public List<Component> groupTooltip(String group) {
            GroupDisplay display = PatternManageScreen.this.modDisplays.get(group);
            return display == null
                    ? List.of()
                    : List.of(display.title().copy().withStyle(ChatFormatting.YELLOW));
        }

        @Override
        public List<Component> tooltip(PatternNode data, @Nullable TreeGraph.NodeOption hoveredOption) {
            var lines = new ArrayList<Component>();
            if (data.isReference()) {
                // 引用节点：名称 + 跳转提示（树屏 FUNCTION 同款文案键）
                lines.add(data.icon().getHoverName());
                lines.add(Component.translatable("tooltip.ae2intelligence.tree.function")
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
                lines.add(Component.translatable("tooltip.ae2intelligence.tree.jump_definition")
                        .withStyle(ChatFormatting.GRAY));
                return lines;
            }
            lines.add(data.icon().getHoverName());
            lines.add(Component.translatable("tooltip.ae2intelligence.pattern.type",
                            PatternManageScreen.this.typeTitle(data.def().typeId()))
                    .withStyle(ChatFormatting.GRAY));
            if (!data.def().inputs().isEmpty()) {
                lines.add(Component.translatable("tooltip.ae2intelligence.pattern.inputs",
                                itemNames(data.def().inputs()))
                        .withStyle(ChatFormatting.GRAY));
            }
            lines.add(Component.translatable("tooltip.ae2intelligence.pattern.output", data.def().outputAmount())
                    .withStyle(ChatFormatting.GRAY));
            // 手势提示与实际行为同源（树界面 NodeTooltip 同款风格）：右键立即取出 / 双击就地编辑
            lines.add(Component.translatable("tooltip.ae2intelligence.pattern.take").withStyle(ChatFormatting.YELLOW));
            lines.add(Component.translatable("tooltip.ae2intelligence.pattern.edit").withStyle(ChatFormatting.GRAY));
            return lines;
        }

        @Override
        public boolean doubleClickCapable(PatternNode data) {
            // 引用节点不参与编辑（树屏 fn="r" 同语义）——要编辑跳到定义框再双击
            return !data.isReference();   // 节点 = 网络里真实存在的样板，条条可编辑
        }

        @Override
        public String nodeId(PatternNode data) {
            // 身份 = 产物+类型+同内容序号：清单增删只重排 index，内容身份不动——
            // 重建布局动画（TreeGraph 按 nodeId 接续旧位置）与双击身份都靠它稳定
            return "pattern:" + data.def().outputItemId() + "/" + data.def().typeId()
                    + "#" + data.ordinal() + data.fn();
        }
    }

    /** 物品 id 清单 → 本地化名（逗号分隔；查不到注册表就显示原始 id） */
    private static String itemNames(List<String> ids) {
        var names = new ArrayList<String>();
        for (String id : ids) {
            var loc = ResourceLocation.tryParse(id);
            var item = loc != null ? BuiltInRegistries.ITEM.get(loc) : Items.AIR;
            names.add(item != Items.AIR ? new ItemStack(item).getHoverName().getString() : id);
        }
        return String.join(", ", names);
    }

    /** 模组图标（mods.toml logoFile）懒加载缓存：渲染线程调用；读模组 jar 根资源 →
     *  NativeImage → DynamicTexture 注册（NeoForge ModListScreen 同款路径，尊重
     *  logoBlur 声明）。失败/未声明缓存为空，题条只画模组名文字 */
    private static final class ModLogos {

        record Logo(ResourceLocation texture, int width, int height) {
        }

        private static final Map<String, java.util.Optional<Logo>> CACHE =
                new java.util.concurrent.ConcurrentHashMap<>();

        @Nullable
        static Logo of(String modId) {
            if ("minecraft".equals(modId)) {
                return null;
            }
            return CACHE.computeIfAbsent(modId, id -> java.util.Optional.ofNullable(load(id))).orElse(null);
        }

        @Nullable
        private static Logo load(String modId) {
            try {
                var container = ModList.get().getModContainerById(modId).orElse(null);
                if (container == null) {
                    return null;
                }
                String logoFile = container.getModInfo().getLogoFile().orElse(null);
                if (logoFile == null || logoFile.isEmpty()) {
                    return null;
                }
                var pack = ResourcePackLoader.getPackFor(modId).orElse(null);
                if (pack == null) {
                    return null;
                }
                try (var resources = pack.openPrimary(new PackLocationInfo(
                        "mod/" + modId, Component.empty(), PackSource.BUILT_IN, java.util.Optional.empty()))) {
                    var supplier = resources.getRootResource(logoFile.split("[/\\\\]"));
                    if (supplier == null) {
                        return null;
                    }
                    NativeImage image = NativeImage.read(supplier.get());
                    var texture = new DynamicTexture(image) {
                        @Override
                        public void upload() {
                            this.bind();
                            NativeImage td = this.getPixels();
                            // 强制线性过滤：logo 源图普遍几百像素宽，缩进 ~16px 题条时
                            // 最近邻采样（默认 logoBlur=false）会出颗粒噪点——无视模组声明
                            td.upload(0, 0, 0, 0, 0, td.getWidth(), td.getHeight(),
                                    true, false, false, false);
                        }
                    };
                    ResourceLocation location = Minecraft.getInstance().getTextureManager()
                            .register("ae2intelligence_modlogo_" + modId, texture);
                    return new Logo(location, image.getWidth(), image.getHeight());
                }
            } catch (Exception ignored) {
                return null;
            }
        }
    }
}

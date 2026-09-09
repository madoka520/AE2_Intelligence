package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.gui.browser.TreeHarvest;
import io.github.madoka520.ae2intelligence.client.gui.tree.SmartNodeData;
import io.github.madoka520.ae2intelligence.client.gui.tree.SmartTreePresenter;
import io.github.madoka520.ae2intelligence.client.gui.tree.TreeEntries;
import io.github.madoka520.ae2intelligence.client.gui.widget.CanvasComponent;
import io.github.madoka520.ae2intelligence.client.gui.widget.TreeGraph;
import io.github.madoka520.ae2intelligence.crafting.TreeData;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import io.wispforest.owo.ui.base.BaseOwoHandledScreen;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 智能样板管理终端界面：<b>按模组分区的样板森林</b>，复用编码终端的完整树管线
 * （TreeEntries 组装 / SmartTreePresenter 呈现 / 树画布视口）——每个样板产物物品
 * 在其模组分区下是一棵真正的合成树（配方分支/机器行/函数折叠与编码终端同逻辑）。
 * <p>
 * 机器分支由客户端收割闭包补充（TreeHarvest，与编码终端共用管线），收割结果经
 * SmartTreeHost 合并进管理部件后重发整片森林。视图只读：选择/截断等交互不生效
 * （它们属于编码终端的全局记忆域）。
 */
public class PatternManageScreen extends BaseOwoHandledScreen<FlowLayout, SmartTreeDummyMenu> {

    /** 森林行数保险丝（与树侧同值；服务端森林也按 6000 截断，这里是客户端最后防线） */
    private static final int MAX_FOREST_ROWS = 10000;

    private final BlockPos pos;
    private final Direction side;

    /** 分块累积中的森林字符串（收到 last 块后解析重建） */
    private final StringBuilder pendingForest = new StringBuilder();

    /** 当前森林行（含模组分区头行，depth 0） */
    private final List<TreeData.Row> rows = new ArrayList<>();
    private final Map<String, String> recipeSelections = new LinkedHashMap<>();
    private final Map<String, String> machineChoices = new LinkedHashMap<>();
    private final List<String> machineBlacklist = new ArrayList<>();

    private CanvasComponent canvas;
    private TreeGraph<SmartNodeData> tree;

    public PatternManageScreen(SmartTreeNetwork.OpenPatternManager payload) {
        super(new SmartTreeDummyMenu(), Minecraft.getInstance().player.getInventory(),
                Component.translatable("gui.ae2intelligence.pattern_manager"));
        this.pos = payload.pos();
        this.side = payload.side();
    }

    /** S2C 打开载荷的客户端入口 */
    public static void open(SmartTreeNetwork.OpenPatternManager payload) {
        Minecraft.getInstance().setScreen(new PatternManageScreen(payload));
    }

    /** S2C 森林分块到达：累积到末块解析重建；收割合并产生的新内容也走这里 */
    public static void onPatternList(SmartTreeNetwork.PatternList payload) {
        if (Minecraft.getInstance().screen instanceof PatternManageScreen screen) {
            screen.acceptForest(payload);
        }
    }

    /** 暴露给事件监听器的部件定位（NodeClicks 的 C2S 载荷用它） */
    public BlockPos partPos() {
        return this.pos;
    }

    public Direction partSide() {
        return this.side;
    }

    @Override
    protected OwoUIAdapter<FlowLayout> createAdapter() {
        return OwoUIAdapter.create(this, Containers::verticalFlow);
    }

    @Override
    protected void build(FlowLayout root) {
        root.surface(Surface.PANEL).padding(Insets.of(6));
        root.child(Components.label(this.getTitle()).color(Color.ofRgb(0xFFFFFFFF)));
        root.child(Components.label(Component.literal("样板产物按模组分区展开合成树（只读总览）"))
                .color(Color.ofRgb(0xFFA8A8B8)));
        this.canvas = new CanvasComponent(195, 150);
        this.tree = new TreeGraph<>(this.canvas, SmartTreePresenter.INSTANCE, SmartTreeScreen.TREE_STYLE);
        // 只读总览：手势全部空实现（tooltip 由 presenter 提供；选择/截断/编辑属于编码终端域）
        this.tree.setListener(new TreeGraph.Listener<>() {
            @Override
            public boolean onNodeLeftClick(SmartNodeData data, TreeGraph.NodeOption option, boolean shift) {
                return false;
            }

            @Override
            public void onNodeRightClick(SmartNodeData data) {
            }

            @Override
            public void onNodeMiddleClick(SmartNodeData data, TreeGraph.NodeOption option) {
            }

            @Override
            public boolean onNodeDoubleClick(SmartNodeData data) {
                return false;
            }
        });
        root.child(this.canvas);
        // 兜底拉一次（部件打开时已推过；屏幕重建/丢包场景由此补齐）
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new SmartTreeNetwork.RequestPatternList(this.pos, this.side));
        if (!this.rows.isEmpty()) {
            this.rebuild();
        }
    }

    /** 分块接收：末块触发解析重建 */
    private void acceptForest(SmartTreeNetwork.PatternList payload) {
        this.pendingForest.append(payload.data());
        if (!payload.last()) {
            return;
        }
        var parsed = TreeData.parse(this.pendingForest.toString());
        this.pendingForest.setLength(0);
        if (parsed.rows().size() > MAX_FOREST_ROWS) {
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.error(
                    "[样板管理] 森林 {} 行超过客户端上限 {}，拒绝重建", parsed.rows().size(), MAX_FOREST_ROWS);
            return;
        }
        this.rows.clear();
        this.rows.addAll(parsed.rows());
        this.recipeSelections.clear();
        this.recipeSelections.putAll(parsed.selections());
        this.machineChoices.clear();
        this.machineChoices.putAll(parsed.machines());
        this.machineBlacklist.clear();
        this.machineBlacklist.addAll(parsed.machineBlacklist());
        this.rebuild();
        // 收割闭包：树里未解析/已解析物品全覆盖收割（与编码终端共用管线），
        // 合并进管理部件后服务端重发整片森林
        TreeHarvest.harvestAndSend(this.pos, this.side, this.rows, this.recipeSelections);
    }

    /** 行 → 树组件（模组分区头是普通 label 行，TreeEntries 自然按文字节点渲染） */
    private void rebuild() {
        var seeds = TreeEntries.build(this.rows, this.recipeSelections, this.machineChoices,
                java.util.Set.copyOf(this.machineBlacklist));
        this.tree.setData(seeds);
        this.tree.requestCenterRoot();
    }
}

package io.github.madoka520.ae2intelligence.client.gui;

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
        int guiHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        int guiWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        int contentW = Math.max(240, (int) (guiWidth * 0.55));

        root.horizontalAlignment(io.wispforest.owo.ui.core.HorizontalAlignment.CENTER);
        root.verticalAlignment(io.wispforest.owo.ui.core.VerticalAlignment.CENTER);

        // 与编码终端同款面板：同尺寸/同底色描边/同标题样式（用户要求两个 GUI 一致）
        FlowLayout panel = Containers.verticalFlow(
                Sizing.fixed(contentW + 12), Sizing.fixed(Math.max(200, guiHeight - 4)));
        panel.gap(2);
        panel.surface(Surface.flat(UiStyle.PANEL_BG).and(Surface.outline(UiStyle.PANEL_BORDER)));
        panel.padding(Insets.of(8));

        panel.child(Components.label(this.title.copy()
                        .withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE))
                .color(Color.ofRgb(UiStyle.FLUIX)));

        this.canvas = new CanvasComponent(contentW + 2, Math.max(36, guiHeight - 4 - 66));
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
        panel.child(this.canvas);
        panel.child(ScreenWidgets.legendRow());

        root.child(panel);

        // 兜底拉一次（部件打开时已推过；屏幕重建/丢包场景由此补齐）
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new SmartTreeNetwork.RequestPatternList(this.pos, this.side));
        if (!this.rows.isEmpty()) {
            this.rebuild();
        }
    }

    // ---------- 渲染帧 ----------

    @Override
    public void render(net.minecraft.client.gui.GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        // 世界背景压暗（与编码终端同一观感）
        guiGraphics.fillGradient(0, 0, this.width, this.height, 0x900A0A14, 0xB80A0A14);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
    }

    /** 关掉原版容器标签（标题/物品栏）：面板内已有自己的标题行（用户实锤多余文字） */
    @Override
    protected void renderLabels(net.minecraft.client.gui.GuiGraphics guiGraphics, int mouseX, int mouseY) {
    }

    // ---------- 输入路由（树视口：拖拽/缩放/悬停，屏幕层直连画布） ----------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.canvas != null && this.canvas.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.canvas != null && this.canvas.mouseDragged(mouseX, mouseY)) {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (this.canvas != null) {
            this.canvas.mouseReleased();
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.canvas != null && this.canvas.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** 分块接收：末块触发解析重建 */
    private void acceptForest(SmartTreeNetwork.PatternList payload) {
        this.pendingForest.append(payload.data());
        if (!payload.last()) {
            return;
        }
        var assembled = this.pendingForest.toString();
        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.info(
                "[样板管理] 客户端组装原文: {}", assembled.replace(String.valueOf((char) 10), "|"));
        var parsed = TreeData.parse(assembled);
        this.pendingForest.setLength(0);
        if (parsed.rows().size() > MAX_FOREST_ROWS) {
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.error(
                    "[样板管理] 森林 {} 行超过客户端上限 {}，拒绝重建", parsed.rows().size(), MAX_FOREST_ROWS);
            return;
        }
        this.rows.clear();
        this.rows.addAll(parsed.rows());
        // 诊断：客户端实际收到的森林行（定位渲染层还是数据层的问题）
        var dump = new ArrayList<String>();
        for (int i = 0; i < parsed.rows().size() && i < 12; i++) {
            var row = parsed.rows().get(i);
            dump.add(row.depth() + ":" + (row.label().isEmpty()
                    ? net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(row.stack().getItem()) : row.label()));
        }
        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.info(
                "[样板管理] 客户端森林 {} 行: {}", parsed.rows().size(), dump);
        this.recipeSelections.clear();
        this.recipeSelections.putAll(parsed.selections());
        this.machineChoices.clear();
        this.machineChoices.putAll(parsed.machines());
        this.machineBlacklist.clear();
        this.machineBlacklist.addAll(parsed.machineBlacklist());
        this.rebuild();
    }

    /** 行 → 树组件（模组分区头是普通 label 行，TreeEntries 自然按文字节点渲染） */
    private void rebuild() {
        var seeds = TreeEntries.build(this.rows, this.recipeSelections, this.machineChoices,
                java.util.Set.copyOf(this.machineBlacklist));
        this.tree.setData(seeds);
        this.tree.requestCenterRoot();
    }
}

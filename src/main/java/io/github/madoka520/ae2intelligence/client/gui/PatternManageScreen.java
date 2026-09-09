package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.gui.widget.CanvasComponent;
import io.github.madoka520.ae2intelligence.client.gui.widget.TreeGraph;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import io.wispforest.owo.ui.base.BaseOwoHandledScreen;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 智能样板管理终端界面：<b>样板关系图</b>——网络里每条样板的产物为节点，其样板的输入中
 * 同样有样板的物品连成子节点，按产物模组分区。数据是服务端发来的"边"列表，
 * 视图在客户端自建：<b>不复用合成树的行协议/节点管线</b>（TreeData/TreeEntries/SmartNodeData
 * 均不经过），模组头是文字节点、样板物品是图标节点，仅此而已。
 * <p>
 * 悬停 tooltip / 画布拖拽缩放照常（通用树组件能力）；手势只读（取出/放回/编辑为后续阶段）。
 */
public class PatternManageScreen extends BaseOwoHandledScreen<FlowLayout, SmartTreeDummyMenu> {

    private final BlockPos pos;
    private final Direction side;

    /** 分块累积中的边（收到末块后重建） */
    private final List<SmartTreeNetwork.PatternEdge> pendingEdges = new ArrayList<>();

    @Nullable
    private CanvasComponent canvas;
    @Nullable
    private TreeGraph<PatternNode> tree;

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

    /** S2C 关系图分块到达：累积到末块重建 */
    public static void onPatternGraph(SmartTreeNetwork.PatternGraph payload) {
        if (Minecraft.getInstance().screen instanceof PatternManageScreen screen) {
            screen.acceptEdges(payload);
        }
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

        root.horizontalAlignment(HorizontalAlignment.CENTER);
        root.verticalAlignment(VerticalAlignment.CENTER);

        // 与编码终端同款面板：同尺寸/底色描边/标题样式
        FlowLayout panel = Containers.verticalFlow(
                Sizing.fixed(contentW + 12), Sizing.fixed(Math.max(200, guiHeight - 4)));
        panel.gap(2);
        panel.surface(Surface.flat(UiStyle.PANEL_BG).and(Surface.outline(UiStyle.PANEL_BORDER)));
        panel.padding(Insets.of(8));
        panel.child(Components.label(this.title.copy().withStyle(ChatFormatting.LIGHT_PURPLE))
                .color(Color.ofRgb(UiStyle.FLUIX)));

        this.canvas = new CanvasComponent(contentW + 2, Math.max(36, guiHeight - 4 - 40));
        this.tree = new TreeGraph<>(this.canvas, new Presenter(),
                new TreeGraph.Style(0xFF6B7686, 0x30FFFFFF, 0x40000000, 0xFF9F6BFF, 0xFFE058C8, 3));
        this.tree.setListener(new TreeGraph.Listener<>() {
            @Override
            public boolean onNodeLeftClick(PatternNode data, @Nullable TreeGraph.NodeOption option, boolean shift) {
                return false;   // 只读总览
            }

            @Override
            public void onNodeRightClick(PatternNode data) {
            }

            @Override
            public void onNodeMiddleClick(PatternNode data, @Nullable TreeGraph.NodeOption option) {
            }

            @Override
            public boolean onNodeDoubleClick(PatternNode data) {
                return false;
            }
        });
        panel.child(this.canvas);
        root.child(panel);

        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new SmartTreeNetwork.RequestPatternList(this.pos, this.side));
    }

    // ---------- 渲染帧与输入路由（树视口：拖拽/缩放/悬停） ----------

    @Override
    public void render(net.minecraft.client.gui.GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fillGradient(0, 0, this.width, this.height, 0x900A0A14, 0xB80A0A14);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
    }

    @Override
    protected void renderLabels(net.minecraft.client.gui.GuiGraphics guiGraphics, int mouseX, int mouseY) {
        // 关掉原版容器标签（标题/物品栏）：面板内已有自己的标题行
    }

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

    // ---------- 视图构建（边 → 树，纯客户端） ----------

    /** 分块接收：末块触发重建 */
    private void acceptEdges(SmartTreeNetwork.PatternGraph payload) {
        this.pendingEdges.addAll(payload.edges());
        if (!payload.last()) {
            return;
        }
        this.rebuild(this.pendingEdges);
        this.pendingEdges.clear();
    }

    /** 边列表 → 深度序列：父→子映射，未被引用的产物为分区顶层（被引用者只作子节点出现） */
    private void rebuild(List<SmartTreeNetwork.PatternEdge> edges) {
        if (this.tree == null) {
            return;
        }
        Map<String, List<String>> childrenOf = new LinkedHashMap<>();
        Set<String> referenced = new LinkedHashSet<>();
        Set<String> parents = new LinkedHashSet<>();
        for (var edge : edges) {
            childrenOf.computeIfAbsent(edge.parentItemId(), k -> new ArrayList<>()).add(edge.childItemId());
            referenced.add(edge.childItemId());
            parents.add(edge.parentItemId());
        }
        // 顶层 = 有样板的产物中未被任何样板引用为输入的（全被引用时退取首个，防死循环）
        Set<String> tops = new LinkedHashSet<>(parents);
        tops.removeAll(referenced);
        if (tops.isEmpty() && !parents.isEmpty()) {
            tops.add(parents.iterator().next());
        }
        // 按模组分区
        Map<String, List<String>> byMod = new java.util.TreeMap<>();
        for (String top : tops) {
            var id = ResourceLocation.tryParse(top);
            String mod = id != null ? id.getNamespace() : "unknown";
            byMod.computeIfAbsent(mod, k -> new ArrayList<>()).add(top);
        }
        var seeds = new ArrayList<TreeGraph.Seed<PatternNode>>();
        for (var entry : byMod.entrySet()) {
            String title = ModList.get().getModContainerById(entry.getKey())
                    .map(c -> c.getModInfo().getDisplayName()).orElse(entry.getKey());
            seeds.add(new TreeGraph.Seed<>(0, PatternNode.header(title)));
            for (String top : entry.getValue()) {
                appendChain(seeds, top, childrenOf, new LinkedHashSet<>(), 1);
            }
        }
        this.tree.setData(seeds);
        this.tree.requestCenterRoot();
    }

    /** 递归挂链：同一条祖先路径上出现过的物品直接停（实际样板链是 DAG，保险而已） */
    private void appendChain(List<TreeGraph.Seed<PatternNode>> seeds, String itemId,
                             Map<String, List<String>> childrenOf, Set<String> path, int depth) {
        seeds.add(new TreeGraph.Seed<>(depth, PatternNode.item(itemId)));
        if (path.contains(itemId)) {
            return;
        }
        path.add(itemId);
        for (String child : childrenOf.getOrDefault(itemId, List.of())) {
            appendChain(seeds, child, childrenOf, path, depth + 1);
        }
        path.remove(itemId);
    }

    // ---------- 视图模型与呈现 ----------

    /** 树节点：模组头（文字）/ 样板物品（图标） */
    record PatternNode(@Nullable String header, ItemStack icon) {

        static PatternNode header(String title) {
            return new PatternNode(title, ItemStack.EMPTY);
        }

        static PatternNode item(String itemId) {
            var id = ResourceLocation.tryParse(itemId);
            var item = id != null ? BuiltInRegistries.ITEM.get(id) : net.minecraft.world.item.Items.AIR;
            return new PatternNode(null, new ItemStack(item));
        }
    }

    /** 极简呈现器：头 = 黄色文字节点；物品 = 绿色图标节点（网络已有样板的语义色） */
    private static final class Presenter implements TreeGraph.Presenter<PatternNode> {

        @Override
        public ItemStack icon(PatternNode data) {
            return data.icon();
        }

        @Override
        public String text(PatternNode data) {
            return data.header() != null ? data.header() : "";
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
            return data.header() != null ? UiStyle.HUB : UiStyle.PATTERN;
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
        public List<Component> tooltip(PatternNode data, @Nullable TreeGraph.NodeOption hoveredOption) {
            var lines = new ArrayList<Component>();
            if (data.header() != null) {
                lines.add(Component.literal(data.header()).withStyle(ChatFormatting.YELLOW));
            } else {
                lines.add(data.icon().getHoverName());
                lines.add(Component.literal("网络已有此物品的样板").withStyle(ChatFormatting.GRAY));
            }
            return lines;
        }

        @Override
        public boolean doubleClickCapable(PatternNode data) {
            return false;
        }

        @Override
        public String nodeId(PatternNode data) {
            return data.header() != null ? "mod:" + data.header()
                    : "pattern:" + BuiltInRegistries.ITEM.getKey(data.icon().getItem());
        }
    }
}

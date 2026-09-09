package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.gui.widget.CanvasComponent;
import io.github.madoka520.ae2intelligence.client.gui.widget.TreeGraph;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import io.wispforest.owo.ui.base.BaseOwoHandledScreen;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 智能样板管理终端界面：ME 网络全部样板的<b>按模组分组</b>只读总览，复用树画布呈现
 * （虚拟根 → 模组组 → 样板行；画布的视口/缩放/悬停能力全部继承）。
 * <p>
 * 分组本身只读（模组归属由产物命名空间决定，天然不可写）；样板的取出/放回与编辑
 * 是后续阶段（{@code RequestPatternList} 刷新通道已留）。
 */
public class PatternManageScreen extends BaseOwoHandledScreen<FlowLayout, SmartTreeDummyMenu> {

    private static final int PANEL_W = 195;
    private static final int VIEWPORT_H = 150;
    private static final TreeGraph.Style STYLE = new TreeGraph.Style(
            0xFF6B7686, 0x30FFFFFF, 0x40000000, 0xFF9F6BFF, 0xFFE058C8, 3);

    private final BlockPos pos;
    private final Direction side;

    /** 分块累积中的样板行（收到 last 块后重建视图） */
    private final List<SmartTreeNetwork.PatternRowDef> pendingRows = new ArrayList<>();
    /** 模组组（children = 样板行） */
    private final List<PatternNode> mods = new ArrayList<>();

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

    /** S2C 样板列表分块到达：累积到末块按模组分组重建树 */
    public static void onPatternList(SmartTreeNetwork.PatternList payload) {
        if (Minecraft.getInstance().screen instanceof PatternManageScreen screen) {
            screen.acceptRows(payload);
        }
    }

    @Override
    protected OwoUIAdapter<FlowLayout> createAdapter() {
        return OwoUIAdapter.create(this, Containers::verticalFlow);
    }

    @Override
    protected void build(FlowLayout root) {
        root.surface(Surface.PANEL).padding(Insets.of(6));
        root.child(Components.label(this.getTitle()).color(Color.ofRgb(0xFFFFFFFF)));
        root.child(Components.label(Component.literal("按产物模组分组（只读）"))
                .color(Color.ofRgb(0xFFA8A8B8)));
        var canvas = new CanvasComponent(PANEL_W - 12, VIEWPORT_H);
        this.tree = new TreeGraph<>(canvas, new Presenter(), STYLE);
        this.tree.setListener(new TreeGraph.Listener<>() {
            @Override
            public boolean onNodeLeftClick(PatternNode data, @Nullable TreeGraph.NodeOption option, boolean shift) {
                return false;   // 只读视图：无点击语义（取出/放回与编辑为后续阶段）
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
        root.child(canvas);
        // 兜底拉一次列表（部件打开时已推过；屏幕重建/丢包场景由此补齐）
        PacketDistributor.sendToServer(new SmartTreeNetwork.RequestPatternList(this.pos, this.side));
        if (!this.mods.isEmpty()) {
            this.rebuild();
        }
    }

    /** 分块接收：末块触发重建 */
    private void acceptRows(SmartTreeNetwork.PatternList payload) {
        this.pendingRows.addAll(payload.rows());
        if (!payload.last()) {
            return;
        }
        this.mods.clear();
        this.mods.addAll(groupByMod(this.pendingRows));
        this.pendingRows.clear();
        if (this.tree != null) {
            this.rebuild();
        }
    }

    /** 深度序列：根(0) → 模组(1) → 样板(2) */
    private void rebuild() {
        var seeds = new ArrayList<TreeGraph.Seed<PatternNode>>();
        seeds.add(new TreeGraph.Seed<>(0, PatternNode.ROOT));
        for (PatternNode mod : this.mods) {
            seeds.add(new TreeGraph.Seed<>(1, mod));
            for (PatternNode pattern : mod.children()) {
                seeds.add(new TreeGraph.Seed<>(2, pattern));
            }
        }
        this.tree.setData(seeds);
        this.tree.requestCenterRoot();
    }

    /** 按产物命名空间分组（模组显示名客户端解析，未知命名空间退裸 id） */
    private static List<PatternNode> groupByMod(List<SmartTreeNetwork.PatternRowDef> rows) {
        Map<String, List<PatternNode>> byMod = new LinkedHashMap<>();
        for (var row : rows) {
            var outputId = ResourceLocation.tryParse(row.outputItemId());
            if (outputId == null) {
                continue;
            }
            var item = BuiltInRegistries.ITEM.get(outputId);
            var node = new PatternNode(item, Math.max(1, row.outputCount()),
                    row.inputsSummary());
            byMod.computeIfAbsent(outputId.getNamespace(), k -> new ArrayList<>()).add(node);
        }
        var mods = new ArrayList<PatternNode>();
        for (var entry : byMod.entrySet()) {
            String name = ModList.get().getModContainerById(entry.getKey())
                    .map(c -> c.getModInfo().getDisplayName())
                    .orElse(entry.getKey());
            mods.add(new PatternNode(name, entry.getKey(), entry.getValue()));
        }
        return mods;
    }

    // ---------- 视图模型 ----------

    /**
     * 树节点视图模型三态：虚拟根 / 模组组 / 样板行。判定口径与
     * {@link Presenter#customPaint} 等回调一致（modName 非空 = 组）。
     */
    record PatternNode(@Nullable String modName, String modId, List<PatternNode> children,
                       ItemStack icon, int badge, String inputsSummary) {

        static final PatternNode ROOT = new PatternNode("样板总览", "", List.of(), ItemStack.EMPTY, 0, "");

        /** 模组组构造（badge = 组内样板数） */
        PatternNode(String modName, String modId, List<PatternNode> children) {
            this(modName, modId, children, ItemStack.EMPTY, children.size(), "");
        }

        /** 样板行构造（icon = 产物物品，badge = 产物数量） */
        PatternNode(net.minecraft.world.item.Item output, int count, String inputsSummary) {
            this(null, "", List.of(), new ItemStack(output), count, inputsSummary);
        }

        boolean isGroup() {
            return this.modName != null;
        }
    }

    /** 只读总览的呈现器：组 = 文字节点（模组名 + 数量角标），样板 = 产物图标 + 摘要 tooltip */
    private static final class Presenter implements TreeGraph.Presenter<PatternNode> {

        @Override
        public ItemStack icon(PatternNode data) {
            return data.icon();
        }

        @Override
        public String text(PatternNode data) {
            return data.isGroup() ? data.modName() + " ×" + data.badge() : "";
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
            return data.isGroup() ? 0 : data.badge();
        }

        @Override
        public int color(PatternNode data) {
            return data.isGroup() ? UiStyle.HUB : UiStyle.PATTERN;
        }

        @Override
        public List<TreeGraph.NodeOption> options(PatternNode data) {
            return List.of();
        }

        @Nullable
        @Override
        public Object branchGroup(PatternNode data) {
            return data.modId().isEmpty() ? null : data.modId();
        }

        @Override
        public List<Component> tooltip(PatternNode data, @Nullable TreeGraph.NodeOption hoveredOption) {
            var lines = new ArrayList<Component>();
            if (data.isGroup()) {
                lines.add(Component.literal(data.modName()).withStyle(net.minecraft.ChatFormatting.YELLOW));
                lines.add(Component.literal("样板 " + data.badge() + " 条").withStyle(net.minecraft.ChatFormatting.GRAY));
                return lines;
            }
            lines.add(data.icon().getHoverName());
            if (!data.inputsSummary().isEmpty()) {
                lines.add(Component.literal("输入: " + data.inputsSummary())
                        .withStyle(net.minecraft.ChatFormatting.GRAY));
            }
            return lines;
        }

        @Override
        public boolean doubleClickCapable(PatternNode data) {
            return false;   // 编辑跳转为后续阶段
        }

        @Override
        public String nodeId(PatternNode data) {
            return data.isGroup() ? "mod:" + data.modId()
                    : "pattern:" + BuiltInRegistries.ITEM.getKey(data.icon().getItem()) + "/" + data.inputsSummary();
        }
    }
}

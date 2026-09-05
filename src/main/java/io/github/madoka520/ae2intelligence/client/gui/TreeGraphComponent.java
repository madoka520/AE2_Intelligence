package io.github.madoka520.ae2intelligence.client.gui;

import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 图形化合成树组件（族谱式布局 + 多配方分支）。
 * <p>
 * 多配方物品的每条配方是一条独立分支，同时展开；同一分支的子节点在
 * 横向上聚成一簇，簇间留空隙区分。输入（点击/滚轮/拖拽）由所属屏幕
 * 以全屏坐标直接路由到本组件的公共方法，不依赖框架事件派发。
 */
public class TreeGraphComponent extends BaseComponent {

    /**
     * 配方节点里的一台可用机器（同材料组合的多台机器并列显示，点选决定用哪台）。
     * 图标/名称来自 JEI 催化剂；selected = 玩家已选用（按配方选择记忆）。
     */
    public record MachineSlot(ResourceLocation recipeId, ItemStack icon, String name, boolean selected) {
    }

    /**
     * @param pickParentItemId 非空 = 本节点是多配方物品的一条分支（父为 hub），
     *                         左键点击则为父物品选用本分支的配方
     * @param selectionLocked  本物品已手动锁定配方（树已收拢为单分支），左键点击恢复全展开
     * @param processingRecipe 本节点配方为非合成配方（熔炼/切石等）→ 双击可编辑处理样板
     * @param patternCovered   网络已有此物品的配方样板（右键展开/收起子树）
     * @param patternCollapsed 因样板覆盖而折叠：绿色显示、不展开子树（右键展开）
     * @param label            非空 = 配方/方式节点（「工作台」「水晶装配器」…）或伪材料（「水」）：
     *                         无物品图标，按文字渲染
     * @param machines         此材料组合的全部可用机器（多机器并列渲染，点击图标选用）
     */
    public record Entry(int depth, ItemStack stack,
                        @Nullable ResourceLocation branchRecipe, @Nullable ResourceLocation recipeId,
                        boolean truncated, boolean cycle, boolean blacklisted, int bytes, String inputsSummary,
                        int amount, @Nullable String pickParentItemId, boolean selectionLocked,
                        boolean processingRecipe, boolean patternCovered, boolean patternCollapsed,
                        String label, List<MachineSlot> machines) {
    }

    private static final int NODE = 16;
    private static final int LEVEL_H = 26;
    private static final int LEAF_W = 24;
    private static final int BRANCH_GAP = 14;
    private static final int LINE = 0xFF6B6A77;

    private static final class Node {
        final Entry entry;
        final List<Node> children = new ArrayList<>();
        double x;
        int y;

        Node(Entry entry) {
            this.entry = entry;
        }
    }

    private final List<Node> roots = new ArrayList<>();
    private final List<Node> flat = new ArrayList<>();
    private final int viewWidth;
    private final int viewHeight;

    private int graphWidth = 60;
    private int graphHeight = 20;
    private int panX = 0;
    private int panY = 0;
    private double zoom = 1.0;
    @Nullable
    private Entry hovered;
    /** 悬停中的节点本体（tooltip 需要判断"有子节点的无配方节点 = 多配方 hub"） */
    @Nullable
    private Node hoveredNode;
    /** 悬停中的机器槽（配方节点内具体某台机器；null = 未悬停在图标上） */
    @Nullable
    private MachineSlot hoveredMachine;
    /**
     * MUI 圆角渲染可用性：ModernUI 的 ExtendedGuiGraphics 画完可能污染后续 renderItem 的
     * 渲染状态（FluxSurface 回滚的教训），所以全部圆角绘制集中在第一遍完成、图标文字放第二遍；
     * 一旦 MUI 抛异常，本会话回退到纯 fill 的方角风格。
     * <p>
     * 【已回退 2026-09-06】实测 MUI 两遍渲染仍有问题，默认关闭，走旧版方角渲染；
     * MUI 相关代码保留（drawChrome/drawNodeChrome/drawNodeContent），想再试时改回 true 即可
     */
    private boolean muiUsable = false;
    /** 收起态：只绘制/命中根节点（居中显示），子树全部隐藏 */
    private boolean collapsed = false;
    private int collapseDx = 0;
    private int collapseDy = 0;

    public TreeGraphComponent(List<Entry> entries, int viewWidth, int viewHeight) {
        this.viewWidth = viewWidth;
        this.viewHeight = viewHeight;

        List<Node> stack = new ArrayList<>();
        for (Entry e : entries) {
            Node node = new Node(e);
            int d = e.depth();
            while (stack.size() > d) {
                stack.remove(stack.size() - 1);
            }
            Node parent = d > 0 && !stack.isEmpty() ? stack.get(d - 1) : null;
            if (parent == null) {
                this.roots.add(node);
            } else {
                parent.children.add(node);
            }
            for (int i = stack.size(); i < d; i++) {
                stack.add(null);
            }
            if (stack.size() == d) {
                stack.add(node);
            } else {
                stack.set(d, node);
            }
            this.flat.add(node);
        }

        this.layout();
        this.sizing(Sizing.fixed(viewWidth), Sizing.fixed(viewHeight));
    }

    private double cursor = 8;
    private int maxDepth = 0;

    private void layout() {
        this.cursor = 8;
        this.maxDepth = 0;
        for (Node root : this.roots) {
            this.cursor = this.place(root, this.cursor, 0) + SIBLING_GAP;
        }

        if (!this.roots.isEmpty()) {
            // 根节点水平居中（按中心而非左边沿，与 place() 的中心对齐一致）
            double rootCenter = 0;
            for (Node root : this.roots) {
                // rootCenter += root.x;
                rootCenter += root.x + nodeContentWidth(root) / 2.0;
            }
            rootCenter /= this.roots.size();
            double graphW = Math.max(this.cursor + 10, viewWidth);
            double shift = graphW / 2.0 - rootCenter;
            for (Node node : this.flat) {
                node.x += shift;
            }
        }

        // 归一化：平移使内容左上角 = (0, 0)，保证 clamp 四个方向正确
        double minLeft = Double.MAX_VALUE;
        double minTop = Double.MAX_VALUE;
        double maxRight = 0;
        double maxBottom = 0;
        for (Node node : this.flat) {
            minLeft = Math.min(minLeft, node.x);
            minTop = Math.min(minTop, node.y);
            maxRight = Math.max(maxRight, node.x + nodeContentWidth(node));
            maxBottom = Math.max(maxBottom, node.y + NODE);
        }
        if (minLeft == Double.MAX_VALUE) {
            minLeft = 0;
            minTop = 0;
            maxRight = viewWidth;
            maxBottom = 0;
        }
        // 平移到原点
        for (Node node : this.flat) {
            node.x -= minLeft;
            node.y -= minTop;
        }
        this.graphWidth = (int) (maxRight - minLeft + 10);
        this.graphHeight = (int) (maxBottom - minTop + 6);

        // 默认居中：根已在内容中心，再把内容中心对齐视口中心
        this.panX = (this.viewWidth - contentWidth()) / 2;
        this.panY = (this.viewHeight - contentHeight()) / 2;
    }

    // ---------- 布局：两遍法（先算子树保留宽，再按保留带摆放） ----------
    // 旧单遍布局只让叶子推进游标、内部节点宽度从不占位——变宽节点（机器行）出现后，
    // "父框比子节点跨度宽"（如 4 台机器 72px 宽、底下仅 2 个材料 48px）时父框越界
    // 压到相邻子树，机器图标/方框互相重叠。保留带保证任何节点不出自己的子树带宽。

    /** 兄弟子树间的统一间隙 */
    private static final double SIBLING_GAP = LEAF_W - NODE;

    /** 子节点跨度：各子树宽 + 兄弟间隙 + 分支交界额外间隙（与 place 的摆放逻辑一致） */
    private double childrenSpan(Node node) {
        double w = 0;
        ResourceLocation lastBranch = null;
        int placed = 0;
        for (Node child : node.children) {
            if (placed > 0) {
                w += SIBLING_GAP;
                ResourceLocation childBranch = child.entry.branchRecipe();
                if (childBranch != null && lastBranch != null && !equalsBranch(childBranch, lastBranch)) {
                    w += BRANCH_GAP;
                }
            }
            if (child.entry.branchRecipe() != null) {
                lastBranch = child.entry.branchRecipe();
            }
            w += this.subtreeWidth(child);
            placed++;
        }
        return w;
    }

    /** 子树保留宽 = max(自身宽, 子节点跨度)：自身较宽（宽机器行少材料）时也预留整带 */
    private double subtreeWidth(Node node) {
        if (node.children.isEmpty()) {
            return nodeContentWidth(node);
        }
        return Math.max(nodeContentWidth(node), this.childrenSpan(node));
    }

    /**
     * 把 node 的子树摆进保留带 [x, x+subtreeWidth)，返回带右缘。
     * 子节点居中起摆，父盒也在带内居中——父永远压不到邻居，且中心与子节点自然对齐。
     */
    private double place(Node node, double x, int depth) {
        node.y = depth * LEVEL_H + 4;
        this.maxDepth = Math.max(this.maxDepth, depth);
        double own = nodeContentWidth(node);
        if (node.children.isEmpty()) {
            node.x = x;
            return x + own;
        }
        double total = this.subtreeWidth(node);
        double span = this.childrenSpan(node);
        double cx = x + (total - span) / 2.0;
        ResourceLocation lastBranch = null;
        int placed = 0;
        for (Node child : node.children) {
            if (placed > 0) {
                cx += SIBLING_GAP;
                ResourceLocation childBranch = child.entry.branchRecipe();
                if (childBranch != null && lastBranch != null && !equalsBranch(childBranch, lastBranch)) {
                    cx += BRANCH_GAP;
                }
            }
            if (child.entry.branchRecipe() != null) {
                lastBranch = child.entry.branchRecipe();
            }
            cx = this.place(child, cx, depth + 1);
            placed++;
        }
        // 父盒在保留带内居中（子节点也居中于带 → 父子中心自动对齐，垂直连线笔直）
        node.x = x + (total - own) / 2.0;
        return x + total;
    }

    private static boolean equalsBranch(ResourceLocation a, ResourceLocation b) {
        return a == b || (a != null && a.equals(b));
    }

    private int contentWidth() {
        return (int) (this.graphWidth * this.zoom);
    }

    private int contentHeight() {
        // 与 screenYRaw 的屏幕级距保持一致（低倍率下比 graphHeight*zoom 更高）
        // return (int) (this.graphHeight * this.zoom);
        return (int) Math.round(this.maxDepth * this.levelPitchScreen() + (4 + NODE + 6) * this.zoom);
    }

    private static int clampPan(int value, int view, int content) {
        if (content <= view) {
            return (view - content) / 2;
        }
        return Math.min(0, Math.max(view - content, value));
    }

    // ---------- 公共输入 API（屏幕以全屏坐标调用） ----------

    /** 全屏坐标是否落在本组件视口内 */
    public boolean isInsideView(double globalX, double globalY) {
        return globalX >= this.x && globalX < this.x + this.viewWidth
                && globalY >= this.y && globalY < this.y + this.viewHeight;
    }

    /** 全屏坐标命中节点（未命中返回 null） */
    @Nullable
    public Entry hitGlobal(double globalX, double globalY) {
        if (!this.isInsideView(globalX, globalY)) {
            return null;
        }
        return this.hit(globalX, globalY);
    }

    /** 全屏坐标命中配方节点里的机器槽（点在机器图标上返回该机器；没点中返回 null） */
    @Nullable
    public MachineSlot hitMachineSlot(double globalX, double globalY) {
        if (!this.isInsideView(globalX, globalY)) {
            return null;
        }
        this.computeCollapseShift();
        var candidates = this.collapsed ? this.roots : this.flat;
        for (Node node : candidates) {
            if (node.entry.machines().isEmpty()) {
                continue;
            }
            int sx = screenX(node);
            int sy = screenY(node);
            int pitch = Math.max(1, (int) Math.round((NODE + 2) * this.zoom));
            int iw = Math.max(1, (int) Math.round(NODE * this.zoom));
            for (int i = 0; i < node.entry.machines().size(); i++) {
                int x0 = (int) Math.round(sx + iconPad() + i * pitch);
                if (globalX >= x0 - 1 && globalX < x0 + iw && globalY >= sy - 1 && globalY < sy + iw) {
                    return node.entry.machines().get(i);
                }
            }
        }
        return null;
    }

    /** 平移（增量），不限边界，可自由拖动到任意位置 */
    public void panBy(double deltaX, double deltaY) {
        this.panX += (int) deltaX;
        this.panY += (int) deltaY;
    }

    /** 缩放以视口中心为锚点 */
    public void zoomBy(double scrollDelta) {
        double oldZoom = this.zoom;
        this.zoom = Math.max(0.5, Math.min(2.5, this.zoom * (scrollDelta > 0 ? 1.1 : 0.9)));
        if (this.zoom == oldZoom) {
            return;
        }
        // 保持视口中心对应的内容点不动
        double centerContentX = (this.viewWidth / 2.0 - this.panX) / oldZoom;
        double centerContentY = (this.viewHeight / 2.0 - this.panY) / oldZoom;
        this.panX = (int) (this.viewWidth / 2.0 - centerContentX * this.zoom);
        this.panY = (int) (this.viewHeight / 2.0 - centerContentY * this.zoom);
    }

    @Nullable
    private Entry hit(double gx, double gy) {
        this.computeCollapseShift();
        int size = frameSize();
        // 收起态只命中根节点（子树已隐藏）
        var candidates = this.collapsed ? this.roots : this.flat;
        for (Node node : candidates) {
            int sx = screenX(node);
            int sy = screenY(node);
            int bw = boxWidth(node);
            // 命中区域 = 方框外沿（与绘制完全一致；文字节点随文字加宽）
            if (gx >= sx - 1 && gx < sx + bw - 1 && gy >= sy - 1 && gy < sy + size - 1) {
                return node.entry;
            }
        }
        return null;
    }

    /** 全部收起/展开（树视口的收起按钮） */
    public void setCollapsed(boolean collapsed) {
        this.collapsed = collapsed;
    }

    /** 当前视图状态（缩放/平移）：服务端重发树、组件重建时携带，保持视口不跳 */
    public record ViewState(double zoom, int panX, int panY) {
    }

    public ViewState viewState() {
        return new ViewState(this.zoom, this.panX, this.panY);
    }

    public void applyViewState(ViewState state) {
        this.zoom = Math.max(0.5, Math.min(2.5, state.zoom()));
        this.panX = state.panX();
        this.panY = state.panY();
    }

    public boolean isCollapsed() {
        return this.collapsed;
    }

    /** 收起态下根节点平移到视口中心的偏移（绘制与命中共用，保证一致） */
    private void computeCollapseShift() {
        this.collapseDx = 0;
        this.collapseDy = 0;
        if (this.collapsed && !this.roots.isEmpty()) {
            Node root = this.roots.get(0);
            int size = frameSize();
            this.collapseDx = this.x + this.viewWidth / 2 - (screenXRaw(root) + size / 2);
            this.collapseDy = this.y + this.viewHeight / 2 - (screenYRaw(root) + size / 2);
        }
    }

    private int screenXRaw(Node node) {
        return this.x + (int) Math.round(node.x * this.zoom) + this.panX;
    }

    private int screenYRaw(Node node) {
        // 低倍率下 26*zoom 会把层间空隙压到 2~3px，竖向连线细得像断裂；
        // 改为屏幕级距展开：保证父框底与子框顶之间至少留出画连线的空隙
        // return this.y + (int) Math.round(node.y * this.zoom) + this.panY;
        return this.y + (int) Math.round(node.entry.depth() * this.levelPitchScreen() + 4 * this.zoom) + this.panY;
    }

    /** 屏幕上的层级间距：常规随缩放，但不小于 方框+12px（连线至少有 ~5px 竖向长度） */
    private int levelPitchScreen() {
        return (int) Math.max(LEVEL_H * this.zoom, frameSize() + 12.0);
    }

    // ---------- 绘制 ----------

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        this.hovered = null;
        this.hoveredNode = null;
        this.hoveredMachine = null;
        this.computeCollapseShift();
        // 第一遍：方框/描边/连线（MUI 真·抗锯齿圆角；失败则回退旧版整体渲染）
        if (this.muiUsable) {
            try {
                this.drawChrome(new icyllis.modernui.mc.ExtendedGuiGraphics(context), mouseX, mouseY);
                // MUI 自有 GL 管线可能残留状态，恢复默认以免影响第二遍的物品渲染
                com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
            } catch (Throwable t) {
                this.muiUsable = false;
            }
        }
        // 第二遍：物品图标 / 流体 / 文字 / 数量（纯 vanilla 渲染，避开状态污染）
        if (this.muiUsable) {
            for (Node root : this.roots) {
                this.drawNodeContent(context, root);
            }
        } else {
            for (Node root : this.roots) {
                this.drawNodeLegacy(context, root, mouseX, mouseY);
            }
        }
        if (this.hovered != null) {
            var lines = new ArrayList<Component>();
            boolean labelNode = !this.hovered.label().isEmpty();
            boolean machineNode = !this.hovered.machines().isEmpty();
            if (machineNode && this.hoveredMachine != null) {
                // 悬停在具体机器图标上：只显示这台机器（名字 + 选用状态/操作提示）
                lines.add(Component.literal(this.hoveredMachine.name())
                        .withStyle(this.hoveredMachine.selected()
                                ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.WHITE));
                // 唯一机器不提示（自动选用，无需操作）；多机器才给切换/选用提示
                if (this.hovered.machines().size() > 1 && this.hovered.pickParentItemId() != null) {
                    lines.add(this.hoveredMachine.selected()
                            ? Component.literal("[已选用] 左键其它图标可更换机器").withStyle(ChatFormatting.LIGHT_PURPLE)
                            : Component.literal("[左键] 用这台机器处理此配方").withStyle(ChatFormatting.YELLOW));
                }
            } else if (machineNode) {
                // 机器节点（未悬停在图标上）：列出全部可用机器（✔ = 已选用，按配方选择记忆）
                for (MachineSlot slot : this.hovered.machines()) {
                    lines.add(Component.literal((slot.selected() ? "✔ " : "· ") + slot.name())
                            .withStyle(slot.selected() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY));
                }
                if (this.hovered.machines().size() > 1 && this.hovered.pickParentItemId() != null) {
                    lines.add(Component.literal("[左键] 点击机器图标选用").withStyle(ChatFormatting.YELLOW));
                }
            } else if (labelNode) {
                // 机器/方式节点悬停只显示名称：材料就是它下方的子节点，配方 id 属于实现细节
                lines.add(Component.literal(this.hovered.label()));
                // if (this.hovered.recipeId() != null) {
                //     lines.add(Component.literal("配方: " + shortId(this.hovered.recipeId()))
                //             .withStyle(ChatFormatting.GRAY));
                // }
            } else {
                lines.add(this.hovered.stack().getHoverName());
            }
            if (this.hovered.truncated()) {
                lines.add(Component.literal("[截断] 子树不生成样板").withStyle(ChatFormatting.GOLD));
            } else if (this.hovered.blacklisted()) {
                lines.add(Component.literal("[黑名单] 已排除").withStyle(ChatFormatting.DARK_RED));
            } else if (this.hovered.patternCovered()) {
                lines.add(Component.literal("[样板] 网络已有配方样板").withStyle(ChatFormatting.GREEN));
                lines.add(this.hovered.patternCollapsed()
                        ? Component.literal("[右键] 展开此子树").withStyle(ChatFormatting.GREEN)
                        : Component.literal("[右键] 收起此子树").withStyle(ChatFormatting.GREEN));
            } else if (this.hovered.cycle()) {
                lines.add(Component.literal("[环] 该材料在树上层已出现，此处不重复展开").withStyle(ChatFormatting.BLUE));
            } else if (this.hovered.recipeId() == null && this.hoveredNode != null
                    && !this.hoveredNode.children.isEmpty()) {
                // 多配方 hub：recipeId 为空但有子配方组——不是原料，别再误报"无配方"
                lines.add(Component.literal("[多配方] 已展开全部材料组").withStyle(ChatFormatting.YELLOW));
                lines.add(Component.literal("点击配方节点/机器图标选用后收拢").withStyle(ChatFormatting.GRAY));
            } else if (this.hovered.recipeId() == null && !labelNode) {
                lines.add(Component.literal("(原料) 无配方").withStyle(ChatFormatting.GRAY));
            }
            // 配方材料摘要：机器节点不显示（材料就是其子节点），仅物品配方节点兜底展示
            if (!labelNode && this.hovered.recipeId() != null && !this.hovered.inputsSummary().isEmpty()) {
                lines.add(Component.literal("材料: " + this.hovered.inputsSummary()).withStyle(ChatFormatting.GRAY));
            }
            if (this.hovered.pickParentItemId() != null && !machineNode) {
                lines.add(Component.literal("[分支] 左键选用此配方").withStyle(ChatFormatting.YELLOW));
            }
            if (this.hovered.selectionLocked()) {
                lines.add(Component.literal("[已锁定] 左键恢复全部配方").withStyle(ChatFormatting.LIGHT_PURPLE));
            }
            if (this.hovered.recipeId() != null && this.hovered.processingRecipe()) {
                lines.add(Component.literal("[双击] 编辑处理样板").withStyle(ChatFormatting.GRAY));
            }
            this.tooltip((java.util.Collection<Component>) lines);
        } else {
            this.tooltip(java.util.Collections.<Component>emptyList());
        }
    }

    private static String shortId(ResourceLocation id) {
        return id.getPath().length() > 24 ? id.getPath().substring(0, 24) + "…" : id.getPath();
    }

    /** 节点方框外沿的屏幕尺寸（方框比图标四周各大 1px） */
    private int frameSize() {
        return (int) (NODE * this.zoom) + 2;
    }

    /**
     * 图标在边框内沿的居中内边距：内沿宽 = size-1，图标宽 = 16×zoom，
     * 之前固定 +1 导致左 1px 右 0px 的偏心（低缩放还会压住右边框）
     */
    private float iconPad() {
        return (float) ((frameSize() - 1 - NODE * this.zoom) / 2.0);
    }

    /** 节点内容宽（逻辑像素）：机器行 = 机器数×18；物品 = 16；无图标文字回退节点 = 文字宽 + 内边距 */
    private static int nodeContentWidth(Node node) {
        if (!node.entry.machines().isEmpty()) {
            return node.entry.machines().size() * (NODE + 2);
        }
        String label = node.entry.label();
        if (label.isEmpty() || !node.entry.stack().isEmpty()) {
            return NODE;
        }
        return net.minecraft.client.Minecraft.getInstance().font.width(label) + 8;
    }

    /** 方框外沿的屏幕宽度：常规节点 = 方形尺寸；机器行/文字回退节点 = 内容缩放宽（不小于方形尺寸） */
    private int boxWidth(Node node) {
        if (node.entry.machines().isEmpty() && node.entry.label().isEmpty()) {
            return frameSize();
        }
        if (!node.entry.machines().isEmpty()) {
            return Math.max(frameSize(), (int) Math.round(nodeContentWidth(node) * this.zoom));
        }
        if (!node.entry.stack().isEmpty()) {
            return frameSize();
        }
        return Math.max(frameSize(), (int) Math.round(nodeContentWidth(node) * this.zoom));
    }

    private int screenX(Node node) {
        return screenXRaw(node) + (this.collapsed ? this.collapseDx : 0);
    }

    private int screenY(Node node) {
        return screenYRaw(node) + (this.collapsed ? this.collapseDy : 0);
    }

    /** 旧版整树渲染（方角纯 fill）：MUI 圆角遍渲染异常时的整会话回退路径 */
    private void drawNodeLegacy(OwoUIDrawContext context, Node node, int mouseX, int mouseY) {
        int size = frameSize();          // 方框外沿尺寸（高度）
        boolean labelNode = !node.entry.label().isEmpty();
        boolean textNode = labelNode && node.entry.stack().isEmpty();   // 图标缺失（模组未装）才回退文字
        // 水：按流体渲染而非水桶物品——AE2 处理样板里水是流体输入，显示成桶会误导成"需要一个桶"
        boolean fluidNode = labelNode
                && node.entry.stack().is(net.minecraft.world.item.Items.WATER_BUCKET);
        int bw = boxWidth(node);         // 方框外沿宽度（文字回退节点随文字加宽）
        int half = bw / 2;               // 方框中心（x 方向）
        int sx = screenX(node);          // 方框左上（图标在 sx..sx+size-2）
        int sy = screenY(node);

        // 肘形连线：严格锚定在方框外沿——父底边中点 → 子顶边中点（宽度按各自方框）
        // 收起态不画子树（全部收起）
        if (!this.collapsed) {
            for (Node child : node.children) {
                int csx = screenX(child);
                int csy = screenY(child);
                int cbw = boxWidth(child);
                int parentBottomX = sx + half;
                int parentBottomY = sy + size;          // 父方框底边（外沿下一行）
                int childTopX = csx + cbw / 2;
                int childTopY = csy - 1;                // 子方框顶边（外沿行）
                int midY = (parentBottomY + childTopY) / 2;
                if (Math.abs(parentBottomX - childTopX) <= 1) {
                    // 单支中心对齐：整段直线落到底（含整化产生的 ±1px），避免
                    // "下垂-横移-再下落"的三段拼接在直链上呈现弯折感
                    int straightX = Math.min(parentBottomX, childTopX);
                    context.fill(straightX, parentBottomY, straightX + 2, childTopY + 1, LINE);
                } else {
                    // 2px 粗连线，且三段互相重叠 1px：低缩放下 1px 细线会碎成"断线"观感
                    // context.fill(parentBottomX, parentBottomY, parentBottomX + 1, midY, LINE);
                    context.fill(parentBottomX, parentBottomY, parentBottomX + 2, midY + 2, LINE);
                    int left = Math.min(parentBottomX, childTopX);
                    int right = Math.max(parentBottomX, childTopX);
                    // context.fill(left, midY, right + 1, midY + 1, LINE);
                    context.fill(left, midY, right + 1, midY + 2, LINE);
                    // context.fill(childTopX, midY, childTopX + 1, midY + 1, childTopY + 1, LINE);
                    context.fill(childTopX, midY, childTopX + 2, childTopY + 1, LINE);
                }
                this.drawNodeLegacy(context, child, mouseX, mouseY);
            }
        }

        var font = net.minecraft.client.Minecraft.getInstance().font;

        if (!node.entry.machines().isEmpty()) {
            // 机器行：同材料组合的全部可用机器并列（打粉机/磨粉机/粉碎机…），点图标选用
            int pitch = Math.max(1, (int) Math.round((NODE + 2) * this.zoom));
            int iw = Math.max(1, (int) Math.round(NODE * this.zoom));
            for (int i = 0; i < node.entry.machines().size(); i++) {
                MachineSlot slot = node.entry.machines().get(i);
                int x0 = (int) Math.round(sx + iconPad() + i * pitch);
                int y0 = sy + 1;
                if (!slot.icon().isEmpty()) {
                    var pose = context.pose();
                    pose.pushPose();
                    pose.translate(x0, y0, 0);
                    pose.scale((float) this.zoom, (float) this.zoom, 1);
                    context.renderItem(slot.icon(), 0, 0);
                    pose.popPose();
                }
                // 已选用的机器：主题紫描边标出；悬停的机器：高亮
                if (slot.selected()) {
                    context.fill(x0 - 1, y0 - 1, x0 + iw, y0, 0xFFE2A3E3);
                    context.fill(x0 - 1, y0 + iw - 1, x0 + iw, y0 + iw, 0xFFE2A3E3);
                    context.fill(x0 - 1, y0, x0, y0 + iw - 1, 0xFFE2A3E3);
                    context.fill(x0 + iw - 1, y0, x0 + iw, y0 + iw - 1, 0xFFE2A3E3);
                }
                if (mouseX >= x0 - 1 && mouseX < x0 + iw && mouseY >= y0 - 1 && mouseY < sy + iw) {
                    context.fill(x0 - 1, y0 - 1, x0 + iw, y0 + iw, 0x405A479E);
                    this.hoveredMachine = slot;
                }
            }
        } else if (fluidNode) {
            // 水节点：用 JEI 的成分渲染器（标准流体观感；气体等其它成分类型同理可扩展）。
            // JEI runtime 未就绪的极早期退回手绘贴图
            var fluidStack = new net.neoforged.neoforge.fluids.FluidStack(
                    net.minecraft.world.level.material.Fluids.WATER, 1000);
            var jeiRenderer = SmartTreeJeiPlugin.fluidRenderer();
            if (jeiRenderer != null) {
                var pose = context.pose();
                pose.pushPose();
                pose.translate(sx + iconPad(), sy + iconPad(), 0);
                pose.scale((float) this.zoom, (float) this.zoom, 1);
                jeiRenderer.render(context, fluidStack);
                pose.popPose();
            } else {
                int icon = Math.max(1, size - 2);
                var fluidExt = net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions.of(
                        net.minecraft.world.level.material.Fluids.WATER);
                var sprite = net.minecraft.client.Minecraft.getInstance()
                        .getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)
                        .apply(fluidExt.getStillTexture(fluidStack));
                context.blit((int) Math.round(sx + iconPad()), (int) Math.round(sy + iconPad()), icon, icon, 0, sprite);
            }
        } else if (textNode) {
            // 配方/方式节点与「水」：按文字渲染（owo drawText 自带缩放），在方框内居中
            String label = node.entry.label();
            float scale = (float) this.zoom;
            float textW = font.width(label) * scale;
            float textH = 8.0f * scale;
            context.drawText(Component.literal(label),
                    (float) (sx + (bw - textW) / 2.0), (float) (sy + (size - textH) / 2.0), scale, 0xFFFFFFFF);
        } else {
            // 物品图标（缩放渲染，位于方框内 1px 内缩处）
            var pose = context.pose();
            pose.pushPose();
            pose.translate(sx + iconPad(), sy + iconPad(), 0);
            pose.scale((float) this.zoom, (float) this.zoom, 1);
            context.renderItem(node.entry.stack(), 0, 0);
            pose.popPose();
        }

        // 状态色：灰=原料 青=配方 金=截断 红=黑名单 蓝=环 绿=网络已有样板（右键展开）
        //          紫=已锁定配方（左键恢复全展开） 黄=多配方 hub（左键分支选用）
        //          蓝灰=配方/方式节点（工作台/水晶装配器…）
        int status;
        if (node.entry.truncated()) {
            status = 0xFFE5B54B;   // 截断：金
        } else if (node.entry.blacklisted()) {
            status = 0xFFAA0000;   // 黑名单：深红
        } else if (node.entry.patternCollapsed()) {
            status = 0xFF3FD97F;   // 网络已有样板（折叠）：绿
        } else if (node.entry.cycle()) {
            status = 0xFF5555FF;   // 环：蓝
        } else if (labelNode && node.entry.recipeId() != null) {
            status = 0xFF9BB0C9;   // 配方/方式节点：蓝灰
        } else if (node.entry.selectionLocked()) {
            status = 0xFFE2A3E3;   // 已锁定配方：紫（主题色）
        } else if (node.entry.recipeId() == null && !node.children.isEmpty()) {
            status = 0xFFFFD75E;   // 多配方 hub：黄
        } else if (node.entry.recipeId() != null) {
            status = 0xFF45D6E0;   // 普通配方节点：青
        } else {
            status = 0xFF8B8B8B;   // 原料：灰
        }
        // 状态色方框（半透明底 + 四边描边，外沿宽 = bw）
        context.fill(sx, sy, sx + bw - 1, sy + size - 1, (status & 0x00FFFFFF) | 0x30000000);
        context.fill(sx - 1, sy - 1, sx + bw, sy, status);
        context.fill(sx - 1, sy + size - 1, sx + bw, sy + size, status);
        context.fill(sx - 1, sy, sx, sy + size - 1, status);
        context.fill(sx + bw - 1, sy, sx + bw, sy + size - 1, status);

        // 右下角产物数量：锚定在方框右下角（配方/水节点不显示数量）
        if (!labelNode) {
            StackSizeRenderer.renderAtFrame(context, font, sx - 1, sy - 1, bw + 1, size + 1, node.entry.amount());
        }

        if (mouseX >= sx - 1 && mouseX < sx + bw && mouseY >= sy - 1 && mouseY < sy + size) {
            context.fill(sx - 2, sy - 2, sx + bw + 1, sy + size + 1, 0x405A479E);
            this.hovered = node.entry;
            this.hoveredNode = node;
        }
    }

    // ---------- MUI 圆角风格（第一遍：框/描边/连线/悬停，全部走 ExtendedGuiGraphics） ----------

    private void drawChrome(icyllis.modernui.mc.ExtendedGuiGraphics g, int mouseX, int mouseY) {
        for (Node root : this.roots) {
            this.drawNodeChrome(g, root, mouseX, mouseY);
        }
    }

    private void drawNodeChrome(icyllis.modernui.mc.ExtendedGuiGraphics g, Node node, int mouseX, int mouseY) {
        int size = frameSize();
        int bw = boxWidth(node);
        int sx = screenX(node);
        int sy = screenY(node);

        // 连线：三段胶囊 + 转角圆头，肘形平滑无死角
        if (!this.collapsed) {
            for (Node child : node.children) {
                int cbw = boxWidth(child);
                int csx = screenX(child);
                int csy = screenY(child);
                float pbcx = sx + bw / 2f;
                float ctcx = csx + cbw / 2f;
                float pbY = sy + size;
                float ctY = csy - 1;
                float midY = (int) ((pbY + ctY) / 2);
                g.setColor(LINE);
                g.fillRoundRect(pbcx - 1f, pbY, 2f, (midY - pbY) + 2f, 1f);
                float left = Math.min(pbcx, ctcx);
                float right = Math.max(pbcx, ctcx);
                g.fillRoundRect(left, midY - 1f, (right - left) + 2f, 2f, 1f);
                g.fillRoundRect(ctcx - 1f, midY, 2f, (ctY - midY) + 2f, 1f);
                g.fillCircle(pbcx, midY, 1f);
                g.fillCircle(ctcx, midY, 1f);
                this.drawNodeChrome(g, child, mouseX, mouseY);
            }
        }

        int status = statusColor(node);
        // 投影 → 圆角底 → 状态色细描边（Vue Flow 节点卡片的层次感）
        g.setColor(0x50000000);
        g.fillRoundRect(sx + 1.5f, sy + 1.5f, bw, size, 3.5f);
        g.setColor((status & 0x00FFFFFF) | 0x30000000);
        g.fillRoundRect(sx, sy, bw, size, 3.5f);
        g.setColor(status);
        g.setStrokeWidth(1.25f);
        g.strokeRoundRect(sx + 0.5f, sy + 0.5f, bw - 1f, size - 1f, 3f);

        // 机器槽：每台机器独立圆角子框；选中 = 主题紫描边；悬停 = 高亮描边
        if (!node.entry.machines().isEmpty()) {
            int pitch = Math.max(1, (int) Math.round((NODE + 2) * this.zoom));
            int iw = Math.max(1, (int) Math.round(NODE * this.zoom));
            for (MachineSlot slot : node.entry.machines()) {
                int i = node.entry.machines().indexOf(slot);
                float x0 = sx + 1 + i * pitch;
                float y0 = sy + 1;
                if (slot.selected()) {
                    g.setColor(0xFFE2A3E3);
                    g.setStrokeWidth(1.25f);
                    g.strokeRoundRect(x0 - 0.5f, y0 - 0.5f, iw + 1f, iw + 1f, 2.5f);
                }
                if (mouseX >= x0 - 1 && mouseX < x0 + iw && mouseY >= y0 - 1 && mouseY < y0 + iw) {
                    g.setColor(0x805A479E);
                    g.setStrokeWidth(2f);
                    g.strokeRoundRect(x0 - 1f, y0 - 1f, iw + 2f, iw + 2f, 3f);
                    this.hoveredMachine = slot;
                }
            }
        }

        // 节点悬停：外圈柔和高亮环（同时记录 hovered 供 tooltip）
        if (mouseX >= sx - 1 && mouseX < sx + bw && mouseY >= sy - 1 && mouseY < sy + size) {
            this.hovered = node.entry;
            this.hoveredNode = node;
            g.setColor(0x505A479E);
            g.setStrokeWidth(2f);
            g.strokeRoundRect(sx - 1f, sy - 1f, bw + 2f, size + 2f, 4f);
        }
    }

    /** 节点状态色（MUI 遍用；与旧版渲染的取色链保持一致） */
    private static int statusColor(Node node) {
        boolean textNode = !node.entry.label().isEmpty();
        if (node.entry.truncated()) {
            return 0xFFE5B54B;
        }
        if (node.entry.blacklisted()) {
            return 0xFFAA0000;
        }
        if (node.entry.patternCollapsed()) {
            return 0xFF3FD97F;
        }
        if (node.entry.cycle()) {
            return 0xFF5555FF;
        }
        if (textNode && node.entry.recipeId() != null) {
            return 0xFF9BB0C9;
        }
        if (node.entry.selectionLocked()) {
            return 0xFFE2A3E3;
        }
        if (node.entry.recipeId() == null && !node.children.isEmpty()) {
            return 0xFFFFD75E;
        }
        if (node.entry.recipeId() != null) {
            return 0xFF45D6E0;
        }
        return 0xFF8B8B8B;
    }

    // ---------- 第二遍：物品图标 / 流体 / 文字 / 数量（纯 vanilla 渲染） ----------

    private void drawNodeContent(OwoUIDrawContext context, Node node) {
        int size = frameSize();
        int bw = boxWidth(node);
        int sx = screenX(node);
        int sy = screenY(node);
        boolean labelNode = !node.entry.label().isEmpty();
        boolean textNode = labelNode && node.entry.stack().isEmpty();
        boolean fluidNode = labelNode
                && node.entry.stack().is(net.minecraft.world.item.Items.WATER_BUCKET);
        var font = net.minecraft.client.Minecraft.getInstance().font;

        if (!node.entry.machines().isEmpty()) {
            int pitch = Math.max(1, (int) Math.round((NODE + 2) * this.zoom));
            for (int i = 0; i < node.entry.machines().size(); i++) {
                MachineSlot slot = node.entry.machines().get(i);
                int x0 = (int) Math.round(sx + iconPad() + i * pitch);
                int y0 = sy + 1;
                if (!slot.icon().isEmpty()) {
                    var pose = context.pose();
                    pose.pushPose();
                    pose.translate(x0, y0, 0);
                    pose.scale((float) this.zoom, (float) this.zoom, 1);
                    context.renderItem(slot.icon(), 0, 0);
                    pose.popPose();
                }
            }
        } else if (fluidNode) {
            var fluidStack = new net.neoforged.neoforge.fluids.FluidStack(
                    net.minecraft.world.level.material.Fluids.WATER, 1000);
            var jeiRenderer = SmartTreeJeiPlugin.fluidRenderer();
            if (jeiRenderer != null) {
                var pose = context.pose();
                pose.pushPose();
                pose.translate(sx + iconPad(), sy + iconPad(), 0);
                pose.scale((float) this.zoom, (float) this.zoom, 1);
                jeiRenderer.render(context, fluidStack);
                pose.popPose();
            } else {
                int icon = Math.max(1, size - 2);
                var fluidExt = net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions.of(
                        net.minecraft.world.level.material.Fluids.WATER);
                var sprite = net.minecraft.client.Minecraft.getInstance()
                        .getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)
                        .apply(fluidExt.getStillTexture(fluidStack));
                context.blit((int) Math.round(sx + iconPad()), (int) Math.round(sy + iconPad()), icon, icon, 0, sprite);
            }
        } else if (textNode) {
            String label = node.entry.label();
            float scale = (float) this.zoom;
            float textW = font.width(label) * scale;
            float textH = 8.0f * scale;
            context.drawText(Component.literal(label),
                    (float) (sx + (bw - textW) / 2.0), (float) (sy + (size - textH) / 2.0), scale, 0xFFFFFFFF);
        } else {
            var pose = context.pose();
            pose.pushPose();
            pose.translate(sx + iconPad(), sy + iconPad(), 0);
            pose.scale((float) this.zoom, (float) this.zoom, 1);
            context.renderItem(node.entry.stack(), 0, 0);
            pose.popPose();
        }

        if (!labelNode) {
            StackSizeRenderer.renderAtFrame(context, font, sx - 1, sy - 1, bw + 1, size + 1, node.entry.amount());
        }

        if (!this.collapsed) {
            for (Node child : node.children) {
                this.drawNodeContent(context, child);
            }
        }
    }
}

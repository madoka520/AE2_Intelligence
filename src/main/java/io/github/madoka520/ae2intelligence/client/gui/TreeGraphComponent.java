package io.github.madoka520.ae2intelligence.client.gui;

import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

import static io.github.madoka520.ae2intelligence.client.gui.TreeLayout.LEVEL_H;
import static io.github.madoka520.ae2intelligence.client.gui.TreeLayout.NODE;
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
     * 图标/名称来自查看器（EMI/JEI）工作台位；selected = 玩家已选用（按机器选择记忆）；
     * key = 机器选择键（配方槽 = 配方 id，工作台位槽 = 机器物品 id）。
     */
    public record MachineSlot(ResourceLocation recipeId, String key, ItemStack icon, String name, boolean selected) {
    }

    /**
     * @param pickParentItemId 非空 = 本节点是多配方物品的一条分支（父为 hub），
     *                         左键点击则为父物品选用本分支的配方
     * @param selectionLocked  本物品已手动锁定配方（树已收拢为单分支），左键点击恢复全展开
     * @param processingRecipe 本节点配方为非合成配方（熔炼/切石等）→ 双击可编辑处理样板
     * @param patternCovered   网络已有此物品的配方样板（右键展开/收起子树）
     * @param patternCollapsed 因样板覆盖而折叠：绿色显示、不展开子树（右键展开）
     * @param label            非空 = 配方/方式节点（「工作台」「水晶装配器」…）或材料叶子（流体/化学品）：
     *                         无物品图标，按对应形态渲染
     * @param machines         此材料组合的全部可用机器（多机器并列渲染，点击图标选用）
     * @param material         非空 = 非物品材料叶子（"键空间:id 数量"，见 MaterialSpec）
     */
    public record Entry(int depth, ItemStack stack,
                        @Nullable ResourceLocation branchRecipe, @Nullable ResourceLocation recipeId,
                        boolean truncated, boolean cycle, boolean blacklisted, String inputsSummary,
                        int amount, @Nullable String pickParentItemId, boolean selectionLocked,
                        boolean processingRecipe, boolean patternCovered, boolean patternCollapsed,
                        String label, List<MachineSlot> machines, String material) {
    }

    private final List<Node> roots = new ArrayList<>();
    private final List<Node> flat = new ArrayList<>();
    private final int viewWidth;
    private final int viewHeight;

    private int graphWidth = 60;
    private int panX = 0;
    private int panY = 0;
    private double zoom = 1.0;
    private int maxDepth = 0;
    @Nullable
    private Entry hovered;
    /** 悬停中的节点本体（tooltip 需要判断"有子节点的无配方节点 = 多配方 hub"） */
    @Nullable
    private Node hoveredNode;
    /** 悬停中的机器槽（配方节点内具体某台机器；null = 未悬停在图标上） */
    @Nullable
    private MachineSlot hoveredMachine;
    /** 展开机器行的节点（跨帧保留：默认只画第一台机器，悬浮整行时浮层展开全部；
     *  每帧无任何悬停时清空，见 draw 尾部） */
    @Nullable
    private Node expandedMachineNode;
    /** 布局按"全宽"计的机器行条目（展开时重布局把邻居推开，不用浮层遮挡）；
     *  与 expandedMachineNode 同步（见 draw 尾部的变化检测），变化即重跑布局 */
    @Nullable
    private Entry expandedForLayout;
    /** 布局推让动画进行中（x 向 targetX 插值，见 draw 头部） */
    private boolean layoutAnimating;
    /** 展开行失去悬停的时刻（0 = 悬停中；宽限期内移回不收起） */
    private long expandLostSince;
    /** 离开展开行的收起宽限（毫秒）：立即缩回太突兀，稍作停留再收 */
    private static final long EXPAND_GRACE_MS = 500;
    /** 构建时的原始条目（展开/收起重布局用） */
    private final List<Entry> entries;

    /** 由展示条目构建布局树，初始视口 = 内容居中、100% 缩放 */
    public TreeGraphComponent(List<Entry> entries, int viewWidth, int viewHeight) {
        this.viewWidth = viewWidth;
        this.viewHeight = viewHeight;
        this.entries = entries;
        this.relayout(false);
        // 默认居中：内容中心对齐视口中心
        this.panX = (this.viewWidth - contentWidth()) / 2;
        this.panY = (this.viewHeight - contentHeight()) / 2;
        this.sizing(Sizing.fixed(viewWidth), Sizing.fixed(viewHeight));
    }

    /**
     * 按当前展开条目重跑布局：展开的机器行按全部机器占宽（邻居被推开），
     * 收起后回到一台宽（邻居收回）。视口的缩放/平移保持不动。
     */
    private void relayout(boolean animate) {
        // 动画起点：按条目身份记录旧位置（首次构建无旧位置 = 直接落位）
        var oldX = new java.util.IdentityHashMap<Entry, Double>();
        if (animate) {
            for (Node node : this.flat) {
                oldX.put(node.entry, node.x);
            }
        }
        var layout = new TreeLayout(this.entries, this.viewWidth, this.expandedForLayout);
        this.roots.clear();
        this.flat.clear();
        this.roots.addAll(layout.roots);
        this.flat.addAll(layout.flat);
        this.maxDepth = layout.maxDepth;
        this.graphWidth = layout.graphWidth;
        if (animate) {
            for (Node node : this.flat) {
                Double old = oldX.get(node.entry);
                if (old != null) {
                    node.x = old;
                }
            }
            this.layoutAnimating = true;
        }
    }

    /** 树内容缩放后的像素宽（graphWidth × zoom） */
    private int contentWidth() {
        return (int) (this.graphWidth * this.zoom);
    }

    /** 树内容缩放后的像素高：按屏幕级距公式计算，与 screenY 保持一致 */
    private int contentHeight() {
        // 与 screenY 的屏幕级距保持一致（低倍率下比 graphHeight*zoom 更高）
        return (int) Math.round(this.maxDepth * this.levelPitchScreen() + (4 + NODE + 6) * this.zoom);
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

    /** 机器行里一台机器的图标矩形（绘制与命中共用同一几何：pitch = 图标 16px + 2px 间距） */
    private record IconRect(int x, int y, int size) {

        /** 点是否落在图标矩形内（命中范围含 1px 描边余量，与方框命中一致） */
        boolean contains(double gx, double gy) {
            // 命中范围含 1px 描边余量，与方框命中一致
            return gx >= this.x - 1 && gx < this.x + this.size && gy >= this.y - 1 && gy < this.y + this.size;
        }
    }

    /** 机器行里第 index 台机器的图标屏幕矩形（绘制与命中共用同一几何） */
    private IconRect machineIconRect(Node node, int index) {
        int pitch = Math.max(1, (int) Math.round((NODE + 2) * this.zoom));
        int iw = Math.max(1, (int) Math.round(NODE * this.zoom));
        int sx = screenX(node);
        int sy = screenY(node);
        return new IconRect((int) Math.round(sx + iconPad() + index * pitch), sy + 1, iw);
    }

    /** 机器点击命中：展开中的机器行 + 具体机器槽（含所属节点，点选要用它的父物品） */
    public record MachineClick(Entry node, MachineSlot slot) {
    }

    /**
     * 全屏坐标命中机器槽：只认"展开中"的机器行（默认收起只显示第一台时，
     * 第一台在节点框内、其余在浮层展开区内——都以展开行为准）
     */
    @Nullable
    public MachineClick hitMachine(double globalX, double globalY) {
        if (!this.isInsideView(globalX, globalY) || this.expandedMachineNode == null) {
            return null;
        }
        Node node = this.expandedMachineNode;
        if (node.entry.machines().isEmpty()) {
            return null;
        }
        for (int i = 0; i < node.entry.machines().size(); i++) {
            if (machineIconRect(node, i).contains(globalX, globalY)) {
                return new MachineClick(node.entry, node.entry.machines().get(i));
            }
        }
        return null;
    }

    /** 平移（增量），不限边界，可自由拖动到任意位置（树的一部分拖出画面是允许的） */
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

    /** 方框命中判断（含 1px 描边余量；点击命中与悬停高亮共用同一几何） */
    private static boolean inFrame(double gx, double gy, int sx, int sy, int bw, int size) {
        return gx >= sx - 1 && gx < sx + bw && gy >= sy - 1 && gy < sy + size;
    }

    /** 视口内坐标命中测试：遍历全部节点方框（几何与绘制完全一致，含 1px 描边余量） */
    @Nullable
    private Entry hit(double gx, double gy) {
        int size = frameSize();
        for (Node node : this.flat) {
            int sx = screenX(node);
            int sy = screenY(node);
            int bw = boxWidth(node);
            // 命中区域 = 方框外沿（与绘制完全一致；文字节点随文字加宽）
            if (inFrame(gx, gy, sx, sy, bw, size)) {
                return node.entry;
            }
        }
        return null;
    }

    /** 当前视图状态（缩放/平移）：服务端重发树、组件重建时携带，保持视口不跳 */
    public record ViewState(double zoom, int panX, int panY) {
    }

    /** 导出当前视口（缩放/平移） */
    public ViewState viewState() {
        return new ViewState(this.zoom, this.panX, this.panY);
    }

    /** 恢复视口（组件重建时携带旧视口，避免跳回居中） */
    public void applyViewState(ViewState state) {
        this.zoom = Math.max(0.5, Math.min(2.5, state.zoom()));
        this.panX = state.panX();
        this.panY = state.panY();
    }

    /**
     * 纵向适配：缩放至整棵树高度恰好放进视口（上限 100%、下限 50%），内容居中。
     * 截断/展开按钮专用——深树的底层收起发生在视野外，不缩放到全貌的话
     * 每次点击的变化根本看不见（"点了没反应"的真正原因）
     */
    void fitVertically() {
        double logicalHeight = this.maxDepth * LEVEL_H + NODE + 10;
        this.zoom = Math.max(0.5, Math.min(1.0, this.viewHeight / Math.max(1, logicalHeight)));
        this.panX = (this.viewWidth - this.contentWidth()) / 2;
        this.panY = (this.viewHeight - this.contentHeight()) / 2;
    }

    /** 节点方框左上角的屏幕 X：布局坐标 × 缩放 + 平移 + 组件原点 */
    private int screenX(Node node) {
        return this.x + (int) Math.round(node.x * this.zoom) + this.panX;
    }

    /** 节点方框左上角的屏幕 Y：层级 × 屏幕级距（不直接缩放布局 Y，见方法体内说明） */
    private int screenY(Node node) {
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

    /** 每帧绘制入口：清悬停 → 递归画树（顺带收集悬停目标）→ tooltip 交给 owo 渲染 */
    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        this.hovered = null;
        this.hoveredNode = null;
        this.hoveredMachine = null;
        // 推让动画：x 向 targetX 指数缓动，接近即吸附收尾
        if (this.layoutAnimating) {
            boolean done = true;
            for (Node node : this.flat) {
                double diff = node.targetX - node.x;
                if (Math.abs(diff) > 0.4) {
                    node.x += diff * 0.3;
                    done = false;
                } else {
                    node.x = node.targetX;
                }
            }
            this.layoutAnimating = !done;
        }
        for (Node root : this.roots) {
            this.drawNode(context, root, mouseX, mouseY);
        }
        // 离开展开行：宽限期内不收起（移回即保留），超时才收
        boolean onExpandedRow = this.expandedMachineNode != null && this.hovered == this.expandedMachineNode.entry;
        if (this.expandedMachineNode != null && !onExpandedRow) {
            if (this.expandLostSince == 0) {
                this.expandLostSince = System.currentTimeMillis();
            } else if (System.currentTimeMillis() - this.expandLostSince > EXPAND_GRACE_MS) {
                this.expandedMachineNode = null;
                this.expandLostSince = 0;
            }
        } else {
            this.expandLostSince = 0;
        }
        // 展开目标变化（展开/收起/换行）→ 动画重布局推开或收回邻居
        Entry expandedNow = this.expandedMachineNode == null ? null : this.expandedMachineNode.entry;
        if (expandedNow != this.expandedForLayout) {
            this.expandedForLayout = expandedNow;
            this.relayout(true);
        }
        // 展开的机器行处于"选择交互"状态：不在图标上时不弹节点 tooltip
        // （全量机器列表又高又宽，会把展开的图标整个盖住）；图标上仅显示单机小提示
        boolean expandedRow = this.hoveredNode != null && this.hoveredNode == this.expandedMachineNode;
        boolean suppressTooltip = expandedRow && this.hoveredMachine == null;
        this.tooltip(this.hovered != null && !suppressTooltip
                ? NodeTooltip.build(this.hovered, this.hoveredMachine, NodeKind.of(this.hoveredNode))
                : List.<Component>of());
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

    /** 方框外沿的屏幕宽度：常规节点 = 方形尺寸；机器行/文字回退节点 = 内容缩放宽（不小于方形尺寸） */
    private int boxWidth(Node node) {
        if (node.entry.machines().isEmpty() && node.entry.label().isEmpty()) {
            return frameSize();
        }
        if (!node.entry.machines().isEmpty()) {
            // 与布局同一口径：默认一台宽，展开的行全宽（邻居已被布局推开）
            return Math.max(frameSize(), (int) Math.round(TreeLayout.nodeContentWidth(node, this.expandedForLayout) * this.zoom));
        }
        if (!node.entry.stack().isEmpty()) {
            return frameSize();
        }
        return Math.max(frameSize(), (int) Math.round(TreeLayout.nodeContentWidth(node, this.expandedForLayout) * this.zoom));
    }

    /**
     * 画一个节点（绘制顺序有意为之，后画的盖住先画的）：
     * 子树连线（转角被上层方框盖住更干净）→ 内容（机器行/文字/物品）→
     * 状态色方框（半透明底 + 描边）→ 右下角数量角标 → 悬停高亮并记录悬停目标。
     */
    private void drawNode(OwoUIDrawContext context, Node node, int mouseX, int mouseY) {
        int size = frameSize();          // 方框外沿尺寸（高度）
        int bw = boxWidth(node);         // 方框外沿宽度（机器行/文字回退节点随内容加宽）
        int sx = screenX(node);          // 方框左上
        int sy = screenY(node);

        // 连线先画，转角被上层方框盖住更干净；单子节点走整段直线（见 drawConnector）
        boolean onlyChild = node.children.size() == 1;
        for (Node child : node.children) {
            this.drawConnector(context, sx, sy, bw, size, child, onlyChild);
            this.drawNode(context, child, mouseX, mouseY);
        }

        // 内容分发：机器行 / 非物品材料 / 文字回退 / 物品图标
        switch (contentOf(node)) {
            case MACHINES -> this.drawMachineRow(context, node, sx, sy, mouseX, mouseY);
            case MATERIAL -> this.drawMaterial(context, node, sx, sy, size);
            case TEXT -> this.drawText(context, node, sx, sy, bw, size);
            case ITEM -> this.drawItem(context, node, sx, sy);
        }

        // 状态色方框（半透明底 + 四边描边，外沿宽 = bw）
        int status = NodeKind.of(node).color;
        context.fill(sx, sy, sx + bw - 1, sy + size - 1, (status & 0x00FFFFFF) | UiStyle.STATUS_ALPHA);
        context.fill(sx - 1, sy - 1, sx + bw, sy, status);
        context.fill(sx - 1, sy + size - 1, sx + bw, sy + size, status);
        context.fill(sx - 1, sy, sx, sy + size - 1, status);
        context.fill(sx + bw - 1, sy, sx + bw, sy + size - 1, status);

        // 右下角产物数量（配方/伪材料节点不显示数量）
        if (node.entry.label().isEmpty()) {
            var font = net.minecraft.client.Minecraft.getInstance().font;
            StackSizeRenderer.renderAtFrame(context, font, sx - 1, sy - 1, bw + 1, size + 1, node.entry.amount());
        }

        // 机器行的活动区 = 收起框；展开后扩到整条展开带——鼠标从框移向展开的
        // 机器图标途中不能丢悬停，否则行立即收起、机器根本点不到
        int activeW = bw;
        if (!node.entry.machines().isEmpty() && node == this.expandedMachineNode) {
            int pitch = Math.max(1, (int) Math.round((NODE + 2) * this.zoom));
            int iconW = Math.max(1, (int) Math.round(NODE * this.zoom));
            activeW = Math.max(bw, iconW + node.entry.machines().size() * pitch + 2);
        }
        if (inFrame(mouseX, mouseY, sx, sy, activeW, size)) {
            context.fill(sx - 2, sy - 2, sx + activeW + 1, sy + size + 1, UiStyle.HOVER_TINT);
            this.hovered = node.entry;
            this.hoveredNode = node;
            if (!node.entry.machines().isEmpty()) {
                this.expandedMachineNode = node;
            }
        }
    }

    /** 节点内容形态：机器行 / 非物品材料叶子 / 文字回退（图标缺失）/ 物品图标 */
    private enum Content {
        MACHINES, MATERIAL, TEXT, ITEM
    }

    /** 判定节点的内容形态（机器行优先，其次带材料标记的叶子，图标缺失的文字标签，默认物品图标） */
    private static Content contentOf(Node node) {
        if (!node.entry.machines().isEmpty()) {
            return Content.MACHINES;
        }
        if (!node.entry.material().isEmpty()) {
            return Content.MATERIAL;
        }
        // 图标缺失（模组未装）才回退文字
        return !node.entry.label().isEmpty() && node.entry.stack().isEmpty() ? Content.TEXT : Content.ITEM;
    }

    /**
     * 非物品材料叶子（{@link io.github.madoka520.ae2intelligence.crafting.MaterialSpec}）：
     * 按<b>键空间</b>分派——流体 → 查看器流体渲染器，化学品 → 查看器化学品渲染器
     * （EMI 的 EmiStack / JEI 的材料渲染器，16px 基准 + pose 缩放，观感与查看器界面一致）；
     * 未就绪/索引未命中走手绘兜底（流体 tint 色块+静置贴图 / 化学品紫色块）。
     * <p>
     * 新增键空间只改两处：这里的 switch 加一支 + MaterialSpec.toGenericStack 加编码逻辑。
     */
    private void drawMaterial(OwoUIDrawContext context, Node node, int sx, int sy, int size) {
        var spec = io.github.madoka520.ae2intelligence.crafting.MaterialSpec.parse(node.entry.material());
        if (spec == null) {
            this.drawItem(context, node, sx, sy);
            return;
        }
        var browsers = io.github.madoka520.ae2intelligence.client.gui.browser.RecipeBrowsers.get();
        var pose = context.pose();
        pose.pushPose();
        pose.translate(sx + iconPad(), sy + iconPad(), 0);
        pose.scale((float) this.zoom, (float) this.zoom, 1);
        boolean rendered = false;
        switch (spec.kind()) {
            case io.github.madoka520.ae2intelligence.crafting.MaterialSpec.FLUID -> {
                var fluidId = net.minecraft.resources.ResourceLocation.tryParse(spec.id());
                var fluid = fluidId == null ? null
                        : net.minecraft.core.registries.BuiltInRegistries.FLUID.get(fluidId);
                rendered = fluid != null && fluid != net.minecraft.world.level.material.Fluids.EMPTY
                        && browsers.renderFluid(context, 0, 0, fluid, (int) Math.max(1, spec.amount()));
            }
            case io.github.madoka520.ae2intelligence.crafting.MaterialSpec.CHEMICAL ->
                    rendered = browsers.renderChemical(context, 0, 0, spec.id(), spec.amount());
            default -> {
                // 未知键空间：直接走兜底色块
            }
        }
        pose.popPose();
        if (rendered) {
            return;
        }
        // 手绘兜底：流体 = tint 色块 + 静置贴图（色块保证贴图万一被管线丢弃仍可辨识）；
        // 化学品/未知键空间 = 紫色块（气体语义色）
        int x = (int) Math.round(sx + iconPad());
        int y = (int) Math.round(sy + iconPad());
        int side = Math.max(1, size - 2);
        if (io.github.madoka520.ae2intelligence.crafting.MaterialSpec.FLUID.equals(spec.kind())) {
            var fluidId = net.minecraft.resources.ResourceLocation.tryParse(spec.id());
            var fluid = fluidId == null ? null
                    : net.minecraft.core.registries.BuiltInRegistries.FLUID.get(fluidId);
            if (fluid != null && fluid != net.minecraft.world.level.material.Fluids.EMPTY) {
                var stack = new net.neoforged.neoforge.fluids.FluidStack(fluid,
                        net.neoforged.neoforge.fluids.FluidType.BUCKET_VOLUME);
                var ext = net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions.of(fluid);
                var sprite = net.minecraft.client.Minecraft.getInstance()
                        .getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)
                        .apply(ext.getStillTexture(stack));
                int tint = ext.getTintColor(stack);
                float r = (tint >> 16 & 0xFF) / 255.0F;
                float g = (tint >> 8 & 0xFF) / 255.0F;
                float b = (tint & 0xFF) / 255.0F;
                context.fill(x, y, x + side, y + side, 0xFF000000 | (tint & 0xFFFFFF));
                context.blit(x, y, side, side, 0, sprite, r, g, b, 1.0F);
                return;
            }
        }
        context.fill(x, y, x + side, y + side, 0xFF9C6FD8);
    }

    /**
     * 连线：父底边中点 → 子顶边中点。
     * <p>
     * 单子节点（或中心对齐 ±1px）画整段竖直直线——布局上单链本来就是中心对齐，
     * 实际偏差只来自缩放取整（1~2px），画肘形会留一个几乎不可见却破坏笔直感的小折角；
     * 多子节点且中心错开时画肘形三段（2px 粗，互相重叠 1px 保证连续）。
     */
    private void drawConnector(OwoUIDrawContext context, int sx, int sy, int bw, int size,
                               Node child, boolean onlyChild) {
        int csx = screenX(child);
        int csy = screenY(child);
        int cbw = boxWidth(child);
        int parentBottomX = sx + bw / 2;
        int parentBottomY = sy + size;          // 父方框底边（外沿下一行）
        int childTopX = csx + cbw / 2;
        int childTopY = csy - 1;                // 子方框顶边（外沿行）
        if (onlyChild || Math.abs(parentBottomX - childTopX) <= 1) {
            int straightX = Math.min(parentBottomX, childTopX);
            context.fill(straightX, parentBottomY, straightX + 2, childTopY + 1, UiStyle.LINE);
            return;
        }
        int midY = (parentBottomY + childTopY) / 2;
        // 肘形三段（2px 粗，互相重叠 1px 保证连续）
        context.fill(parentBottomX, parentBottomY, parentBottomX + 2, midY + 2, UiStyle.LINE);
        int left = Math.min(parentBottomX, childTopX);
        int right = Math.max(parentBottomX, childTopX);
        context.fill(left, midY, right + 1, midY + 2, UiStyle.LINE);
        context.fill(childTopX, midY, childTopX + 2, childTopY + 1, UiStyle.LINE);
    }

    /**
     * 机器行：默认只画第一台机器（布局也只占一台宽，避免宽行把树撑开）；
     * 悬浮本节点时浮层展开全部机器（带底衬盖在相邻内容上），点图标选用，离开即收起
     */
    private void drawMachineRow(OwoUIDrawContext context, Node node, int sx, int sy, int mouseX, int mouseY) {
        // 展开的行：布局已按全宽推开邻居，直接并列画全部机器；收起态只画
        // 已选中的那台（未选过 = 第一台），画在收起格位置
        if (node == this.expandedMachineNode) {
            for (int i = 0; i < node.entry.machines().size(); i++) {
                this.drawMachineSlot(context, node, i, i, mouseX, mouseY);
            }
            return;
        }
        int shown = 0;
        for (int i = 0; i < node.entry.machines().size(); i++) {
            if (node.entry.machines().get(i).selected()) {
                shown = i;
                break;
            }
        }
        this.drawMachineSlot(context, node, shown, 0, mouseX, mouseY);
    }

    /** 画一台机器：slotIndex 决定图标与选中态，rectIndex 决定几何位置（收起态两者可不同） */
    private void drawMachineSlot(OwoUIDrawContext context, Node node, int slotIndex, int rectIndex,
                                 int mouseX, int mouseY) {
        MachineSlot slot = node.entry.machines().get(slotIndex);
        IconRect icon = machineIconRect(node, rectIndex);
        int x0 = icon.x();
        int y0 = icon.y();
        int iw = icon.size();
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
            context.fill(x0 - 1, y0 - 1, x0 + iw, y0, UiStyle.FLUIX);
            context.fill(x0 - 1, y0 + iw - 1, x0 + iw, y0 + iw, UiStyle.FLUIX);
            context.fill(x0 - 1, y0, x0, y0 + iw - 1, UiStyle.FLUIX);
            context.fill(x0 + iw - 1, y0, x0 + iw, y0 + iw - 1, UiStyle.FLUIX);
        }
        if (icon.contains(mouseX, mouseY)) {
            context.fill(x0 - 1, y0 - 1, x0 + iw, y0 + iw, UiStyle.HOVER_TINT);
            this.hoveredMachine = slot;
        }
    }

    /** 文字回退节点：按文字渲染（owo drawText 自带缩放），在方框内居中 */
    private void drawText(OwoUIDrawContext context, Node node, int sx, int sy, int bw, int size) {
        var font = net.minecraft.client.Minecraft.getInstance().font;
        String label = node.entry.label();
        float scale = (float) this.zoom;
        float textW = font.width(label) * scale;
        float textH = 8.0f * scale;
        context.drawText(Component.literal(label),
                (float) (sx + (bw - textW) / 2.0), (float) (sy + (size - textH) / 2.0), scale, 0xFFFFFFFF);
    }

    /** 物品图标：缩放渲染，方框内沿绝对居中 */
    private void drawItem(OwoUIDrawContext context, Node node, int sx, int sy) {
        var pose = context.pose();
        pose.pushPose();
        pose.translate(sx + iconPad(), sy + iconPad(), 0);
        pose.scale((float) this.zoom, (float) this.zoom, 1);
        context.renderItem(node.entry.stack(), 0, 0);
        pose.popPose();
    }

}

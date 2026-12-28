package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.client.gui.browser.MaterialKinds;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.NodeKind;
import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.ui.widget.TreeGraph;
import io.github.madoka520.ae2intelligence.crafting.ChemRecipeIds;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.MachineSlot;

/**
 * 业务 → 通用树组件 的呈现分派（{@link TreeGraph.Presenter} 实现，无状态单例）：
 * 物品/材料/机器行怎么画、什么节点可双击、点击身份怎么算。类型相关的知识全部委托
 * {@link MaterialKinds}（键空间描述符）/ {@link NodeGestures}（手势资格）——
 * 新增材料类型不改本类以外的事件与布局代码。
 */
public final class SmartTreePresenter implements TreeGraph.Presenter<SmartNodeData> {

    public static final SmartTreePresenter INSTANCE = new SmartTreePresenter();

    /** 工具类只放静态成员，禁止实例化 */
    private SmartTreePresenter() {
    }

    // ---------- 快照类回调（节点构建时一次取值） ----------

    @Override
    public ItemStack icon(SmartNodeData data) {
        return data.stack();
    }

    /** 节点文字 = 行 label（配方/材料行的描述；物品节点为空不画） */
    @Override
    public String text(SmartNodeData data) {
        return data.label();
    }

    /** 材料叶子（流体/化学品）与展开节点走自绘路径，物品走通用图标。
     *  展开节点（S-52）自绘的原因：stack 恒空，文字回退版是宽矩形——用户定稿
     *  要"和其他节点一样的形状"（方框 + 像素角标，2026-09-18），详情在 tooltip */
    @Override
    public boolean customPaint(SmartNodeData data) {
        return !data.material().isEmpty() || data.kind() == NodeKind.EXPAND;
    }

    /** 数量角标：仅物品节点显示（配方/伪材料行不显示） */
    @Override
    public int badge(SmartNodeData data) {
        // 配方/伪材料节点不显示数量（原判定：label 空 = 物品节点才画角标）
        return data.label().isEmpty() ? data.amount() : 0;
    }

    /** 节点主色 = 节点种类色（NodeKind；每次建树现取，随配色主题走） */
    @Override
    public int color(SmartNodeData data) {
        return data.kind().color();
    }

    /** 外框形状（SPEC S-55）：客户端配置打开"菱形物品框"时，机器行以外的节点（物品/
     *  流体/化学品/展开节点）画菱形外框，机器行恒矩形；配置关（默认）= 全部方形 */
    @Override
    public boolean diamondFrame(SmartNodeData data) {
        return NodeGestures.diamondFrame(data, io.github.madoka520.ae2intelligence.config.ClientConfig.diamondItemFrames());
    }

    /** 分支导航列表只对分支类子行弹：配方/机器行（label+machines）的子行全是材料，
     *  悬停弹出"材料→材料"的无意义列表（2026-10-22 用户实锤）——排除之 */
    @Override
    public boolean childrenAreBranches(SmartNodeData data) {
        return data.label().isEmpty() || data.machines().isEmpty();
    }

    /** 多配方取景刻线：物品/材料节点的配方组数 > 1（hub/函数引用/材料多分支）。
     *  配方已定的形态全部豁免——样板覆盖（绿）、手动截断（金）、<b>选择已落地</b>（紫
     *  LOCKED 与品红函数引用，2026-10-20 用户定稿"已经指定了配方的节点不需要标识"，
     *  2026-12-11 补漏：函数引用节点 kind 先判 fn="r" 永远是 FUNCTION，按 kind 豁免
     *  漏掉它——选择落地后引用节点刻线残留，改为直接看 selectionLocked，天然涵盖
     *  LOCKED（其 kind 本就由 selectionLocked 推出））：多配方标记是噪音 */
    @Override
    public boolean bookmark(SmartNodeData data) {
        return data.branchGroups() > 1 && !data.selectionLocked()
                && data.kind() != NodeKind.PATTERN && data.kind() != NodeKind.TRUNCATED;
    }

    /** 行内选项 = 机器行槽位（图标+选中态；tag=MachineSlot 供点击事件回取） */
    @Override
    public List<TreeGraph.NodeOption> options(SmartNodeData data) {
        var options = new ArrayList<TreeGraph.NodeOption>(data.machines().size());
        for (MachineSlot slot : data.machines()) {
            options.add(new TreeGraph.NodeOption(slot.icon(), slot.selected(), slot));
        }
        return options;
    }

    /**
     * 机器行的行内图标是否可点选 = 机器级交互资格（{@link NodeGestures#machineSelectable}，S-43）：
     * <b>未选定的分支整行盖遮罩</b>（无色透明、不绘制，只拦点击）——机器照常悬浮展开、
     * tooltip 照常报出悬停的机器名，让人看清这个分支有哪些机器；但图标不可点、不可
     * 中键、无图标级悬停高亮；点击遮罩任意位置 = 选用此分支。分支选定后遮罩撤走，图标
     * 才是机器级入口（2026-12-13 用户定稿"未选择之前应该给节点区域加一层遮罩 点击遮罩
     * 就不会有任何问题了"）。
     */
    @Override
    public boolean optionsInteractive(SmartNodeData data) {
        return NodeGestures.machineSelectable(data);
    }

    /** 分支分组键 = 分支配方 id（同分支的机器行折叠为一组） */
    @Override
    public Object branchGroup(SmartNodeData data) {
        return data.branchRecipe();
    }

    // ---------- 实时回调（每次交互调用） ----------

    /** 材料自绘：键空间分派到 MaterialKinds 描述符（解析失败按物品图标兜底） */
    @Override
    public void paint(OwoUIDrawContext context, SmartNodeData data, int sx, int sy, int size, float zoom) {
        // 展开节点（S-52 分页）：像素角标居中——amount>0 = "…"（还有隐藏分支），
        // amount=0 = ∧（全部已显示的收起态）；角标色用比框线亮一档的青保辨识
        if (data.kind() == NodeKind.EXPAND) {
            int accent = UiStyle.loadingLine();
            int cx = sx + size / 2;
            int cy = sy + size / 2;
            if (data.amount() > 0) {
                for (int i = -1; i <= 1; i++) {
                    context.fill(cx + i * 5 - 1, cy - 1, cx + i * 5 + 1, cy + 1, accent);
                }
            } else {
                io.github.madoka520.ae2intelligence.client.ui.PixelShapes.line(context, cx - 4, cy + 2, cx, cy - 2, accent);
                io.github.madoka520.ae2intelligence.client.ui.PixelShapes.line(context, cx, cy - 2, cx + 4, cy + 2, accent);
            }
            return;
        }
        var spec = MaterialSpec.parse(data.material());
        if (spec == null) {
            // 材料规格解析失败：按物品图标兜底（与通用组件的物品路径同几何）
            var pose = context.pose();
            pose.pushPose();
            pose.translate(sx + iconPad(size, zoom), sy + iconPad(size, zoom), 0);
            pose.scale(zoom, zoom, 1);
            context.renderItem(data.stack(), 0, 0);
            pose.popPose();
            return;
        }
        // 键空间分派 → MaterialKinds 描述符（查看器渲染 + 手绘兜底都在描述符里）
        MaterialKinds.of(spec.kind()).paint(context, spec, sx, sy, size, zoom);
    }

    /** tooltip 统一在 NodeTooltip 构建（悬停机器选项时附带该机器信息） */
    @Override
    public List<Component> tooltip(SmartNodeData data,
                                   @Nullable TreeGraph.NodeOption hoveredOption) {
        return NodeTooltip.build(data, hoveredOption != null ? (MachineSlot) hoveredOption.tag() : null);
    }

    /** 双击资格委托 NodeGestures（点击行为与 tooltip 提示同一权威） */
    @Override
    public boolean doubleClickCapable(SmartNodeData data) {
        return NodeGestures.doubleClickCapable(data);
    }

    /** 节点身份：物品/材料 = 身份键；化学品配方行 = 键#配方id（详见体内注释） */
    @Override
    public String nodeId(SmartNodeData data) {
        // 点击身份：物品/材料 = 身份键；化学品配方机器行 = 键 + 配方 id
        // （机器行的物品图标相同（如发射器），不拼配方 id 会把不同行误判为同一节点）。
        // 后缀只给机器行（材料为空的行）——材料定义节点（单配方/已选配方时 recipeId
        // 是 chem id）若也拼后缀，与引用节点的裸键对不上，函数跳转会静默找不到定义
        return ChemRecipeIds.is(data.recipeId()) && data.material().isEmpty()
                ? data.key() + "#" + data.recipeId()
                : data.key();
    }

    /** 函数定义框（S-42）：fn="d" 的节点，其子树画在定义框里（同类型物品只在此展开） */
    @Override
    public boolean boxed(SmartNodeData data) {
        return "d".equals(data.fn());
    }

    // S-51 折叠机制已撤销并整删（2026-09-18，历史见 AGENTS"多分支收纳"条）：
    // 材料恒随分支显示，多分支收纳由 S-52 分页接管（服务端 MAX_BRANCHES=5）


    // ---------- 辅助 ----------

    /** 图标在方框内沿的居中内边距（16px 图标 × zoom，内沿宽 = size-1）。
     *  floor 取整：zoom 已量化（16×zoom = 整数像素），原点也落整数像素，
     *  分数原点会让贴图采样外溢 1px 压到边框描边 */
    private static float iconPad(int size, float zoom) {
        return (int) ((size - 1 - 16 * zoom) / 2.0);
    }
}

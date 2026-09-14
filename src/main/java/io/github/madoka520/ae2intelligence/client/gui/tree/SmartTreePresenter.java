package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.client.gui.browser.MaterialKinds;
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

    /** 材料叶子（流体/化学品）走自绘路径，物品走通用图标 */
    @Override
    public boolean customPaint(SmartNodeData data) {
        return !data.material().isEmpty();
    }

    /** 数量角标：仅物品节点显示（配方/伪材料行不显示） */
    @Override
    public int badge(SmartNodeData data) {
        // 配方/伪材料节点不显示数量（原判定：label 空 = 物品节点才画角标）
        return data.label().isEmpty() ? data.amount() : 0;
    }

    /** 节点主色 = 节点种类色（NodeKind） */
    @Override
    public int color(SmartNodeData data) {
        return data.kind().color;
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

    /** 分支分组键 = 分支配方 id（同分支的机器行折叠为一组） */
    @Override
    public Object branchGroup(SmartNodeData data) {
        return data.branchRecipe();
    }

    // ---------- 实时回调（每次交互调用） ----------

    /** 材料自绘：键空间分派到 MaterialKinds 描述符（解析失败按物品图标兜底） */
    @Override
    public void paint(OwoUIDrawContext context, SmartNodeData data, int sx, int sy, int size, float zoom) {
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

    /**
     * 子树默认折叠（2026-09-14 用户定稿并澄清"不是节点不能展开，是底下的子节点
     * 不能展开"）：只折多配方 hub（NodeKind.HUB = 有子行且未选配方的物品/材料节点），
     * 折叠下移一层——配方分支行（机器行）照常显示，收起的是各分支行的材料子树；
     * 机器行自身子节点再多也不折（那是同一条配方的输入）；单配方/已锁定节点只有
     * 一条分支，天然不命中。纯视图层，手动展开经 TreeGraph 折叠集合记忆
     */
    @Override
    public boolean collapseChildrenByDefault(SmartNodeData data, int childCount) {
        return data.kind() == NodeKind.HUB && childCount > BRANCH_COLLAPSE_THRESHOLD;
    }

    /** 折叠态悬停提示：分支行可见、其材料层收起，怎么展开 */
    @Override
    public List<Component> collapsedHint(SmartNodeData data, int hiddenChildCount) {
        return List.of(
                Component.literal("分支材料已收起（" + hiddenChildCount + " 条配方分支）")
                        .withStyle(net.minecraft.ChatFormatting.GRAY),
                Component.literal("[左键] 展开各分支的材料")
                        .withStyle(net.minecraft.ChatFormatting.YELLOW));
    }

    /** 子树默认折叠的分支数阈值（超过才折；用户口径"超过 5 个"） */
    private static final int BRANCH_COLLAPSE_THRESHOLD = 5;


    // ---------- 辅助 ----------

    /** 图标在方框内沿的居中内边距（16px 图标 × zoom，内沿宽 = size-1）。
     *  floor 取整：zoom 已量化（16×zoom = 整数像素），原点也落整数像素，
     *  分数原点会让贴图采样外溢 1px 压到边框描边 */
    private static float iconPad(int size, float zoom) {
        return (int) ((size - 1 - 16 * zoom) / 2.0);
    }
}

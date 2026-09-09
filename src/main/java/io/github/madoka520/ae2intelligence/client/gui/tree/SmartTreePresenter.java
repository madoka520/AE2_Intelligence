package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.client.gui.browser.MaterialKinds;
import io.github.madoka520.ae2intelligence.client.gui.widget.TreeGraph;
import io.github.madoka520.ae2intelligence.crafting.ChemRecipeIds;
import io.github.madoka520.ae2intelligence.crafting.MaterialSpec;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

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

    @Override
    public String text(SmartNodeData data) {
        return data.label();
    }

    @Override
    public boolean customPaint(SmartNodeData data) {
        return !data.material().isEmpty();
    }

    @Override
    public int badge(SmartNodeData data) {
        // 配方/伪材料节点不显示数量（原判定：label 空 = 物品节点才画角标）
        return data.label().isEmpty() ? data.amount() : 0;
    }

    @Override
    public int color(SmartNodeData data) {
        return data.kind().color;
    }

    @Override
    public List<TreeGraph.NodeOption> options(SmartNodeData data) {
        var options = new ArrayList<TreeGraph.NodeOption>(data.machines().size());
        for (MachineSlot slot : data.machines()) {
            options.add(new TreeGraph.NodeOption(slot.icon(), slot.selected(), slot));
        }
        return options;
    }

    @Override
    public Object branchGroup(SmartNodeData data) {
        return data.branchRecipe();
    }

    // ---------- 实时回调（每次交互调用） ----------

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

    @Override
    public List<Component> tooltip(SmartNodeData data,
                                   @Nullable TreeGraph.NodeOption hoveredOption) {
        return NodeTooltip.build(data, hoveredOption != null ? (MachineSlot) hoveredOption.tag() : null);
    }

    @Override
    public boolean doubleClickCapable(SmartNodeData data) {
        return NodeGestures.doubleClickCapable(data);
    }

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


    // ---------- 辅助 ----------

    /** 图标在方框内沿的居中内边距（16px 图标 × zoom，内沿宽 = size-1）。
     *  floor 取整：zoom 已量化（16×zoom = 整数像素），原点也落整数像素，
     *  分数原点会让贴图采样外溢 1px 压到边框描边 */
    private static float iconPad(int size, float zoom) {
        return (int) ((size - 1 - 16 * zoom) / 2.0);
    }
}

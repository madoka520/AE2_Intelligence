package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.crafting.ChemRecipeIds;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.MachineSlot;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData;

/**
 * 节点手势资格的单一权威：哪个节点允许哪些手势（拉黑/双击/选分支），
 * 点击行为（{@link NodeClicks}）、双击资格（{@link SmartTreePresenter}）与
 * tooltip 操作提示（{@link NodeTooltip}）共同消费——防止两处各算一份漂移
 * （历史上 tooltip 的双击提示条件与实际可双击条件就不一致过）。
 */
final class NodeGestures {

    /** 工具类只放静态成员，禁止实例化 */
    private NodeGestures() {
    }

    /** 中键拉黑机器资格：机器行（图标悬停时中键由监听者拿到具体选项，TREE_SPEC S-20） */
    static boolean machineBlacklistable(SmartNodeData data) {
        return !data.machines().isEmpty();
    }

    /**
     * 中键拉黑机器资格（物品节点形态，TREE_SPEC S-20 2026-12-11）：单配方组物品节点
     * 自带 recipeId（singleNode 快捷形态）——中键拉黑<b>该配方</b>（与机器行同键的机器
     * 黑名单），不再落物品黑名单。单候选场景"拉黑这台机器"的手势天然对准物品节点
     * （用户实锤"对单机器的节点拉黑机器只会拉黑节点"）；拉黑后物品失去唯一候选
     * 塌缩为终端叶子属预期级联。物品黑名单通道保留：hub/叶子中键或 Shift+左键。
     */
    static boolean singleRecipeMachineBlacklist(SmartNodeData data) {
        return data.label().isEmpty() && data.kind() != NodeKind.FUNCTION
                && data.recipeId() != null;
    }

    /** 中键/Shift+左键拉黑资格：仅物品节点（配方/材料叶子是展示层，不参与拉黑）；
     *  函数引用节点除外——它指向共享定义，在引用处拉黑语义混乱 */
    static boolean blacklistable(SmartNodeData data) {
        return data.label().isEmpty() && data.kind() != NodeKind.FUNCTION;
    }

    /** 右键截断资格：物品节点（样板覆盖态除外——右键是展开/收起子树）与非物品材料
     *  节点（材料截断同一语义、同一记忆集合）；展开/函数引用节点各有专属右键语义。
     *  与 {@link NodeClicks#onNodeRightClick} 的实际触达面一致（机器行/配方节点 label
     *  非空且无材料字段，天然排除） */
    static boolean truncatable(SmartNodeData data) {
        return (data.label().isEmpty() || !data.material().isEmpty())
                && data.kind() != NodeKind.EXPAND
                && data.kind() != NodeKind.FUNCTION
                && !data.patternCovered();
    }

    /**
     * 双击进样板编辑资格：任意物品节点（hub/样板覆盖态也行——配方由服务端按
     * "选择记忆 > 首条收割配方 > 原版兜底"解析）；带配方的材料节点与化学品配方机器行同享。
     * 机器图标、分支节点（label 节点）永远不构成双击。
     * 例外：已知配方为<b>合成</b>的物品节点（recipeId 非空且非处理配方）不构成双击——
     * 样板编辑一律拒绝合成配方（批量生成负责），有提示就是"点了没反应"（生物燃料案例）。
     */
    static boolean doubleClickCapable(SmartNodeData data) {
        if (data.kind() == NodeKind.FUNCTION) {
            return false;   // 引用节点左键 = 跳转定义，不进双击窗口（挂起会拖慢跳转 400ms）
        }
        boolean labelNode = !data.label().isEmpty();
        if (!labelNode) {
            return data.recipeId() == null || data.processingRecipe();
        }
        return (!data.material().isEmpty() && data.recipeId() != null)
                || ChemRecipeIds.is(data.recipeId());
    }

    /** 左键选用分支资格：分支节点（带配方标记、无机器行——机器行走图标点选） */
    static boolean branchSelectable(SmartNodeData data) {
        return data.pickParentItemId() != null && data.branchRecipe() != null
                && data.machines().isEmpty();
    }

    /**
     * 机器图标左键 = 机器级选择的资格（TREE_SPEC S-43，2026-12-11 用户定稿两层入口分开）：
     * 单配方组（无分支可选，图标直接是机器级入口）或分支已选定（#sel 指向本行——
     * TreeEntries 构建时已把配方级/机器级命中的槽标 selected，任一槽选中即本行已选）。
     * 多机器行未选分支时图标点击<b>无动作</b>——选分支的入口 = 框空白首击。
     * 点击行为（{@link NodeClicks}）与 tooltip 选用提示共同消费，NEVER 漂移。
     */
    static boolean machineSelectable(SmartNodeData data) {
        if (data.pickParentItemId() == null) {
            return false;
        }
        if (data.singleRecipeGroup()) {
            return true;
        }
        for (var slot : data.machines()) {
            if (slot.selected()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 机器行框空白左键 = 选用该配方的资格（S-43 两层入口的另一侧）：多配方父下的
     * 机器行（单配方组框空白无事件）。未选分支时这是<b>唯一的</b>分支选择入口
     * （机器图标点击无动作），tooltip 引导提示随本资格出现。
     */
    static boolean recipeSelectable(SmartNodeData data) {
        return !data.label().isEmpty() && !data.machines().isEmpty()
                && data.pickParentItemId() != null && !data.singleRecipeGroup();
    }

    /**
     * 机器槽中键拉黑的键（TREE_SPEC S-20 2026-12-13 改版）：<b>槽图标的机器物品 id</b>
     * ——拉黑的是那台机器（拉黑熔炉后熔炼分支保留高炉等其它机器），而不是配方 id
     * （旧键会连分支一起拉黑，用户实锤"拉黑的实际上是当前分支而机器没被拉黑"；
     * 黑名单弹窗按物品渲染，配方 id 解析不出物品也显示不对）。无图标槽退回原键
     * （配方路径槽的配方 id）兜底。
     */
    static String machineBlacklistKey(MachineSlot slot) {
        if (!slot.icon().isEmpty()) {
            var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(slot.icon().getItem());
            if (id != null) {
                return id.toString();
            }
        }
        return slot.key();
    }
}

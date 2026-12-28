package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.client.gui.tree.records.NodeKind;
import io.github.madoka520.ae2intelligence.crafting.ChemRecipeIds;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.MachineSlot;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData;

/**
 * 节点手势资格的单一权威：哪个节点允许哪些手势（拉黑/双击/选分支），
 * 点击行为（{@code NodeClicks}）、双击资格（{@link SmartTreePresenter}）与
 * tooltip 操作提示（{@link NodeTooltip}）共同消费——防止两处各算一份漂移
 * （历史上 tooltip 的双击提示条件与实际可双击条件就不一致过）。
 */
public final class NodeGestures {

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
    public static boolean singleRecipeMachineBlacklist(SmartNodeData data) {
        return data.label().isEmpty() && data.kind() != NodeKind.FUNCTION
                && data.recipeId() != null;
    }

    /** 中键/Shift+左键拉黑资格：仅物品节点（配方/材料叶子是展示层，不参与拉黑）；
     *  函数引用节点除外——它指向共享定义，在引用处拉黑语义混乱 */
    public static boolean blacklistable(SmartNodeData data) {
        return data.label().isEmpty() && data.kind() != NodeKind.FUNCTION;
    }

    /** 右键截断资格：物品节点（样板覆盖态除外——右键是展开/收起子树）与非物品材料
     *  节点（材料截断同一语义、同一记忆集合）；展开/函数引用节点各有专属右键语义。
     *  与 {@code NodeClicks#onNodeRightClick} 的实际触达面一致（机器行/配方节点 label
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
        if (data.kind() == NodeKind.UNLOADED) {
            return false;   // 未加载节点左键 = 加载，立即送达（S-58）；子树没算，无可编码的配方
        }
        boolean labelNode = !data.label().isEmpty();
        if (!labelNode) {
            return data.recipeId() == null || data.processingRecipe();
        }
        return (!data.material().isEmpty() && data.recipeId() != null)
                || ChemRecipeIds.is(data.recipeId());
    }

    /** 左键选用分支资格：分支节点（带配方标记、无机器行——机器行走图标点选） */
    public static boolean branchSelectable(SmartNodeData data) {
        return data.pickParentItemId() != null && data.branchRecipe() != null
                && data.machines().isEmpty();
    }

    /**
     * 左键加载资格（TREE_SPEC S-58）：未加载节点——左键 = C2S ExpandNode 请求服务端算出
     * 它的子树。右键截断/中键拉黑照常（{@link #truncatable}/{@link #blacklistable}），
     * 那正是"移除没用的分支给预算腾地方"的手段
     */
    public static boolean expandable(SmartNodeData data) {
        return data.kind() == NodeKind.UNLOADED;
    }

    /**
     * 菱形外框资格（TREE_SPEC S-55）：客户端配置"菱形物品框"打开时，机器行以外的节点
     * （物品/流体/化学品/展开节点）画菱形，机器行恒矩形；配置关（默认）= 全部方形。
     *
     * @param enabled 客户端配置 diamondItemFrames 的当前值
     */
    static boolean diamondFrame(SmartNodeData data, boolean enabled) {
        return enabled && data.machines().isEmpty();
    }

    /**
     * 机器级交互资格（机器图标左键选用 / 中键拉黑，TREE_SPEC S-43）：<b>父节点已带
     * recipeId</b>（{@code singleRecipeGroup}）——树已收拢到该分支，或物品本来就只有
     * 一个配方组；两种情况都没有分支可选，机器图标才是机器级入口。
     * <p>
     * 未选分支的机器行<b>整行盖遮罩</b>（无色透明、不绘制——经
     * {@code SmartTreePresenter.optionsInteractive} 注入）：机器照常悬浮展开、tooltip 照常
     * 报出悬停的机器名，让人看清这个分支有哪些机器，但图标左键/中键一律不响应、无
     * 图标级悬停高亮；点击遮罩任意位置 = 选用此分支（见 {@link #recipeSelectable}）。
     * <p>
     * <b>NEVER 用"任一槽 selected"判分支已选</b>（2026-12-13 用户实锤"没选择分支的
     * 时候还是可以交互"）：{@code TreeEntries.machineSlots} 对<b>单配方引用行</b>的全部槽
     * 恒标 selected（onlyMachine 默认选用——只有一条熔炼配方、框里却并列多台熔炉的行），
     * 多分支 hub 下这种未选分支的行照样全亮；拿槽位选中态判，会把它放进机器级——
     * 点图标 = 本地翻机器高亮 + 服务端把分支和机器一起写进记忆并重发整棵树，而
     * 客户端按"纯本地不重发"处理，没有任何视口准备 → 视图错乱。
     * 点击行为（{@code NodeClicks}）与 tooltip 提示共同消费，NEVER 漂移。
     */
    public static boolean machineSelectable(SmartNodeData data) {
        return data.pickParentItemId() != null && data.singleRecipeGroup();
    }

    /**
     * 机器行"点击 = 选用该配方"的资格（S-43 的分支选择入口）：多分支父下的机器行
     * （单配方组框空白无事件）。未选分支时整行盖着遮罩，这是<b>唯一</b>的分支选择
     * 入口（遮罩任意位置可点；机器图标不响应），tooltip 引导提示随本资格出现。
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
    public static String machineBlacklistKey(MachineSlot slot) {
        if (!slot.icon().isEmpty()) {
            var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(slot.icon().getItem());
            if (id != null) {
                return id.toString();
            }
        }
        return slot.key();
    }
}

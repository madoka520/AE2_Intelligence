package io.github.madoka520.ae2intelligence.client.gui.tree.records;

import io.github.madoka520.ae2intelligence.client.gui.tree.NodeKind;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.MachineSlot;

/**
 * 树节点的业务视图模型（原 TreeGraphComponent.Entry 抽出，通用树组件只把它当不透明数据）：
 * 行数据 + 查看器增强 + 点选标记 + 组装时算好的节点种类。
 * <p>
 * 呈现与事件语义的分派在 {@link SmartTreePresenter}（怎么画/什么手势可用）与
 * {@link NodeClicks}（点击发什么载荷）。
 */
public record SmartNodeData(int depth, ItemStack stack,
                            @Nullable ResourceLocation branchRecipe, @Nullable ResourceLocation recipeId,
                            boolean truncated, boolean cycle, boolean blacklisted, String inputsSummary,
                            int amount, @Nullable String pickParentItemId, boolean selectionLocked,
                            boolean processingRecipe, boolean patternCovered, boolean patternCollapsed,
                            String label, List<MachineSlot> machines, String material, String fn,
                            boolean singleRecipeGroup, int expandShown, String key, NodeKind kind) {

    /**
     * @param stack            物品图标（材料叶子为空 → 走 Presenter 自绘）
     * @param branchRecipe     多配方物品的一条分支配方（父为 hub），左键点击则为父物品选用本分支
     * @param recipeId         本节点配方（非合成配方/化学品合成 id）
     * @param truncated        截断：右键展开/收起子树
     * @param cycle            环（上层已出现）
     * @param blacklisted      黑名单（树上不会出现，仅语义完整）
     * @param inputsSummary    配方材料摘要（tooltip 兜底展示）
     * @param amount           右下角产物数量角标
     * @param pickParentItemId 非空 = 本节点可为该父（物品 id 或材料 id）选用配方/机器
     * @param selectionLocked  本物品/材料已手动锁定配方（树已收拢为单分支），左键点击恢复全展开
     * @param processingRecipe 本节点配方为非合成配方（熔炼/切石等）→ 双击可编辑处理样板
     * @param patternCovered   网络已有此物品的配方样板（右键展开/收起子树）
     * @param patternCollapsed 因样板覆盖而折叠：绿色显示、不展开子树（右键展开）
     * @param label            非空 = 配方/方式节点（「工作台」「水晶装配器」…）或材料叶子（流体/化学品）：
     *                         无物品图标，按对应形态渲染
     * @param machines         此材料组合的全部可用机器（多机器并列渲染，点击图标选用）
     * @param material         非空 = 非物品材料叶子（"键空间:id 数量"，见 MaterialSpec）
     * @param fn               函数折叠标记（S-42）："r" 引用节点（左键跳转定义）/ "d" 定义框（子树画在框里）
     * @param singleRecipeGroup 父物品/材料当前只有一个（或已选定的）配方组（父节点带 recipeId）——
     *                         没有配方可选，机器图标直接是机器级选择，空白点击无事件（S-43 例外）
     * @param expandShown     展开节点（EXPAND）专用：本节点之前可见的兄弟分支数（其余节点 0）——
     *                         tooltip 判定收起提示用（可见数已到首页下限 5 时右键无效，不承诺）
     * @param key              身份键（组装时一次算好：物品节点 = 物品 id，材料节点 = 材料键）——
     *                         截断/选择/解锁/拉黑/双击判定统一用它，不再各处重推
     * @param kind             节点种类（组装时按行数据 + 选择记忆 + 子行结构判定，状态色/提示的单一权威）
     */
    public SmartNodeData {
    }
}

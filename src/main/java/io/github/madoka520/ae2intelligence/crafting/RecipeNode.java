package io.github.madoka520.ae2intelligence.crafting;

import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;

/**
 * 合成树节点：一个产物物品，或产物与材料之间的"配方 / 方式"层（机器行），或材料叶子。
 * 创建统一走 {@link RecipeTreeResolver} 的节点工厂（代替十二个参数的裸构造器），解析逻辑不直接 new。
 */
public final class RecipeNode {
    public final ItemStack output;
    /** 该节点的展开配方（多配方物品为 null，各分支见子节点） */
    public final ResourceLocation recipeId;
    /** 本节点挂在父物品的哪条配方分支下 */
    public final ResourceLocation branchRecipe;
    /** 父配方消耗本物品的数量（如工作台用 4 块木板 → 木板节点 amount=4；根节点=1） */
    public final int amount;
    /** 本节点的配方是否为非合成配方（熔炼/切石等 → 对应处理样板） */
    public final boolean processing;
    public final boolean truncated;
    public final boolean cycle;
    public final boolean blacklisted;
    public final String inputsSummary;
    /** 网络已有此物品的配方样板（节点带样板语义：右键可展开/收起子树） */
    public final boolean patternCovered;
    /** 因网络已有样板而折叠（绿色，不展开子树）；covered 但被手动展开时为 false */
    public final boolean patternCollapsed;
    /** 非空 = 配方/方式节点（「工作台」「水晶装配器」…）或材料叶子（流体/化学品）：无物品图标，按材料形态渲染 */
    public final String label;
    /** 非空 = 非物品材料节点（流体/化学品，见 {@link MaterialSpec}）：按键空间渲染/编码/截断 */
    public MaterialSpec material;
    /** 此配方可用的机器（材料完全一致的候选集合，"配方id@类型uid" 引用；玩家在节点内点选机器） */
    public final List<String> machines = new ArrayList<>();
    public final List<RecipeNode> children = new ArrayList<>();
    /**
     * 函数折叠标记："r" = 同类型引用节点（S-42，子树不在此展开，指向首次出现处）、"d" = 函数定义
     * （本棵树内首次完整展开，客户端在其子树外画定义框）、"f" = 未加载节点（S-58，子树没算，左键加载）、"" = 普通节点。
     */
    public String fn = "";
    /** 配方组数（同材料去重后的分组数；>1 = 多配方，即使是引用节点客户端也画左侧书签竖条） */
    public int branchGroups = 0;

    RecipeNode(ItemStack output, @Nullable ResourceLocation recipeId, ResourceLocation branchRecipe, int amount,
         boolean processing, boolean truncated, boolean cycle, boolean blacklisted,
         boolean patternCovered, boolean patternCollapsed, String label, String inputsSummary) {
        this.output = output;
        this.recipeId = recipeId;
        this.branchRecipe = branchRecipe;
        this.amount = amount;
        this.processing = processing;
        this.truncated = truncated;
        this.cycle = cycle;
        this.blacklisted = blacklisted;
        this.inputsSummary = inputsSummary;
        this.patternCovered = patternCovered;
        this.patternCollapsed = patternCollapsed;
        this.label = label;
    }
}

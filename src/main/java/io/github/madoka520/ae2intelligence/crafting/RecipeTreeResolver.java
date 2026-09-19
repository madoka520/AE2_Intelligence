package io.github.madoka520.ae2intelligence.crafting;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeManager;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import io.github.madoka520.ae2intelligence.crafting.records.ResolverResult;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;

/**
 * 合成树引擎：多配方展开 + 可选的配方手动指定。
 * <p>
 * 物品有多条可用配方时，每条配方各成一条分支同时出现在树上
 * （子节点携带 branchRecipe 标记其所属分支）。环剪枝、黑名单、
 * 模组屏蔽、模组亲和排序与截断逻辑不变。带节点总量预算防止组合爆炸。
 * <p>
 * {@code selections} 指定了某物品的配方时，该物品只按指定配方展开（单分支）；
 * {@code multiRecipes} 收集解析途中遇到的多配方物品及其全部候选配方，
 * 供客户端弹出的配方选择器使用（选择生效后分支收拢，但仍能换回来）。
 */
public final class RecipeTreeResolver {

    /** 每个物品最多展开的配方分支数（S-52 首页 5 条——2026-09-18 用户定稿
     *  "超过 5 个配方分支隐藏其余的，出现展开/收起分支按钮"；旧值 8 作废） */
    private static final int MAX_BRANCHES = 5;
    /** 整棵树的节点预算 */
    private static final int NODE_BUDGET = 2000;
    /** 递归深度硬上限（也是"依次截断"的满展开值） */
    public static final int MAX_DEPTH = 16;

    /** 一条候选配方（id + 输入摘要），给客户端选择器展示 */
    public record RecipeOption(ResourceLocation recipeId, String summary) {
    }

    /**
     * 外部配方（客户端经查看器 EMI/JEI 收割的任意模组机器配方）；category = 查看器分类 uid
     * （客户端查机器名/图标用）；fluidInputs = 流体输入（每条 "流体id 毫桶数"，AE2 一等流体材料，
     * 树上挂流体叶子、处理样板可直接编码）；chemicalInputs = 气体等化学品输入（每条 "键 数量"，
     * 键 = EMI 注册 id / JEI 显示名——树上挂化学品叶子作诚实标注，AE2 样板无法编码）
     */
    public record ExternalRecipe(String outputItemId, int outputCount, List<ItemStack> inputs, String category,
                                 List<String> fluidInputs, List<String> chemicalInputs) {
    }

    /**
     * 树节点：一个产物物品，或产物与材料之间的"配方/方式"层（机器行/「水」叶子）。
     * 各字段的语义见上方声明注释；创建统一走下方的节点工厂
     * （{@link #node}/{@link #labelled}/{@link #collapsed}/{@link #leaf}），
     * 解析逻辑不直接 new，避免十三个布尔参数的裸构造器。
     */

    // ---------- 节点工厂：各创建场景的自描述入口（代替十三个布尔参数的裸构造器） ----------

    /** 展开节点：配方已确定（单组或 hub），无截断/环/黑名单标记 */
    private static RecipeNode node(ItemStack output, @Nullable ResourceLocation recipeId, ResourceLocation branchRecipe,
                             int amount, boolean processing, boolean patternCovered) {
        return new RecipeNode(output, recipeId, branchRecipe, amount, processing, false, false, false,
                patternCovered, false, "", "");
    }

    /** 配方/方式节点（带机器列表）或伪材料叶子（「水」）：按文字标签渲染 */
    private static RecipeNode labelled(ItemStack icon, @Nullable ResourceLocation recipeId, ResourceLocation branchRecipe,
                                 String label, String inputsSummary) {
        return new RecipeNode(icon, recipeId, branchRecipe, 1, false, false, false, false,
                false, false, label, inputsSummary);
    }

    /** "展开更多配方"节点（S-52 分页）：fn="x"，label 提示剩余条数，amount=剩余数 */
    private static RecipeNode expandMore(int remaining) {
        // remaining == 0 = 全部已显示（amount 0），节点转为收起入口（右键收回）——
        // 2026-09-18 用户定稿"展开/隐藏分支按钮"常驻：旧版全显后节点消失，测试期
        // 残留的大额 branchExpands 记忆把"超过 5 条全部显示"永久钉死且无法收回，实锤
        RecipeNode node = new RecipeNode(ItemStack.EMPTY, null, null, remaining,
                false, false, false, false, false, false,
                remaining > 0 ? "…还有 " + remaining + " 条配方" : "已显示全部分支", "");
        node.fn = "x";
        return node;
    }

    /**
     * S-52 分支分页的<b>单一权威</b>：按记忆算可见分支数并在截断/全显超页时挂
     * 展开/收起按钮。物品（doResolve）与材料（materialNode）两条解析路径共用——
     * "多配方分支"是同一个概念，分页策略必须一处实现（2026-09-18 实锤：曾只加
     * 物品路径，化学品材料节点超 5 条全显——同构靠纪律维持必失手，靠结构才可靠）。
     *
     * @param total      全部分支数
     * @param remembered 记忆的展开量（null = 未展开过，按首页 MAX_BRANCHES）
     * @param emit       分支发射器（对 0..可见数-1 逐条调用；返回 null 的条目跳过——
     *                   预算耗尽等场景）
     * @param children   挂按钮的子列表（物品 hub / 材料节点）
     */
    private static void paginateBranches(int total, Integer remembered,
                                         java.util.function.IntFunction<RecipeNode> emit,
                                         List<RecipeNode> children) {
        int shown = Math.min(total, Math.max(MAX_BRANCHES, remembered == null ? MAX_BRANCHES : remembered));
        for (int i = 0; i < shown; i++) {
            RecipeNode branch = emit.apply(i);
            if (branch != null) {
                children.add(branch);
            }
        }
        if (total > shown) {
            children.add(expandMore(total - shown));
        } else if (total > MAX_BRANCHES) {
            // 全部已显示且仍超首页：保留按钮作收起入口（fn="x" amount=0）
            children.add(expandMore(0));
        }
    }

    /** 截断的非物品材料叶子（金色，label=键 门控展示层；material 字段由调用方补上） */
    private static RecipeNode truncatedMaterial(String key) {
        return new RecipeNode(ItemStack.EMPTY, null, null, 1, false, true, false, false,
                false, false, key, "");
    }

    /** 网络已有样板而折叠的绿色节点（不展开子树） */
    private static RecipeNode collapsed(ItemStack stack, ResourceLocation branchRecipe, int amount) {
        return new RecipeNode(stack, null, branchRecipe, amount, false, false, false, false,
                true, true, "", "");
    }

    /** 终止叶子：截断 / 环 / 黑名单 / 无配方原料 */
    private static RecipeNode leaf(ItemStack stack, ResourceLocation branchRecipe, int amount,
                             boolean truncated, boolean cycle, boolean blacklisted) {
        return new RecipeNode(stack, null, branchRecipe, amount, false, truncated, cycle, blacklisted,
                false, false, "", "");
    }

    /**
     * 一次解析内不变的用户决策与递归状态（代替原先层层透传的十余个长参数链）。
     * 配方数据本身不在其中——{@link RecipeSource} 已在解析器构造时捕获。
     */
    private static final class Params {
        final Set<Item> truncations;
        /** 截断的材料键（自描述形态 "键空间:id"，与物品截断同一语义：命中即金色叶子不展开） */
        final Set<String> materialTruncations;
        final Set<Item> blacklist;
        /** 机器黑名单（机器键 = 配方 id 或工作台位物品 id，TREE_SPEC S-20）：命中的候选不进树 */
        final Set<String> machineBlacklist;
        final Set<String> bannedMods;
        final Map<Item, ResourceLocation> selections;
        /** 材料的配方选择（自描述材料键 → 选中配方；多配方材料收拢到选中分支，与物品选择同构） */
        final Map<String, ResourceLocation> materialSelections;
        final Map<Item, List<RecipeOption>> multiRecipes;
        /** 配方分支展开量（S-52 分页）：物品 → 可见分支数；未展开的按 MAX_BRANCHES 截断 */
        final Map<Item, Integer> branchExpands;
        /** 配方分支展开量（材料自描述键 → 可见数）：化学品材料节点的分页同款（2026-09-18 补） */
        final Map<String, Integer> materialBranchExpands;
        /** 递归路径上的物品（环检测；进入时加入、离开时移除） */
        final LinkedHashSet<Item> visiting = new LinkedHashSet<>();
        /** 递归路径上的材料键（材料空间的环检测，如 自增殖化学品配方） */
        final LinkedHashSet<String> visitingMaterials = new LinkedHashSet<>();

        Params(Set<Item> truncations, Set<String> materialTruncations, Set<Item> blacklist,
               Set<String> machineBlacklist, Set<String> bannedMods,
               Map<Item, ResourceLocation> selections,
               Map<String, ResourceLocation> materialSelections,
               Map<Item, List<RecipeOption>> multiRecipes,
               Map<Item, Integer> branchExpands,
               Map<String, Integer> materialBranchExpands) {
            this.truncations = truncations;
            this.materialTruncations = materialTruncations;
            this.blacklist = blacklist;
            this.machineBlacklist = machineBlacklist;
            this.bannedMods = bannedMods;
            this.selections = selections;
            this.materialSelections = materialSelections;
            this.multiRecipes = multiRecipes;
            this.branchExpands = branchExpands;
            this.materialBranchExpands = materialBranchExpands;
        }
    }

    private int nodeCount = 0;
    /** 函数折叠（S-42）：本棵树已完整展开过的物品（第二次及以后的出现 → 引用节点）、
     *  出现过引用的物品（收尾回填定义框标记）、物品 → 定义节点（回填用） */
    private final java.util.Set<Item> expandedOnce = new java.util.HashSet<>();
    private final java.util.Set<Item> refItems = new java.util.HashSet<>();
    private final java.util.Map<Item, RecipeNode> defNodes = new java.util.HashMap<>();
    /** 函数折叠（材料通道，键 = 自描述材料键）：与物品通道完全对称——化学品链
     *  （氢气/硫酸…）在多个父配方下重复出现时同样折叠为 定义框 + 引用节点 */
    private final java.util.Set<String> expandedMaterials = new java.util.HashSet<>();
    private final java.util.Set<String> refMaterials = new java.util.HashSet<>();
    private final java.util.Map<String, RecipeNode> defMaterialNodes = new java.util.HashMap<>();
    /** 候选配方溯源（原版索引 + EMI 外部配方 + 机器/标签代表选择） */
    private RecipeSource source;
    /** 材料配方（客户端收割的"产出材料"的机器配方），键空间 → 材料键 → 配方列表；材料叶子上溯展开用 */
    private Map<String, Map<String, List<MaterialRecipeDef>>>
            materialRecipes = Map.of();
    /** 网络样板状态：covered = 网络已有样板产出的物品；expanded = 用户手动展开的覆盖 */
    private PatternState patterns = PatternState.EMPTY;

    /**
     * 网络样板状态。covered 中的物品默认折叠为绿色节点（不展开子树），
     * expanded 中的物品虽被样板覆盖但按用户要求正常展开（右键可再收起）。
     */
    public record PatternState(Set<Item> covered, Set<Item> expanded) {
        public static final PatternState EMPTY = new PatternState(Set.of(), Set.of());

        /** 该物品是否应折叠为绿色节点（有样板覆盖且未被手动展开） */
        public boolean collapses(Item item) {
            return this.covered.contains(item) && !this.expanded.contains(item);
        }

        /** 网络是否已有该物品的样板（节点语义与展开与否无关） */
        public boolean isCovered(Item item) {
            return this.covered.contains(item);
        }
    }

    /** 便捷重载：满深度展开、不考虑网络样板状态（/ae2int tree 指令打印树用） */
    public static ResolverResult resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                                 Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods,
                                 Map<Item, ResourceLocation> selections,
                                 Map<Item, List<RecipeOption>> multiRecipes,
                                 Map<Item, List<ExternalRecipe>> externalRecipes) {
        return resolve(recipes, registryAccess, target, truncations, Set.of(), blacklist, Set.of(),
                bannedMods, selections, Map.of(), multiRecipes, externalRecipes, Map.of(),
                PatternState.EMPTY, Map.of(), Map.of());
    }

    /**
     * 一次解析的结果：主树根 + 独立的函数定义组。
     * definitions = 被引用过的物品的定义子树（fn="d"，不挂在主树上——主树里该物品的
     * 所有出现都是引用节点 fn="r"，定义组独立渲染，见 TREE_SPEC S-42）。
     */

    /**
     * 完整入口：构建独立解析器（每次调用互不影响）并解析目标物品的合成树。
     *
     * @param truncations          按物品的手动截断集合（命中即金色截断叶子）
     * @param materialTruncations  按材料键（自描述形态）的手动截断集合（与物品截断同一记忆存储）
     * @param blacklist            物品黑名单（部件 + 全局配置合并后的生效集合）
     * @param machineBlacklist     机器黑名单（机器键集合，TREE_SPEC S-20：命中的候选不进树）
     * @param bannedMods           模组屏蔽集合（输入或产物属屏蔽模组的候选直接剔除）
     * @param selections           物品 → 手动指定的配方（多配方物品收拢到该配方所在材料组）
     * @param materialSelections   材料（自描述键）→ 手动指定的配方（多配方材料收拢，与物品选择同构）
     * @param multiRecipes         传出：解析途中遇到的多配方物品及其全部候选（给客户端选择器）
     * @param externalRecipes      客户端经查看器收割的外部机器配方（按产出物品分组）
     * @param materialRecipes      客户端收割的材料配方（键空间 → 材料键分组，材料叶子上溯展开用）
     * @param patterns             网络样板状态（covered 折叠为绿色节点 / expanded 手动展开）
     * @param branchExpands        配方分支展开量（物品 → 可见数；未展开的按 MAX_BRANCHES 截断）
     * @param materialBranchExpands 配方分支展开量（材料自描述键 → 可见数——化学品材料节点
     *                              的分页同款，2026-09-18 补；与物品共用同一记忆表）
     */
    public static ResolverResult resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                               Set<Item> truncations, Set<String> materialTruncations,
                               Set<Item> blacklist, Set<String> machineBlacklist,
                               Set<String> bannedMods,
                               Map<Item, ResourceLocation> selections,
                               Map<String, ResourceLocation> materialSelections,
                               Map<Item, List<RecipeOption>> multiRecipes,
                               Map<Item, List<ExternalRecipe>> externalRecipes,
                               Map<String, Map<String, List<MaterialRecipeDef>>> materialRecipes,
                               PatternState patterns,
                               Map<Item, Integer> branchExpands,
                               Map<String, Integer> materialBranchExpands) {
        var resolver = new RecipeTreeResolver();
        resolver.source = new RecipeSource(recipes, registryAccess, externalRecipes);
        resolver.materialRecipes = materialRecipes;
        resolver.patterns = patterns;
        var params = new Params(truncations, materialTruncations, blacklist, machineBlacklist,
                bannedMods, selections, materialSelections, multiRecipes, branchExpands, materialBranchExpands);
        RecipeNode root = resolver.doResolve(params, target, null, 1, 0);
        // 收尾：出现过引用的物品/材料 → 定义节点标记 "d" 并从主树上摘下成为独立组
        //（原位换成引用节点——同类型物品的全部出现都是引用，定义独立于主树，S-42）
        for (Item item : resolver.refItems) {
            RecipeNode def = resolver.defNodes.get(item);
            if (def != null) {
                def.fn = "d";
            }
        }
        for (String key : resolver.refMaterials) {
            RecipeNode def = resolver.defMaterialNodes.get(key);
            if (def != null) {
                def.fn = "d";
            }
        }
        var definitions = new java.util.ArrayList<RecipeNode>();
        resolver.detachDefinitions(root, definitions);
        return new ResolverResult(root, definitions);
    }

    /**
     * 把 fn="d" 的定义节点从主树上摘下（搬进 definitions，原位换成引用节点）。
     * 嵌套定义先深入处理再摘外层——定义子树里的定义同样独立。
     * 材料定义的引用节点保留材料形态（material 字段 + label=材料键），
     * 客户端照常按化学品/流体渲染。
     */
    private void detachDefinitions(RecipeNode node, List<RecipeNode> definitions) {
        for (int i = 0; i < node.children.size(); i++) {
            RecipeNode child = node.children.get(i);
            this.detachDefinitions(child, definitions);
            if ("d".equals(child.fn)) {
                RecipeNode ref;
                if (child.material != null) {
                    ref = labelled(ItemStack.EMPTY, null, null, child.material.id(), "");
                    ref.material = child.material;
                } else {
                    ref = leaf(child.output, child.branchRecipe, child.amount, false, false, false);
                }
                ref.fn = "r";
                node.children.set(i, ref);
                definitions.add(child);
            }
        }
    }

    /**
     * 递归核心：把一个物品解析为节点。
     * <p>
     * 终止判定按优先级依次为：手动截断 → 样板折叠（绿色）→ 环 →
     * 硬上限/节点预算 → 无合格候选（区分"曾有配方但被拉黑"与"真无配方"）。
     * 通过后取全部合格候选，按"材料组合"（dedupeKey）分组：
     * 单组 = 物品节点直接挂一个配方节点；多组 = hub 节点下每组各挂一个配方节点（分支并列），
     * 手动指定的配方优先收拢到其所在组。递归期间物品加入 visiting 集合做环检测。
     *
     * @param branchRecipe 本节点挂在父物品的哪条配方分支下（根节点为 null）
     * @param amount       父配方消耗本物品的数量（根节点 = 1）
     * @param depth        当前递归深度（根 = 0）
     */
    private RecipeNode doResolve(Params p, Item target, ResourceLocation branchRecipe, int amount, int depth) {
        ItemStack stack = new ItemStack(target);
        if (p.truncations.contains(target)) {
            return leaf(stack, branchRecipe, amount, true, false, false);
        }
        // 网络已有此物品的配方样板且未被手动展开：折叠为绿色节点（不展开子树）
        if (this.patterns.collapses(target)) {
            return collapsed(stack, branchRecipe, amount);
        }
        if (p.visiting.contains(target)) {
            return leaf(stack, branchRecipe, amount, false, true, false);
        }
        if (depth >= MAX_DEPTH || this.nodeCount >= NODE_BUDGET) {
            return leaf(stack, branchRecipe, amount, false, false, false);
        }

        List<Candidate> eligible = eligibleCandidates(p, target);
        if (eligible.isEmpty()) {
            boolean had = !this.source.candidates(target).isEmpty();
            return leaf(stack, branchRecipe, amount, false, had,
                    p.blacklist.contains(target)
                            || p.bannedMods.contains(target.builtInRegistryHolder().key().location().getNamespace()));
        }

        // 函数折叠（S-42）：同类型物品的子树只在首次出现处完整展开（定义框），
        // 后续出现一律引用节点——共享子树不再复制（深层重复材料不再把树撑爆）。
        // 祖先路径上的重复已在上方 visiting（环）优先处理，不会到这里
        if (this.expandedOnce.contains(target)) {
            RecipeNode ref = leaf(stack, branchRecipe, amount, false, false, false);
            ref.fn = "r";
            this.refItems.add(target);
            return ref;
        }

        // 多配方物品：把候选清单记给客户端选择器（先于选择过滤，保证列表完整）
        if (eligible.size() > 1) {
            p.multiRecipes.putIfAbsent(target, eligible.stream()
                    .map(c -> new RecipeOption(c.recipeId(), summarizeInputs(c)))
                    .toList());
        }
        // 手动指定的配方优先：收拢到所选配方所在的材料组（组内机器仍全部显示，
        // 由客户端按选择记忆高亮被选中的那台机器）
        ResourceLocation selected = p.selections.get(target);

        // 同材料分组：输入/输出/数量完全一致的候选（如 打粉机/磨粉机/粉碎机 都能
        // 把赛特斯石英磨成粉）合为一个配方节点——节点内并列显示全部可用机器，
        // 玩家点击机器图标选用，而不是展开成多条看起来一样的配方分支
        var groups = new LinkedHashMap<String, List<Candidate>>();
        for (Candidate c : eligible) {
            groups.computeIfAbsent(RecipeSource.dedupeKey(c), k -> new ArrayList<>()).add(c);
        }
        if (selected != null && groups.size() > 1) {
            List<Candidate> keep = null;
            for (var group : groups.values()) {
                if (group.stream().anyMatch(c -> selected.equals(c.recipeId()))) {
                    keep = group;
                    break;
                }
            }
            if (keep != null) {
                groups.clear();
                groups.put("selected", keep);
            }
        }

        this.nodeCount++;
        p.visiting.add(target);
        this.expandedOnce.add(target);
        try {
            if (groups.size() == 1) {
                List<Candidate> group = groups.values().iterator().next();
                Candidate primary = group.get(0);
                if (selected != null) {
                    primary = group.stream().filter(c -> selected.equals(c.recipeId()))
                            .findFirst().orElse(primary);
                }
                RecipeNode node = node(stack, primary.recipeId(), branchRecipe, amount,
                        !primary.crafting(), this.patterns.isCovered(target));
                node.children.add(this.methodNode(p, group, primary, depth + 1));
                this.defNodes.put(target, node);
                return node;
            }
            // 多材料组：每组一个"配方节点"，材料各自完整列在配方节点下
            // （不同材料组允许同名材料重复出现——每组材料归属一目了然），
            // 点击配方节点/机器图标可为该物品选用配方（锁定后 hub 收拢为该组）
            RecipeNode hub = node(stack, null, branchRecipe, amount, false, this.patterns.isCovered(target));
            this.defNodes.put(target, hub);
            // 分支分页（S-52 单一权威 paginateBranches——"多配方分支"与材料路径
            // 是同一概念，策略一处实现两条路径消费，2026-09-18 实锤收敛）
            var groupList = new ArrayList<List<Candidate>>(groups.values());
            paginateBranches(groupList.size(), p.branchExpands.get(target),
                    i -> this.methodNode(p, groupList.get(i), groupList.get(i).get(0), depth + 1),
                    hub.children);
            return hub;
        } finally {
            p.visiting.remove(target);
        }
    }

    /**
     * 配方/方式节点（按用户草图设计）：产物与材料之间的一层。
     * 一个节点代表一种材料组合；组内材料完全一致的多台机器（打粉机/磨粉机/粉碎机…）
     * 记入 {@link RecipeNode#machines}，由客户端并列渲染、玩家点选，不再拆成多条重复分支。
     * 节点图标/标签取 primary（首选机器，客户端会按 machines 逐个解析图标），
     * 该组的全部材料挂在它下面；转化配方的流体环境作为 AE2 一等材料（流体本体叶子）列出。
     */
    private RecipeNode methodNode(Params p, List<Candidate> group, Candidate primary, int depth) {
        // 图标物品缺失（未安装对应模组）时保持 EMPTY，客户端回退为文字标签
        ItemStack iconStack = ItemStack.EMPTY;
        if (primary.methodIcon() != null && !primary.methodIcon().isEmpty()) {
            Item iconItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse(primary.methodIcon()));
            if (iconItem != Items.AIR) {
                iconStack = new ItemStack(iconItem);
            }
        }
        RecipeNode method = labelled(iconStack, primary.recipeId(), primary.recipeId(),
                primary.method(), summarizeInputs(primary));
        var seenMachineIds = new LinkedHashSet<ResourceLocation>();
        for (Candidate c : group) {
            // 同一配方 id 只算一台机器（历史收割可能存下内容完全一致的重复外部配方）
            if (!seenMachineIds.add(c.recipeId())) {
                continue;
            }
            // 机器引用 = "配方id@类型uid@兜底图标id"：id 用于点选记忆；类型 uid 供客户端查 JEI；
            // 兜底图标（AE2 静态表等）在 JEI 查不到该分类时使用，避免机器图标丢失
            method.machines.add(c.recipeId() + "@" + c.typeUid() + "@" + (c.methodIcon() == null ? "" : c.methodIcon()));
        }
        appendInputs(p, method, primary, depth);
        // 非物品材料（流体/化学品，含转化配方的流体环境）：统一走 MaterialSpec 叶子，
        // 渲染/编码/截断按键空间分派（见 MaterialSpec）；化学品有生产配方时上溯展开
        var materialLeaves = new LinkedHashMap<String, MaterialSpec>();
        if (primary.fluid() != null) {
            // 转化配方的流体环境 = AE2 一等材料：AEKey 空间里物品与流体平级，处理样板
            // 可直接编码（如 水×1000mB）。不做桶形态、不展开获取链——与水桶无关
            String fluidId = net.minecraft.core.registries.BuiltInRegistries.FLUID
                    .getKey(primary.fluid()).toString();
            materialLeaves.put(MaterialSpec.FLUID + ":" + fluidId,
                    new MaterialSpec(MaterialSpec.FLUID, fluidId, 0));
        }
        for (MaterialSpec spec : primary.materials()) {
            materialLeaves.putIfAbsent(spec.kind() + ":" + spec.id(), spec);
        }
        for (MaterialSpec spec : materialLeaves.values()) {
            method.children.add(this.materialNode(p, spec, depth + 1));
        }
        return method;
    }

    /**
     * 非物品材料节点（流体/化学品，{@link MaterialSpec}）：无已知生产配方时为终端叶子
     * （等收割补链）；化学品有配方（收割回的溶解室/洗矿机等）时上溯展开——材料节点 →
     * 机器行 → 材料（物品材料走 {@link #doResolve} 正常递归：截断/样板折叠/环等语义全部
     * 保留；流体/化学品材料按各自叶子规则）。材料环与深度/节点预算守卫同物品空间。
     * 单一配方时节点携带配方 id（双击可进处理样板编辑，见 PartPatternEditor）。
     */
    private RecipeNode materialNode(Params p, MaterialSpec spec, int depth) {
        // 手动截断（与物品截断同一语义：金色叶子不展开；键为自描述形态 "键空间:id"）
        if (p.materialTruncations.contains(spec.truncationKey())) {
            RecipeNode truncated = truncatedMaterial(spec.id());
            truncated.material = spec;
            return truncated;
        }
        // 环/深度/节点预算守卫（同物品空间）
        if (p.visitingMaterials.contains(spec.truncationKey())
                || depth >= MAX_DEPTH || this.nodeCount >= NODE_BUDGET) {
            RecipeNode node = labelled(ItemStack.EMPTY, null, null, spec.id(), "");
            node.material = spec;
            return node;
        }
        // 链上溯按本键空间的配方源查表（化学品有溶解室/洗矿机配方源；流体暂无 → 终端叶子）；
        // 机器黑名单过滤（机器键 = 化学品配方的合成 id），全部被拉黑 = 终端叶子
        var all = this.materialRecipes.getOrDefault(spec.kind(), Map.of()).get(spec.id());
        List<MaterialRecipeDef> recipes = new ArrayList<>();
        if (all != null) {
            // 按内容哈希 id 去重：历史 equals 去重缺陷可能在暂存里留下重复条目
            //（同内容同 id → 同一机器行画两遍）；合并端会压缩，这里兜底
            var seenRecipeIds = new java.util.HashSet<ResourceLocation>();
            for (var recipe : all) {
                var id = chemicalRecipeId(recipe);
                if (!p.machineBlacklist.contains(id.toString()) && seenRecipeIds.add(id)) {
                    recipes.add(recipe);
                }
            }
        }
        if (recipes.isEmpty()) {
            RecipeNode node = labelled(ItemStack.EMPTY, null, null, spec.id(), "");
            node.material = spec;
            return node;   // 终端叶子：配方还没收割到（TreeHarvest 下一轮会补）
        }
        // 函数折叠（材料通道，S-42）：同一种材料的链只在首次出现处展开（定义框），
        // 后续出现一律引用节点——与物品通道完全对称。祖先路径重复已在上方环守卫优先处理
        if (this.expandedMaterials.contains(spec.truncationKey())) {
            RecipeNode ref = labelled(ItemStack.EMPTY, null, null, spec.id(), "");
            ref.material = spec;
            ref.fn = "r";
            this.refMaterials.add(spec.truncationKey());
            return ref;
        }
        p.visitingMaterials.add(spec.truncationKey());
        // 材料节点/机器行计入节点预算（爆炸修复：此前只数物品节点，纯化学品链
        // （材料→机器行→材料…不含物品）永远不触发预算，闭包收割一次性合并大量
        // 化学品配方后递归分支爆炸到 11 万行、客户端布局冻结）
        this.nodeCount++;
        this.expandedMaterials.add(spec.truncationKey());
        try {
            // 配方选择（与物品选择同构）：选中某配方时只保留该分支，且节点携带该配方 id
            //（双击节点 = 编辑选中配方，同物品产物节点语义）；单一配方同理。
            // 失配自愈：选择的 id 在当前配方里找不到（旧哈希方案的存量记忆/配方内容已变）
            // 时按未选择处理（全展开可重选），不收拢成空分支（那会看起来像配方丢了）
            var stored = p.materialSelections.get(spec.truncationKey());
            boolean staleSelection = stored != null
                    && recipes.stream().noneMatch(recipe -> chemicalRecipeId(recipe).equals(stored));
            if (staleSelection) {
                io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                        "[材料] 配方选择 id 失配（旧数据/配方已变），按未选择全展开: {} 的 {}",
                        spec.truncationKey(), stored);
            }
            var selected = staleSelection ? null : stored;
            ResourceLocation nodeRecipeId = selected != null ? selected
                    : recipes.size() == 1 ? chemicalRecipeId(recipes.get(0)) : null;
            RecipeNode node = labelled(ItemStack.EMPTY, nodeRecipeId, null, spec.id(), "");
            node.material = spec;
            this.defMaterialNodes.put(spec.truncationKey(), node);
            if (selected != null) {
                // 选择收拢：只保留选中分支（不挂分页按钮——选择语义优先，只此一条）
                for (var recipe : recipes) {
                    if (chemicalRecipeId(recipe).equals(selected)) {
                        RecipeNode row = this.chemicalMethodRow(p, recipe, depth);
                        if (row != null) {
                            node.children.add(row);
                        }
                        break;
                    }
                }
            } else {
                // 分支分页（S-52 单一权威 paginateBranches——"多配方分支"与物品
                // 路径是同一概念，策略一处实现两条路径消费，2026-09-18 实锤收敛）
                paginateBranches(recipes.size(), p.materialBranchExpands.get(spec.truncationKey()),
                        i -> this.chemicalMethodRow(p, recipes.get(i), depth), node.children);
            }
            return node;
        } finally {
            p.visitingMaterials.remove(spec.truncationKey());
        }
    }

    /**
     * 化学品机器行（材料节点的分支体，从 materialNode 抽出供选择/分页两条发射
     * 路径共用）：行节点 + 物品输入递归（doResolve）+ 材料/流体输入递归
     * （materialNode）。预算耗尽返回 null（调用方跳过该条）
     */
    private RecipeNode chemicalMethodRow(Params p, MaterialRecipeDef recipe, int depth) {
        if (this.nodeCount >= NODE_BUDGET) {
            return null;
        }
        this.nodeCount++;
        var recipeId = chemicalRecipeId(recipe);
        RecipeNode method = labelled(ItemStack.EMPTY, recipeId, recipeId, "机器",
                chemicalSummary(recipe));
        method.machines.add(recipeId + "@" + recipe.category() + "@minecraft:dispenser");
        // 物品材料：与物品配方同语义的递归（环/截断/样板折叠都在 doResolve 内）
        var counts = new LinkedHashMap<Item, Integer>();
        for (ItemStack input : recipe.inputs()) {
            if (!input.isEmpty()) {
                counts.merge(input.getItem(), 1, Integer::sum);
            }
        }
        for (var entry : counts.entrySet()) {
            method.children.add(this.doResolve(p, entry.getKey(), recipeId,
                    entry.getValue(), depth + 1));
        }
        // 流体/化学品材料叶子：统一走 RecipeSource.parseMaterials 的收割格式解析（去重）
        var childMaterials = new LinkedHashMap<String, MaterialSpec>();
        for (MaterialSpec child : RecipeSource.parseMaterials(recipe.fluidInputs(), recipe.chemicalInputs())) {
            childMaterials.putIfAbsent(child.kind() + ":" + child.id(), child);
        }
        for (MaterialSpec child : childMaterials.values()) {
            method.children.add(this.materialNode(p, child, depth + 1));
        }
        return method;
    }

    /** 化学品配方的确定性合成 id（客户端按类型 uid 查机器名/图标，双击按它反查定义）——
     *  命名方案单一权威见 {@link ChemRecipeIds}；稳定键哈希，跨会话恒等 */
    private static ResourceLocation chemicalRecipeId(
            MaterialRecipeDef recipe) {
        return ChemRecipeIds.of(recipe);
    }

    /** 化学品配方的材料摘要（机器行 tooltip 提示）：物品名×数量 + 流体/化学品计数 */
    private static String chemicalSummary(
            MaterialRecipeDef recipe) {
        var sb = new StringBuilder();
        var counts = new LinkedHashMap<String, Integer>();
        for (ItemStack input : recipe.inputs()) {
            if (!input.isEmpty()) {
                counts.merge(input.getHoverName().getString(), 1, Integer::sum);
            }
        }
        for (var entry : counts.entrySet()) {
            sb.append(entry.getKey()).append('×').append(entry.getValue()).append('+');
        }
        if (!recipe.fluidInputs().isEmpty()) {
            sb.append("流体×").append(recipe.fluidInputs().size()).append('+');
        }
        if (!recipe.chemicalInputs().isEmpty()) {
            sb.append("化学品×").append(recipe.chemicalInputs().size()).append('+');
        }
        return sb.isEmpty() ? "" : sb.substring(0, sb.length() - 1);
    }

    /**
     * 把一条候选配方的材料挂到配方节点下：每种材料按被几个合成格使用计数
     * （= 该材料子节点的 amount），祖先路径上已出现的材料改为蓝色"环"叶子不再展开。
     */
    private void appendInputs(Params p, RecipeNode parent, Candidate recipe, int depth) {
        // 统计每种材料被几个合成格使用（=父配方消耗该物品的数量）
        var counts = new LinkedHashMap<Item, Integer>();
        for (ItemStack input : recipe.inputs()) {
            if (input.isEmpty()) {
                continue;
            }
            counts.merge(input.getItem(), 1, Integer::sum);
        }
        for (var entry : counts.entrySet()) {
            // 环输入：该物品已在祖先路径上（如 福鲁伊克斯粉→水晶→(配方又要)粉）。
            // 配方节点要求材料完整可见，不能整段隐藏（否则配方看着缺材料）；
            // 改为蓝色"环"叶子：标记此材料在上层已有，不再展开子树（避免整棵重复）
            if (p.visiting.contains(entry.getKey())) {
                parent.children.add(leaf(new ItemStack(entry.getKey()), recipe.recipeId(),
                        entry.getValue(), false, true, false));
                continue;
            }
            parent.children.add(this.doResolve(p, entry.getKey(), recipe.recipeId(), entry.getValue(), depth + 1));
        }
    }

    // ---------- 候选与过滤 ----------

    private List<Candidate> eligibleCandidates(Params p, Item target) {
        var result = new ArrayList<Candidate>();
        for (Candidate candidate : this.source.candidates(target)) {
            // 机器黑名单（TREE_SPEC S-20）：命中的候选（机器）从树里消失——
            // 整组机器都被拉黑时该配方组/分支随之消失
            if (p.machineBlacklist.contains(candidate.recipeId().toString())) {
                continue;
            }
            // 环配方照常保留（赛特斯粉←压印赛特斯水晶，而水晶的 transform 又要粉）：
            // 环输入在 appendInputs 中标记为蓝色"环"叶子，递归同样终止
            boolean banned = false;
            for (ItemStack input : candidate.inputs()) {
                if (p.blacklist.contains(input.getItem())
                        || p.bannedMods.contains(input.getItem().builtInRegistryHolder().key().location().getNamespace())) {
                    banned = true;
                    break;
                }
            }
            if (!banned) {
                result.add(candidate);
            }
        }
        result.sort(Comparator.comparingInt(Candidate::score).reversed());
        return result;
    }

    // ---------- 材料汇总 ----------

    /** 材料数量汇总："id*数量*0,..." */
    private static String summarizeInputs(Candidate candidate) {
        var counts = new LinkedHashMap<String, Integer>();
        for (ItemStack input : candidate.inputs()) {
            counts.merge(input.getItem().builtInRegistryHolder().key().location().toString(), 1, Integer::sum);
        }
        var sb = new StringBuilder();
        for (var entry : counts.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            // 可读格式（悬停提示直接展示）：物品id×数量
            sb.append(entry.getKey()).append('×').append(entry.getValue());
        }
        return sb.toString();
    }
}

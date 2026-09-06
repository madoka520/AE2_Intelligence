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

    /** 每个物品最多展开的配方分支数 */
    private static final int MAX_BRANCHES = 8;
    /** 整棵树的节点预算 */
    private static final int NODE_BUDGET = 240;
    /** 递归深度硬上限（也是"依次截断"的满展开值） */
    public static final int MAX_DEPTH = 16;

    /** 一条候选配方（id + 输入摘要），给客户端选择器展示 */
    public record RecipeOption(ResourceLocation recipeId, String summary) {
    }

    /** 外部配方（客户端经 JEI 收割的任意模组机器配方）；category = JEI 分类 uid（客户端查机器名/图标用） */
    public record ExternalRecipe(String outputItemId, int outputCount, List<ItemStack> inputs, String category) {
    }

    /**
     * 树节点：一个产物物品，或产物与材料之间的"配方/方式"层（机器行/「水」叶子）。
     * 各字段的语义见上方声明注释；创建统一走下方的节点工厂
     * （{@link #node}/{@link #labelled}/{@link #collapsed}/{@link #leaf}），
     * 解析逻辑不直接 new，避免十三个布尔参数的裸构造器。
     */
    public static final class Node {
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
        /** 非空 = 配方/方式节点（「工作台」「水晶装配器」…）或伪材料叶子（「水」）：无物品图标，按文字渲染 */
        public final String label;
        /** 此配方可用的机器（材料完全一致的候选集合，"配方id@类型uid" 引用；玩家在节点内点选机器） */
        public final List<String> machines = new ArrayList<>();
        public final List<Node> children = new ArrayList<>();

        Node(ItemStack output, @Nullable ResourceLocation recipeId, ResourceLocation branchRecipe, int amount,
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

    // ---------- 节点工厂：各创建场景的自描述入口（代替十三个布尔参数的裸构造器） ----------

    /** 展开节点：配方已确定（单组或 hub），无截断/环/黑名单标记 */
    private static Node node(ItemStack output, @Nullable ResourceLocation recipeId, ResourceLocation branchRecipe,
                             int amount, boolean processing, boolean patternCovered) {
        return new Node(output, recipeId, branchRecipe, amount, processing, false, false, false,
                patternCovered, false, "", "");
    }

    /** 配方/方式节点（带机器列表）或伪材料叶子（「水」）：按文字标签渲染 */
    private static Node labelled(ItemStack icon, @Nullable ResourceLocation recipeId, ResourceLocation branchRecipe,
                                 String label, String inputsSummary) {
        return new Node(icon, recipeId, branchRecipe, 1, false, false, false, false,
                false, false, label, inputsSummary);
    }

    /** 网络已有样板而折叠的绿色节点（不展开子树） */
    private static Node collapsed(ItemStack stack, ResourceLocation branchRecipe, int amount) {
        return new Node(stack, null, branchRecipe, amount, false, false, false, false,
                true, true, "", "");
    }

    /** 终止叶子：截断 / 环 / 黑名单 / 无配方原料 */
    private static Node leaf(ItemStack stack, ResourceLocation branchRecipe, int amount,
                             boolean truncated, boolean cycle, boolean blacklisted) {
        return new Node(stack, null, branchRecipe, amount, false, truncated, cycle, blacklisted,
                false, false, "", "");
    }

    /**
     * 一次解析内不变的用户决策与递归状态（代替原先层层透传的十余个长参数链）。
     * 配方数据本身不在其中——{@link RecipeSource} 已在解析器构造时捕获。
     */
    private static final class Params {
        final Set<Item> truncations;
        final Set<Item> blacklist;
        final Set<String> bannedMods;
        final Map<Item, ResourceLocation> selections;
        final Map<Item, List<RecipeOption>> multiRecipes;
        /** 递归路径上的物品（环检测；进入时加入、离开时移除） */
        final LinkedHashSet<Item> visiting = new LinkedHashSet<>();

        Params(Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods,
               Map<Item, ResourceLocation> selections, Map<Item, List<RecipeOption>> multiRecipes) {
            this.truncations = truncations;
            this.blacklist = blacklist;
            this.bannedMods = bannedMods;
            this.selections = selections;
            this.multiRecipes = multiRecipes;
        }
    }

    private int nodeCount = 0;
    /** 候选配方溯源（原版索引 + JEI 外部配方 + 机器/标签代表选择） */
    private RecipeSource source;
    /** 依次截断的可见深度上限（depth ≥ 此值的节点按金色截断处理；= MAX_DEPTH 即满展开） */
    private int viewDepth = MAX_DEPTH;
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
    public static Node resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                               Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods,
                               Map<Item, ResourceLocation> selections,
                               Map<Item, List<RecipeOption>> multiRecipes,
                               Map<Item, List<ExternalRecipe>> externalRecipes) {
        return resolve(recipes, registryAccess, target, truncations, blacklist, bannedMods,
                selections, multiRecipes, externalRecipes, MAX_DEPTH, PatternState.EMPTY);
    }

    /**
     * 完整入口：构建独立解析器（每次调用互不影响）并解析目标物品的合成树。
     *
     * @param truncations     按物品的手动截断集合（命中即金色截断叶子）
     * @param blacklist       物品黑名单（部件 + 全局配置合并后的生效集合）
     * @param bannedMods      模组屏蔽集合（输入或产物属屏蔽模组的候选直接剔除）
     * @param selections      物品 → 手动指定的配方（多配方物品收拢到该配方所在材料组）
     * @param multiRecipes    传出：解析途中遇到的多配方物品及其全部候选（给客户端选择器）
     * @param externalRecipes 客户端经 JEI 收割的外部机器配方（按产出物品分组）
     * @param viewDepth       依次截断的可见深度上限（= MAX_DEPTH 即满展开）
     * @param patterns        网络样板状态（covered 折叠为绿色节点 / expanded 手动展开）
     */
    public static Node resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                               Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods,
                               Map<Item, ResourceLocation> selections,
                               Map<Item, List<RecipeOption>> multiRecipes,
                               Map<Item, List<ExternalRecipe>> externalRecipes,
                               int viewDepth, PatternState patterns) {
        var resolver = new RecipeTreeResolver();
        resolver.source = new RecipeSource(recipes, registryAccess, externalRecipes);
        resolver.viewDepth = viewDepth;
        resolver.patterns = patterns;
        var params = new Params(truncations, blacklist, bannedMods, selections, multiRecipes);
        return resolver.doResolve(params, target, null, 1, 0);
    }

    /**
     * 递归核心：把一个物品解析为节点。
     * <p>
     * 终止判定按优先级依次为：手动截断 → 样板折叠（绿色）→ 环 → 依次截断深度 →
     * 硬上限/节点预算 → 无合格候选（区分"曾有配方但被拉黑"与"真无配方"）。
     * 通过后取全部合格候选，按"材料组合"（dedupeKey）分组：
     * 单组 = 物品节点直接挂一个配方节点；多组 = hub 节点下每组各挂一个配方节点（分支并列），
     * 手动指定的配方优先收拢到其所在组。递归期间物品加入 visiting 集合做环检测。
     *
     * @param branchRecipe 本节点挂在父物品的哪条配方分支下（根节点为 null）
     * @param amount       父配方消耗本物品的数量（根节点 = 1）
     * @param depth        当前递归深度（根 = 0）
     */
    private Node doResolve(Params p, Item target, ResourceLocation branchRecipe, int amount, int depth) {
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
        // 依次截断：达到可见深度上限的节点按截断（金色）叶子处理，不再展开
        if (depth >= this.viewDepth) {
            return leaf(stack, branchRecipe, amount, true, false, false);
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
        try {
            if (groups.size() == 1) {
                List<Candidate> group = groups.values().iterator().next();
                Candidate primary = group.get(0);
                if (selected != null) {
                    primary = group.stream().filter(c -> selected.equals(c.recipeId()))
                            .findFirst().orElse(primary);
                }
                Node node = node(stack, primary.recipeId(), branchRecipe, amount,
                        !primary.crafting(), this.patterns.isCovered(target));
                node.children.add(this.methodNode(p, group, primary, depth + 1));
                return node;
            }
            // 多材料组：每组一个"配方节点"，材料各自完整列在配方节点下
            // （不同材料组允许同名材料重复出现——每组材料归属一目了然），
            // 点击配方节点/机器图标可为该物品选用配方（锁定后 hub 收拢为该组）
            Node hub = node(stack, null, branchRecipe, amount, false, this.patterns.isCovered(target));
            int branches = 0;
            for (var group : groups.values()) {
                if (branches++ >= MAX_BRANCHES) {
                    break;
                }
                hub.children.add(this.methodNode(p, group, group.get(0), depth + 1));
            }
            return hub;
        } finally {
            p.visiting.remove(target);
        }
    }

    /**
     * 配方/方式节点（按用户草图设计）：产物与材料之间的一层。
     * 一个节点代表一种材料组合；组内材料完全一致的多台机器（打粉机/磨粉机/粉碎机…）
     * 记入 {@link Node#machines}，由客户端并列渲染、玩家点选，不再拆成多条重复分支。
     * 节点图标/标签取 primary（首选机器，客户端会按 machines 逐个解析图标），
     * 该组的全部材料挂在它下面；转化配方的流体环境（水）也作为叶子列出。
     */
    private Node methodNode(Params p, List<Candidate> group, Candidate primary, int depth) {
        // 图标物品缺失（未安装对应模组）时保持 EMPTY，客户端回退为文字标签
        ItemStack iconStack = ItemStack.EMPTY;
        if (primary.methodIcon() != null && !primary.methodIcon().isEmpty()) {
            Item iconItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse(primary.methodIcon()));
            if (iconItem != Items.AIR) {
                iconStack = new ItemStack(iconItem);
            }
        }
        Node method = labelled(iconStack, primary.recipeId(), primary.recipeId(),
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
        if (primary.fluid()) {
            method.children.add(labelled(new ItemStack(Items.WATER_BUCKET), null,
                    primary.recipeId(), "水", ""));
        }
        return method;
    }

    /**
     * 把一条候选配方的材料挂到配方节点下：每种材料按被几个合成格使用计数
     * （= 该材料子节点的 amount），祖先路径上已出现的材料改为蓝色"环"叶子不再展开。
     */
    private void appendInputs(Params p, Node parent, Candidate recipe, int depth) {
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

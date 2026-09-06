package io.github.madoka520.ae2intelligence.crafting;

import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmeltingRecipe;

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
        public final int bytes;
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

        Node(ItemStack output, ResourceLocation recipeId, ResourceLocation branchRecipe, int amount,
             boolean processing, boolean truncated, boolean cycle, boolean blacklisted, int bytes, String inputsSummary,
             boolean patternCovered, boolean patternCollapsed) {
            this(output, recipeId, branchRecipe, amount, processing, truncated, cycle, blacklisted, bytes,
                    inputsSummary, patternCovered, patternCollapsed, "");
        }

        Node(ItemStack output, ResourceLocation recipeId, ResourceLocation branchRecipe, int amount,
             boolean processing, boolean truncated, boolean cycle, boolean blacklisted, int bytes, String inputsSummary,
             boolean patternCovered, boolean patternCollapsed, String label) {
            this.output = output;
            this.recipeId = recipeId;
            this.branchRecipe = branchRecipe;
            this.amount = amount;
            this.processing = processing;
            this.truncated = truncated;
            this.cycle = cycle;
            this.blacklisted = blacklisted;
            this.bytes = bytes;
            this.inputsSummary = inputsSummary;
            this.patternCovered = patternCovered;
            this.patternCollapsed = patternCollapsed;
            this.label = label;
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

        public boolean collapses(Item item) {
            return this.covered.contains(item) && !this.expanded.contains(item);
        }

        public boolean isCovered(Item item) {
            return this.covered.contains(item);
        }
    }

    public static Node resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                               Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods,
                               Map<Item, ResourceLocation> selections,
                               Map<Item, List<RecipeOption>> multiRecipes,
                               Map<Item, List<ExternalRecipe>> externalRecipes) {
        return resolve(recipes, registryAccess, target, truncations, blacklist, bannedMods,
                selections, multiRecipes, externalRecipes, MAX_DEPTH);
    }

    public static Node resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                               Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods,
                               Map<Item, ResourceLocation> selections,
                               Map<Item, List<RecipeOption>> multiRecipes,
                               Map<Item, List<ExternalRecipe>> externalRecipes,
                               int viewDepth) {
        return resolve(recipes, registryAccess, target, truncations, blacklist, bannedMods,
                selections, multiRecipes, externalRecipes, viewDepth, PatternState.EMPTY);
    }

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
        return resolver.doResolve(recipes, registryAccess, target, truncations, blacklist, bannedMods,
                selections, multiRecipes, null, 1, new LinkedHashSet<>(), 0);
    }


    private Node doResolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                           Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods,
                           Map<Item, ResourceLocation> selections, Map<Item, List<RecipeOption>> multiRecipes,
                           ResourceLocation branchRecipe, int amount,
                           LinkedHashSet<Item> visiting, int depth) {
        ItemStack stack = new ItemStack(target);
        if (truncations.contains(target)) {
            return leaf(stack, branchRecipe, amount, true, false, false);
        }
        // 网络已有此物品的配方样板且未被手动展开：折叠为绿色节点（不展开子树）
        if (this.patterns.collapses(target)) {
            return new Node(stack, null, branchRecipe, amount, false, false, false, false, 0, "", true, true);
        }
        if (visiting.contains(target)) {
            return leaf(stack, branchRecipe, amount, false, true, false);
        }
        // 依次截断：达到可见深度上限的节点按截断（金色）叶子处理，不再展开
        if (depth >= this.viewDepth) {
            return leaf(stack, branchRecipe, amount, true, false, false);
        }
        if (depth >= MAX_DEPTH || this.nodeCount >= NODE_BUDGET) {
            return leaf(stack, branchRecipe, amount, false, false, false);
        }

        List<Candidate> eligible = eligibleCandidates(recipes, registryAccess, target, visiting, blacklist, bannedMods);
        if (eligible.isEmpty()) {
            boolean had = !this.source.candidates(target).isEmpty();
            return leaf(stack, branchRecipe, amount, false, had,
                    blacklist.contains(target)
                            || bannedMods.contains(target.builtInRegistryHolder().key().location().getNamespace()));
        }

        // 多配方物品：把候选清单记给客户端选择器（先于选择过滤，保证列表完整）
        if (eligible.size() > 1) {
            multiRecipes.putIfAbsent(target, eligible.stream()
                    .map(c -> new RecipeOption(c.recipeId(), summarizeInputs(c)))
                    .toList());
        }
        // 手动指定的配方优先：收拢到所选配方所在的材料组（组内机器仍全部显示，
        // 由客户端按选择记忆高亮被选中的那台机器）
        ResourceLocation selected = selections.get(target);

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
        visiting.add(target);
        try {
            if (groups.size() == 1) {
                List<Candidate> group = groups.values().iterator().next();
                Candidate primary = group.get(0);
                if (selected != null) {
                    primary = group.stream().filter(c -> selected.equals(c.recipeId()))
                            .findFirst().orElse(primary);
                }
                Node node = new Node(stack, primary.recipeId(), branchRecipe, amount, !primary.crafting(),
                        false, false, false, 0, "",
                        this.patterns.isCovered(target), false);
                node.children.add(this.methodNode(recipes, registryAccess, group, primary, truncations, blacklist,
                        bannedMods, selections, multiRecipes, visiting, depth + 1));
                return node;
            }
            // 多材料组：每组一个"配方节点"，材料各自完整列在配方节点下
            // （不同材料组允许同名材料重复出现——每组材料归属一目了然），
            // 点击配方节点/机器图标可为该物品选用配方（锁定后 hub 收拢为该组）
            Node hub = new Node(stack, null, branchRecipe, amount, false, false, false, false, 0, "",
                    this.patterns.isCovered(target), false);
            int branches = 0;
            for (var group : groups.values()) {
                if (branches++ >= MAX_BRANCHES) {
                    break;
                }
                hub.children.add(this.methodNode(recipes, registryAccess, group, group.get(0), truncations, blacklist,
                        bannedMods, selections, multiRecipes, visiting, depth + 1));
            }
            return hub;
        } finally {
            visiting.remove(target);
        }
    }

    /**
     * 配方/方式节点（按用户草图设计）：产物与材料之间的一层。
     * 一个节点代表一种材料组合；组内材料完全一致的多台机器（打粉机/磨粉机/粉碎机…）
     * 记入 {@link Node#machines}，由客户端并列渲染、玩家点选，不再拆成多条重复分支。
     * 节点图标/标签取 primary（首选机器，客户端会按 machines 逐个解析图标），
     * 该组的全部材料挂在它下面；转化配方的流体环境（水）也作为叶子列出。
     */
    private Node methodNode(RecipeManager recipes, RegistryAccess registryAccess, List<Candidate> group,
                            Candidate primary,
                            Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods,
                            Map<Item, ResourceLocation> selections, Map<Item, List<RecipeOption>> multiRecipes,
                            LinkedHashSet<Item> visiting, int depth) {
        // 图标物品缺失（未安装对应模组）时保持 EMPTY，客户端回退为文字标签
        ItemStack iconStack = ItemStack.EMPTY;
        if (primary.methodIcon() != null && !primary.methodIcon().isEmpty()) {
            Item iconItem = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                    ResourceLocation.parse(primary.methodIcon()));
            if (iconItem != net.minecraft.world.item.Items.AIR) {
                iconStack = new ItemStack(iconItem);
            }
        }
        Node method = new Node(iconStack, primary.recipeId(), primary.recipeId(), 1,
                false, false, false, false, 0, summarizeInputs(primary), false, false, primary.method());
        var seenMachineIds = new java.util.HashSet<ResourceLocation>();
        for (Candidate c : group) {
            // 同一配方 id 只算一台机器（历史收割可能存下内容完全一致的重复外部配方）
            if (!seenMachineIds.add(c.recipeId())) {
                continue;
            }
            // 机器引用 = "配方id@类型uid@兜底图标id"：id 用于点选记忆；类型 uid 供客户端查 JEI；
            // 兜底图标（AE2 静态表等）在 JEI 查不到该分类时使用，避免机器图标丢失
            method.machines.add(c.recipeId() + "@" + c.typeUid() + "@" + (c.methodIcon() == null ? "" : c.methodIcon()));
        }
        appendInputs(method, recipes, registryAccess, primary, truncations, blacklist, bannedMods,
                selections, multiRecipes, visiting, depth);
        if (primary.fluid()) {
            method.children.add(new Node(new ItemStack(net.minecraft.world.item.Items.WATER_BUCKET),
                    null, primary.recipeId(), 1,
                    false, false, false, false, 0, "", false, false, "水"));
        }
        return method;
    }

    private void appendInputs(Node parent, RecipeManager recipes, RegistryAccess registryAccess,
                              Candidate recipe, Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods,
                              Map<Item, ResourceLocation> selections, Map<Item, List<RecipeOption>> multiRecipes,
                              LinkedHashSet<Item> visiting, int depth) {
        // 统计每种材料被几个合成格使用（=父配方消耗该物品的数量）
        var counts = new java.util.LinkedHashMap<Item, Integer>();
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
            if (visiting.contains(entry.getKey())) {
                // parent.children.add(doResolve(recipes, registryAccess, entry.getKey(), truncations, blacklist,
                //         bannedMods, selections, multiRecipes, recipe.recipeId(), entry.getValue(), visiting, depth + 1));
                parent.children.add(leaf(new ItemStack(entry.getKey()), recipe.recipeId(),
                        entry.getValue(), false, true, false));
                continue;
            }
            parent.children.add(doResolve(recipes, registryAccess, entry.getKey(), truncations, blacklist,
                    bannedMods, selections, multiRecipes, recipe.recipeId(), entry.getValue(), visiting, depth + 1));
        }
    }

    private static Node leaf(ItemStack stack, ResourceLocation branchRecipe, int amount,
                             boolean truncated, boolean cycle, boolean blacklisted) {
        return new Node(stack, null, branchRecipe, amount, false, truncated, cycle, blacklisted, 0, "", false, false);
    }

    // ---------- 候选与过滤 ----------

    private List<Candidate> eligibleCandidates(RecipeManager recipes, RegistryAccess registryAccess,
                                               Item target, LinkedHashSet<Item> path, Set<Item> blacklist,
                                               Set<String> bannedMods) {
        var result = new ArrayList<Candidate>();
        for (Candidate candidate : this.source.candidates(target)) {
            // 环配方照常保留（赛特斯粉←压印赛特斯水晶，而水晶的 transform 又要粉）：
            // 环输入在 appendInputs 中标记为蓝色"环"叶子，递归同样终止
            boolean banned = false;
            for (ItemStack input : candidate.inputs()) {
                if (blacklist.contains(input.getItem())
                        || bannedMods.contains(input.getItem().builtInRegistryHolder().key().location().getNamespace())) {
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







    // ---------- 字节与材料汇总 ----------

    /**
     * AE2 同源总字节数：整棵树的合成计划字节。
     * <p>
     * 公式（AE2 CraftingCalculation + ICraftingSimulationState）：
     * - 每个配方节点 8 字节（nodeCount × 8）
     * - 每种物品的最大流转量（对物品 amountPerByte=8，即每单位 1 字节）
     * <p>
     * 例：工作台 = 2 节点×8 + (原木1 + 木板4 + 工作台1) = 16 + 6 = 22 字节
     */
    public static int computeTreeBytes(Node root) {
        Set<Item> recipeItems = new LinkedHashSet<>();
        var maxAmounts = new java.util.LinkedHashMap<Item, Integer>();
        collectTreeStats(root, recipeItems, maxAmounts);
        int nodeBytes = recipeItems.size() * 8;
        int stackBytes = maxAmounts.values().stream().mapToInt(Integer::intValue).sum();
        return nodeBytes + stackBytes;
    }

    private static void collectTreeStats(Node node, Set<Item> recipeItems, java.util.Map<Item, Integer> maxAmounts) {
        // 配方节点/水是展示层（无物品），不计入字节，口径与加配方节点前保持一致
        if (node.label.isEmpty()) {
            if (node.recipeId != null) {
                recipeItems.add(node.output.getItem());
            }
            if (node.amount > 0) {
                maxAmounts.merge(node.output.getItem(), node.amount, Math::max);
            }
        }
        for (Node child : node.children) {
            collectTreeStats(child, recipeItems, maxAmounts);
        }
    }

    /** 材料数量汇总："id*数量*0,..." */
    private static String summarizeInputs(Candidate candidate) {
        var counts = new java.util.LinkedHashMap<String, Integer>();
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

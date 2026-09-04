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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 合成树引擎：多配方全展开。
 * <p>
 * 物品有多条可用配方时，每条配方各成一条分支同时出现在树上
 * （子节点携带 branchRecipe 标记其所属分支）。环剪枝、黑名单、
 * 模组屏蔽、模组亲和排序与截断逻辑不变。带节点总量预算防止组合爆炸。
 */
public final class RecipeTreeResolver {

    /** 每个物品最多展开的配方分支数 */
    private static final int MAX_BRANCHES = 8;
    /** 整棵树的节点预算 */
    private static final int NODE_BUDGET = 240;
    private static final int MAX_DEPTH = 16;

    public static final class Node {
        public final ItemStack output;
        /** 该节点的展开配方（多配方物品为 null，各分支见子节点） */
        public final ResourceLocation recipeId;
        /** 本节点挂在父物品的哪条配方分支下 */
        public final ResourceLocation branchRecipe;
        /** 父配方消耗本物品的数量（如工作台用 4 块木板 → 木板节点 amount=4；根节点=1） */
        public final int amount;
        public final boolean truncated;
        public final boolean cycle;
        public final boolean blacklisted;
        public final int bytes;
        public final String inputsSummary;
        public final List<Node> children = new ArrayList<>();

        Node(ItemStack output, ResourceLocation recipeId, ResourceLocation branchRecipe, int amount,
             boolean truncated, boolean cycle, boolean blacklisted, int bytes, String inputsSummary) {
            this.output = output;
            this.recipeId = recipeId;
            this.branchRecipe = branchRecipe;
            this.amount = amount;
            this.truncated = truncated;
            this.cycle = cycle;
            this.blacklisted = blacklisted;
            this.bytes = bytes;
            this.inputsSummary = inputsSummary;
        }
    }

    private record Candidate(ResourceLocation recipeId, ItemStack output, List<ItemStack> inputs, int score) {
    }

    private int nodeCount = 0;

    public static Node resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                               Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods) {
        var resolver = new RecipeTreeResolver();
        return resolver.doResolve(recipes, registryAccess, target, truncations, blacklist, bannedMods,
                null, 1, new LinkedHashSet<>(), 0);
    }

    private Node doResolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                           Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods,
                           ResourceLocation branchRecipe, int amount,
                           LinkedHashSet<Item> visiting, int depth) {
        ItemStack stack = new ItemStack(target);
        if (truncations.contains(target)) {
            return leaf(stack, branchRecipe, amount, true, false, false);
        }
        if (visiting.contains(target)) {
            return leaf(stack, branchRecipe, amount, false, true, false);
        }
        if (depth >= MAX_DEPTH || this.nodeCount >= NODE_BUDGET) {
            return leaf(stack, branchRecipe, amount, false, false, false);
        }

        List<Candidate> eligible = eligibleCandidates(recipes, registryAccess, target, visiting, blacklist, bannedMods);
        if (eligible.isEmpty()) {
            boolean had = !listCandidates(recipes, registryAccess, target).isEmpty();
            return leaf(stack, branchRecipe, amount, false, had,
                    blacklist.contains(target)
                            || bannedMods.contains(target.builtInRegistryHolder().key().location().getNamespace()));
        }

        this.nodeCount++;
        visiting.add(target);
        try {
            if (eligible.size() == 1) {
                Candidate only = eligible.get(0);
                Node node = new Node(stack, only.recipeId(), branchRecipe, amount, false, false, false,
                        0, summarizeInputs(only));
                appendInputs(node, recipes, registryAccess, only, truncations, blacklist, bannedMods, visiting, depth);
                return node;
            }
            // 多配方：每条配方一条分支，全部展开
            Node hub = new Node(stack, null, branchRecipe, amount, false, false, false, 0, "");
            int branches = Math.min(eligible.size(), MAX_BRANCHES);
            for (int i = 0; i < branches; i++) {
                appendInputs(hub, recipes, registryAccess, eligible.get(i), truncations, blacklist, bannedMods,
                        visiting, depth);
            }
            return hub;
        } finally {
            visiting.remove(target);
        }
    }

    private void appendInputs(Node parent, RecipeManager recipes, RegistryAccess registryAccess,
                              Candidate recipe, Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods,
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
            parent.children.add(doResolve(recipes, registryAccess, entry.getKey(), truncations, blacklist,
                    bannedMods, recipe.recipeId(), entry.getValue(), visiting, depth + 1));
        }
    }

    private static Node leaf(ItemStack stack, ResourceLocation branchRecipe, int amount,
                             boolean truncated, boolean cycle, boolean blacklisted) {
        return new Node(stack, null, branchRecipe, amount, truncated, cycle, blacklisted, 0, "");
    }

    // ---------- 候选与过滤 ----------

    private static List<Candidate> eligibleCandidates(RecipeManager recipes, RegistryAccess registryAccess,
                                                      Item target, LinkedHashSet<Item> path, Set<Item> blacklist,
                                                      Set<String> bannedMods) {
        var result = new ArrayList<Candidate>();
        for (Candidate candidate : listCandidates(recipes, registryAccess, target)) {
            if (isCircular(recipes, registryAccess, target, candidate, path)) {
                continue;
            }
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

    private static boolean isCircular(RecipeManager recipes, RegistryAccess registryAccess,
                                      Item target, Candidate candidate, LinkedHashSet<Item> path) {
        for (ItemStack input : candidate.inputs()) {
            Item in = input.getItem();
            if (path.contains(in)) {
                return true;
            }
            for (Candidate inputRecipe : listCandidates(recipes, registryAccess, in)) {
                for (ItemStack back : inputRecipe.inputs()) {
                    if (back.getItem() == target) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static List<Candidate> listCandidates(RecipeManager recipes, RegistryAccess registryAccess, Item target) {
        List<Candidate> candidates = new ArrayList<>();
        for (RecipeHolder<CraftingRecipe> holder : recipes.getAllRecipesFor(RecipeType.CRAFTING)) {
            ItemStack result = holder.value().getResultItem(registryAccess);
            if (result.is(target)) {
                candidates.add(toCandidate(holder, result));
            }
        }
        for (RecipeHolder<SmeltingRecipe> holder : recipes.getAllRecipesFor(RecipeType.SMELTING)) {
            ItemStack result = holder.value().getResultItem(registryAccess);
            if (result.is(target)) {
                candidates.add(toCandidate(holder, result));
            }
        }
        return candidates;
    }

    private static Candidate toCandidate(RecipeHolder<?> holder, ItemStack output) {
        List<ItemStack> inputs = new ArrayList<>();
        for (Ingredient ingredient : holder.value().getIngredients()) {
            if (ingredient.isEmpty()) {
                continue;
            }
            ItemStack[] stacks = ingredient.getItems();
            if (stacks.length > 0) {
                inputs.add(stacks[0]);
            }
        }
        return new Candidate(holder.id(), output, inputs, modAffinityScore(output, inputs));
    }

    /** 模组亲和评分：模组物品的配方中，同命名空间输入材料的数量 */
    private static int modAffinityScore(ItemStack output, List<ItemStack> inputs) {
        String namespace = output.getItem().builtInRegistryHolder().key().location().getNamespace();
        if ("minecraft".equals(namespace)) {
            return 0;
        }
        int score = 0;
        for (ItemStack input : inputs) {
            if (namespace.equals(input.getItem().builtInRegistryHolder().key().location().getNamespace())) {
                score++;
            }
        }
        return score;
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
        if (node.recipeId != null) {
            recipeItems.add(node.output.getItem());
        }
        if (node.amount > 0) {
            maxAmounts.merge(node.output.getItem(), node.amount, Math::max);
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
                sb.append(',');
            }
            sb.append(entry.getKey()).append('*').append(entry.getValue()).append('*').append(0);
        }
        return sb.toString();
    }
}

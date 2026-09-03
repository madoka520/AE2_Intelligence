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
 * 阶段 A：合成树引擎（纯逻辑，无界面）。
 * <p>
 * 给定目标物品，从原版配方（工作台合成 + 熔炼）递归展开合成依赖树：
 * - 配方选择遵循"模组材料优先"：模组物品的配方若使用同模组材料则优先；
 * - 环检测：配方链出现循环时该节点标记为环并停止展开；
 * - 截断集合：产物命中截断项的节点不继续向下展开。
 */
public final class RecipeTreeResolver {

    private static final int MAX_DEPTH = 16;

    /**
     * 树节点。recipeId 为 null 表示原材料（无配方）；
     * truncated 为 true 表示被玩家选为截断点，不再展开。
     */
    public static final class Node {
        public final ItemStack output;
        public final ResourceLocation recipeId;
        public final boolean truncated;
        public final boolean cycle;
        public final List<ItemStack> inputs = new ArrayList<>();
        public final List<Node> children = new ArrayList<>();

        Node(ItemStack output, ResourceLocation recipeId, boolean truncated, boolean cycle) {
            this.output = output;
            this.recipeId = recipeId;
            this.truncated = truncated;
            this.cycle = cycle;
        }
    }

    /** 单个候选配方：产物 + 配方 id + 输入代表物品，附带优先级评分 */
    private record Candidate(ResourceLocation recipeId, ItemStack output, List<ItemStack> inputs, int score) {
    }

    public static Node resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target, Set<Item> truncations) {
        return resolve(recipes, registryAccess, target, truncations, new LinkedHashSet<>(), 0);
    }

    private static Node resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                                Set<Item> truncations, LinkedHashSet<Item> visiting, int depth) {
        ItemStack stack = new ItemStack(target);
        if (truncations.contains(target)) {
            return new Node(stack, null, true, false);
        }
        if (visiting.contains(target)) {
            return new Node(stack, null, false, true);
        }
        if (depth >= MAX_DEPTH) {
            return new Node(stack, null, false, false);
        }

        Candidate best = findBestRecipe(recipes, registryAccess, target);
        if (best == null) {
            return new Node(stack, null, false, false); // 原材料
        }

        visiting.add(target);
        Node node = new Node(best.output(), best.recipeId(), false, false);
        node.inputs.addAll(best.inputs());

        Set<Item> seen = new LinkedHashSet<>();
        for (ItemStack input : best.inputs()) {
            if (input.isEmpty() || !seen.add(input.getItem())) {
                continue;
            }
            node.children.add(resolve(recipes, registryAccess, input.getItem(), truncations, visiting, depth + 1));
        }
        visiting.remove(target);
        return node;
    }

    /**
     * 在工作台与熔炼配方中找出产出该物品的候选，按评分取最优。
     * 评分规则：模组物品（非 minecraft 命名空间）时，输入中同命名空间材料的数量越多越优先，
     * 同分保持注册顺序（原版配方在前）。
     */
    private static Candidate findBestRecipe(RecipeManager recipes, RegistryAccess registryAccess, Item target) {
        List<Candidate> candidates = new ArrayList<>();

        for (RecipeHolder<CraftingRecipe> holder : recipes.getAllRecipesFor(RecipeType.CRAFTING)) {
            ItemStack result = holder.value().getResultItem(registryAccess);
            if (result.is(target)) {
                candidates.add(toCandidate(holder.id(), result, holder.value().getIngredients()));
            }
        }
        for (RecipeHolder<SmeltingRecipe> holder : recipes.getAllRecipesFor(RecipeType.SMELTING)) {
            ItemStack result = holder.value().getResultItem(registryAccess);
            if (result.is(target)) {
                candidates.add(toCandidate(holder.id(), result, holder.value().getIngredients()));
            }
        }

        return candidates.stream()
                .max(Comparator.comparingInt(Candidate::score))
                .orElse(null);
    }

    private static Candidate toCandidate(ResourceLocation id, ItemStack output, List<Ingredient> ingredients) {
        List<ItemStack> inputs = new ArrayList<>();
        for (Ingredient ingredient : ingredients) {
            if (ingredient.isEmpty()) {
                continue;
            }
            ItemStack[] stacks = ingredient.getItems();
            if (stacks.length > 0) {
                inputs.add(stacks[0]);
            }
        }
        return new Candidate(id, output, inputs, modAffinityScore(output, inputs));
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
}

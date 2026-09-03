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
        /** 编码样板的估算字节数（NBT 长度），0 表示未知/不适用 */
        public final int bytes;
        /** 材料汇总："物品id*数量,..."（数量按占用的合成格数计） */
        public final String inputsSummary;
        public final List<ItemStack> inputs = new ArrayList<>();
        public final List<Node> children = new ArrayList<>();

        Node(ItemStack output, ResourceLocation recipeId, boolean truncated, boolean cycle,
             int bytes, String inputsSummary) {
            this.output = output;
            this.recipeId = recipeId;
            this.truncated = truncated;
            this.cycle = cycle;
            this.bytes = bytes;
            this.inputsSummary = inputsSummary;
        }
    }

    /** 单个候选配方：产物 + 配方 id + 输入代表物品，附带优先级评分 */
    private record Candidate(ResourceLocation recipeId, ItemStack output, List<ItemStack> inputs, int score,
                             RecipeHolder<?> holder) {
    }

    public static Node resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target, Set<Item> truncations) {
        return resolve(recipes, registryAccess, target, truncations, new LinkedHashSet<>(), 0);
    }

    private static Node resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                                Set<Item> truncations, LinkedHashSet<Item> visiting, int depth) {
        ItemStack stack = new ItemStack(target);
        if (truncations.contains(target)) {
            return new Node(stack, null, true, false, 0, "");
        }
        if (visiting.contains(target)) {
            return new Node(stack, null, false, true, 0, "");
        }
        if (depth >= MAX_DEPTH) {
            return new Node(stack, null, false, false, 0, "");
        }

        Candidate best = findBestRecipe(recipes, registryAccess, target, visiting);
        if (best == null) {
            boolean hadRecipes = !listCandidates(recipes, registryAccess, target).isEmpty();
            // 有配方但全部成环 → 环节点；完全没有配方 → 原材料
            return new Node(stack, null, false, hadRecipes, 0, "");
        }

        visiting.add(target);
        int bytes = computeBytes(registryAccess, best);
        Node node = new Node(best.output(), best.recipeId(), false, false, bytes, summarizeInputs(best));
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
     * 在工作台与熔炼配方中找出产出该物品的候选，剔除会构成"分解-重组环"的配方后按评分取最优。
     * <p>
     * 环判定（三个节点即可检出）：为 X 选择配方 R 时，若
     * a) R 的某个输入已在当前解析路径上（祖先循环），或
     * b) R 的某个输入 I 的某条配方又以 X 为输入（如 铁锭←铁块分解、铁块←9铁锭），
     * 则 R 视为环配方跳过。全部候选皆环时返回 null（上层标记为环节点）。
     */
    private static Candidate findBestRecipe(RecipeManager recipes, RegistryAccess registryAccess,
                                            Item target, LinkedHashSet<Item> path) {
        Candidate best = null;
        for (Candidate candidate : listCandidates(recipes, registryAccess, target)) {
            if (isCircular(recipes, registryAccess, target, candidate, path)) {
                continue;
            }
            if (best == null || candidate.score() > best.score()) {
                best = candidate;
            }
        }
        return best;
    }

    private static boolean isCircular(RecipeManager recipes, RegistryAccess registryAccess,
                                      Item target, Candidate candidate, LinkedHashSet<Item> path) {
        for (ItemStack input : candidate.inputs()) {
            Item in = input.getItem();
            // a) 输入是自己的祖先（含目标链上的任何节点）
            if (path.contains(in)) {
                return true;
            }
            // b) 输入的某条配方反过来以 target 为输入（分解-重组三角）
            for (Candidate inputRecipe : listCandidates(recipes, registryAccess, in)) {
                for (ItemStack inputRecipeInput : inputRecipe.inputs()) {
                    if (inputRecipeInput.getItem() == target) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** 列出产出该物品的全部候选配方（不评分过滤） */
    private static List<Candidate> listCandidates(RecipeManager recipes, RegistryAccess registryAccess, Item target) {
        List<Candidate> candidates = new ArrayList<>();
        for (RecipeHolder<CraftingRecipe> holder : recipes.getAllRecipesFor(RecipeType.CRAFTING)) {
            ItemStack result = holder.value().getResultItem(registryAccess);
            if (result.is(target)) {
                candidates.add(toCandidate(holder, result, holder.value().getIngredients()));
            }
        }
        for (RecipeHolder<SmeltingRecipe> holder : recipes.getAllRecipesFor(RecipeType.SMELTING)) {
            ItemStack result = holder.value().getResultItem(registryAccess);
            if (result.is(target)) {
                candidates.add(toCandidate(holder, result, holder.value().getIngredients()));
            }
        }
        return candidates;
    }

    /** 用 AE2 真实编码器构建样板并测量其 NBT 长度，作为"占用字节"的估算 */
    private static int computeBytes(RegistryAccess registryAccess, Candidate candidate) {
        try {
            ItemStack pattern;
            if (candidate.holder().value() instanceof CraftingRecipe crafting) {
                pattern = appeng.core.definitions.AEItems.CRAFTING_PATTERN.stack();
                ItemStack[] grid = new ItemStack[9];
                List<Ingredient> ingredients = crafting.getIngredients();
                for (int i = 0; i < 9; i++) {
                    if (i < ingredients.size()) {
                        Ingredient ingredient = ingredients.get(i);
                        ItemStack[] options = ingredient.getItems();
                        grid[i] = options.length > 0 ? options[0] : ItemStack.EMPTY;
                    } else {
                        grid[i] = ItemStack.EMPTY;
                    }
                }
                appeng.crafting.pattern.AECraftingPattern.encode(
                        pattern, castHolder(candidate.holder()), grid,
                        candidate.output(), false, false);
            } else {
                pattern = appeng.core.definitions.AEItems.PROCESSING_PATTERN.stack();
                var in = new ArrayList<appeng.api.stacks.GenericStack>();
                for (ItemStack input : candidate.inputs()) {
                    in.add(appeng.api.stacks.GenericStack.fromItemStack(input));
                }
                var out = List.of(appeng.api.stacks.GenericStack.fromItemStack(candidate.output()));
                appeng.crafting.pattern.AEProcessingPattern.encode(pattern, in, out);
            }
            var tag = pattern.save(registryAccess);
            return tag.toString().length();
        } catch (Exception e) {
            return 0;
        }
    }

    @SuppressWarnings("unchecked")
    private static RecipeHolder<CraftingRecipe> castHolder(RecipeHolder<?> holder) {
        return (RecipeHolder<CraftingRecipe>) holder;
    }

    /** 材料数量汇总："id*数量,..."（每种材料占用的合成格数） */
    private static String summarizeInputs(Candidate candidate) {
        var counts = new java.util.LinkedHashMap<String, Integer>();
        for (ItemStack input : candidate.inputs()) {
            String id = input.getItem().builtInRegistryHolder().key().location().toString();
            counts.merge(id, 1, Integer::sum);
        }
        var sb = new StringBuilder();
        for (var entry : counts.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(entry.getKey()).append('*').append(entry.getValue());
        }
        return sb.toString();
    }

    private static Candidate toCandidate(RecipeHolder<?> holder, ItemStack output, List<Ingredient> ingredients) {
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
        return new Candidate(holder.id(), output, inputs, modAffinityScore(output, inputs), holder);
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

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

    /** 候选配方信息（供界面列举与切换） */
    public record AltInfo(ResourceLocation recipeId, int outputCount, String inputsSummary) {
    }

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
        /** 该物品在黑名单中（不展开、配方中也不选用它作材料） */
        public final boolean blacklisted;
        public final List<ItemStack> inputs = new ArrayList<>();
        public final List<Node> children = new ArrayList<>();

        Node(ItemStack output, ResourceLocation recipeId, boolean truncated, boolean cycle,
             int bytes, String inputsSummary, boolean blacklisted) {
            this.output = output;
            this.recipeId = recipeId;
            this.truncated = truncated;
            this.cycle = cycle;
            this.bytes = bytes;
            this.inputsSummary = inputsSummary;
            this.blacklisted = blacklisted;
        }
    }

    /** 单个候选配方：产物 + 配方 id + 输入代表物品，附带优先级评分 */
    private record Candidate(ResourceLocation recipeId, ItemStack output, List<ItemStack> inputs, int score,
                             RecipeHolder<?> holder, java.util.Set<String> substitutableIds) {
    }

    public static Node resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                               Set<Item> truncations, Set<Item> blacklist) {
        return resolve(recipes, registryAccess, target, truncations, blacklist, Set.of(),
                java.util.Map.of(), null, new LinkedHashSet<>(), 0);
    }

    public static Node resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                               Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods) {
        return resolve(recipes, registryAccess, target, truncations, blacklist, bannedMods,
                java.util.Map.of(), null, new LinkedHashSet<>(), 0);
    }

    /**
     * 带配方选择的解析。
     *
     * @param recipeChoices 玩家的显式配方选择（物品 → 配方 id），优先于自动评分
     * @param altOut        输出：多配方物品的候选清单（物品 id → 候选列表），可为 null
     */
    public static Node resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                               Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods,
                               java.util.Map<String, String> recipeChoices,
                               java.util.Map<String, List<AltInfo>> altOut) {
        return resolve(recipes, registryAccess, target, truncations, blacklist, bannedMods,
                recipeChoices, altOut, new LinkedHashSet<>(), 0);
    }

    private static Node resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                                Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods,
                                java.util.Map<String, String> recipeChoices,
                                java.util.Map<String, List<AltInfo>> altOut,
                                LinkedHashSet<Item> visiting, int depth) {
        ItemStack stack = new ItemStack(target);
        if (truncations.contains(target)) {
            return new Node(stack, null, true, false, 0, "", false);
        }
        if (visiting.contains(target)) {
            return new Node(stack, null, false, true, 0, "", blacklist.contains(target) || isModBanned(target, bannedMods));
        }
        if (depth >= MAX_DEPTH) {
            return new Node(stack, null, false, false, 0, "", blacklist.contains(target) || isModBanned(target, bannedMods));
        }

        var eligible = eligibleCandidates(recipes, registryAccess, target, visiting, blacklist, bannedMods);
        Candidate best = pickByChoice(eligible, recipeChoices.get(
                target.builtInRegistryHolder().key().location().toString()));
        if (best == null && !eligible.isEmpty()) {
            best = eligible.get(0);
        }
        if (altOut != null) {
            var all = listCandidates(recipes, registryAccess, target);
            if (all.size() > 1) {
                var list = new ArrayList<AltInfo>();
                for (Candidate c : all) {
                    if (eligible.contains(c)) {
                        list.add(new AltInfo(c.recipeId(), c.output().getCount(), summarizeInputs(c)));
                    }
                }
                if (list.size() > 1) {
                    altOut.put(target.builtInRegistryHolder().key().location().toString(), list);
                }
            }
        }
        if (best == null) {
            boolean hadRecipes = !listCandidates(recipes, registryAccess, target).isEmpty();
            // 有配方但全部成环 → 环节点；完全没有配方 → 原材料
            return new Node(stack, null, false, hadRecipes, 0, "", blacklist.contains(target) || isModBanned(target, bannedMods));
        }

        visiting.add(target);
        int bytes = computeBytes(best);
        Node node = new Node(best.output(), best.recipeId(), false, false, bytes, summarizeInputs(best), false);
        node.inputs.addAll(best.inputs());

        Set<Item> seen = new LinkedHashSet<>();
        for (ItemStack input : best.inputs()) {
            if (input.isEmpty() || !seen.add(input.getItem())) {
                continue;
            }
            node.children.add(resolve(recipes, registryAccess, input.getItem(), truncations, blacklist, bannedMods, recipeChoices, altOut, visiting, depth + 1));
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
    /** 过滤出可用候选（去环、去黑名单/屏蔽模组材料），按评分排序 */
    private static List<Candidate> eligibleCandidates(RecipeManager recipes, RegistryAccess registryAccess,
                                                      Item target, LinkedHashSet<Item> path, Set<Item> blacklist,
                                                      Set<String> blacklistMods) {
        var result = new ArrayList<Candidate>();
        for (Candidate candidate : listCandidates(recipes, registryAccess, target)) {
            if (isCircular(recipes, registryAccess, target, candidate, path)) {
                continue;
            }
            boolean usesBlacklisted = false;
            for (ItemStack input : candidate.inputs()) {
                if (blacklist.contains(input.getItem()) || isModBanned(input.getItem(), blacklistMods)) {
                    usesBlacklisted = true;
                    break;
                }
            }
            if (!usesBlacklisted) {
                result.add(candidate);
            }
        }
        result.sort(Comparator.comparingInt(Candidate::score).reversed());
        return result;
    }

    /** 玩家显式选择优先，否则取评分最高 */
    private static Candidate pickByChoice(List<Candidate> eligible, String chosenRecipeId) {
        if (chosenRecipeId != null) {
            for (Candidate c : eligible) {
                if (c.recipeId().toString().equals(chosenRecipeId)) {
                    return c;
                }
            }
        }
        return null;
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

    /**
     * AE2 同源字节公式（见 ICraftingSimulationState#addStackBytes 与 CraftingCalculation）：
     * 每个配方树节点 8 字节 + 每个物品堆 amount/amountPerByte×8（合成存储为普通存储 8 倍）。
     * 每字节数量经 AE2 运行时 API 获取，每堆向上取整，与下单确认界面的计数同源。
     */
    private static int computeBytes(Candidate candidate) {
        double amountPerByte = appeng.api.stacks.AEItemKey.of(candidate.inputs().isEmpty()
                ? candidate.output() : candidate.inputs().get(0)).getType().getAmountPerByte();
        double bytes = 8; // 本配方节点
        var counts = new java.util.LinkedHashMap<String, Integer>();
        for (ItemStack input : candidate.inputs()) {
            counts.merge(input.getItem().builtInRegistryHolder().key().location().toString(), 1, Integer::sum);
        }
        for (int count : counts.values()) {
            bytes += Math.ceil(count * 8.0 / amountPerByte);
        }
        bytes += Math.ceil(candidate.output().getCount() * 8.0 / amountPerByte);
        return (int) bytes;
    }

    @SuppressWarnings("unchecked")
    private static RecipeHolder<CraftingRecipe> castHolder(RecipeHolder<?> holder) {
        return (RecipeHolder<CraftingRecipe>) holder;
    }

    /** 材料数量汇总："id*数量*0|1,..."（第三位 1=矿辞类可替换材料） */
    private static String summarizeInputs(Candidate candidate) {
        var counts = new java.util.LinkedHashMap<String, int[]>();
        for (ItemStack input : candidate.inputs()) {
            String id = input.getItem().builtInRegistryHolder().key().location().toString();
            counts.computeIfAbsent(id, k -> new int[2])[0]++;
        }
        var sb = new StringBuilder();
        for (var entry : counts.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(entry.getKey()).append('*').append(entry.getValue()[0])
              .append('*').append(candidate.substitutableIds().contains(entry.getKey()) ? 1 : 0);
        }
        return sb.toString();
    }

    private static Candidate toCandidate(RecipeHolder<?> holder, ItemStack output, List<Ingredient> ingredients) {
        List<ItemStack> inputs = new ArrayList<>();
        var substitutable = new java.util.HashSet<String>();
        for (Ingredient ingredient : ingredients) {
            if (ingredient.isEmpty()) {
                continue;
            }
            ItemStack[] stacks = ingredient.getItems();
            if (stacks.length > 0) {
                inputs.add(stacks[0]);
                if (stacks.length > 1) {
                    // 矿辞/标签类材料：多选项，编码时默认允许替换
                    substitutable.add(stacks[0].getItem().builtInRegistryHolder().key().location().toString());
                }
            }
        }
        return new Candidate(holder.id(), output, inputs, modAffinityScore(output, inputs), holder, substitutable);
    }

    /** 该物品的命名空间是否在被屏蔽模组列表中 */
    private static boolean isModBanned(Item item, Set<String> bannedMods) {
        return bannedMods.contains(item.builtInRegistryHolder().key().location().getNamespace());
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

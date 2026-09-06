package io.github.madoka520.ae2intelligence.crafting;

import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver.ExternalRecipe;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 候选配方溯源：从原版配方索引 + JEI 收割的外部配方中取出某产物的全部候选，
 * 并决定标签成分的代表变体与机器/方式显示名。从 RecipeTreeResolver 抽出，
 * 解析器只负责树的展开与剪枝。
 */
public final class RecipeSource {

    /** 索引条目：配方 + 索引期已算好的产物（查询转候选时不再重复 getResultItem） */
    private record IndexedRecipe(RecipeHolder<?> holder, ItemStack result) {
    }

    private final Map<Item, List<IndexedRecipe>> recipeIndex;
    private final Map<Item, List<ExternalRecipe>> external;
    private final RegistryAccess registryAccess;

    /**
     * 原版配方索引的全局缓存（按 RecipeManager/RegistryAccess 引用为键）。
     * 每次节点交互（截断/选配方/换目标/样板展开）都会重解析整棵树并重建
     * {@code RecipeSource}——不缓存的话等于每次点击都全量重扫配方管理器、
     * 逐条调 getResultItem，大整合包（数万配方）下是服务器线程的明显开销。
     * 两个引用只在数据包重载时被整体替换（引用变化），据此自动失效重建，
     * 无需订阅重载事件。外部配方（JEI 收割）按部件暂存、随时更新，不进缓存。
     */
    private static volatile VanillaIndexCache indexCache;

    /** 缓存条目：构建索引时的两个身份 + 索引本体（任一身份变化即失效） */
    private record VanillaIndexCache(RecipeManager recipes, RegistryAccess registryAccess,
                                     Map<Item, List<IndexedRecipe>> index) {
    }

    /** 构建时取（或复用）全量原版配方索引，暂存 JEI 外部配方与注册表访问器 */
    RecipeSource(RecipeManager recipes, RegistryAccess registryAccess,
                 Map<Item, List<ExternalRecipe>> externalRecipes) {
        this.recipeIndex = vanillaIndex(recipes, registryAccess);
        this.external = externalRecipes;
        this.registryAccess = registryAccess;
    }

    /** 某产物的全部候选（原版 + 外部），含标签代表选择与空输入过滤 */
    List<Candidate> candidates(Item target) {
        List<Candidate> candidates = new ArrayList<>();
        for (IndexedRecipe recipe : this.recipeIndex.getOrDefault(target, List.of())) {
            candidates.add(toCandidate(recipe));
        }
        for (ExternalRecipe ext : this.external.getOrDefault(target, List.of())) {
            Item output = BuiltInRegistries.ITEM.get(ResourceLocation.parse(ext.outputItemId()));
            ItemStack outputStack = new ItemStack(output, Math.max(1, ext.outputCount()));
            // JEI 收割的外部机器配方：分类 uid 记入候选，客户端据此查 JEI 拿机器名/催化剂图标
            candidates.add(new Candidate(externalIdOf(ext), outputStack, ext.inputs(),
                    false, modAffinityScore(outputStack, ext.inputs()), "机器", "minecraft:dispenser", false,
                    ext.category() == null ? "" : ext.category()));
        }
        // 只要存在提得出材料的候选，就丢弃提不出材料的原版条目
        // （不规范实现的模组配方 getIngredients 为空，留着只会成为树上的死分支）
        boolean hasReal = candidates.stream().anyMatch(c -> !c.inputs().isEmpty());
        if (hasReal) {
            candidates.removeIf(c -> c.inputs().isEmpty());
        }
        // 外部配方只补缺口：与原版候选"材料+产物"完全一致的收割条目剔除——
        // 否则同一条配方会在机器行出现两个入口（真配方 id + 收割合成 id，
        // 如 AE2 压印器配方被 EMI 收割后与原版索引条目并列）
        var realKeys = new HashSet<String>();
        for (Candidate c : candidates) {
            if (!c.inputs().isEmpty() && !EXTERNAL_NAMESPACE.equals(c.recipeId().getNamespace())) {
                realKeys.add(dedupeKey(c));
            }
        }
        if (!realKeys.isEmpty()) {
            candidates.removeIf(c -> EXTERNAL_NAMESPACE.equals(c.recipeId().getNamespace())
                    && realKeys.contains(dedupeKey(c)));
        }
        // 不做全局去重：同材料的多机器候选由 doResolve 分组为一个配方节点（机器并列、玩家点选）
        return candidates;
    }

    /** 取原版配方索引：缓存命中直接复用，RecipeManager/RegistryAccess 引用变化（数据包重载）时重建 */
    private static Map<Item, List<IndexedRecipe>> vanillaIndex(RecipeManager recipes,
                                                               RegistryAccess registryAccess) {
        var cached = indexCache;
        if (cached == null || cached.recipes() != recipes || cached.registryAccess() != registryAccess) {
            cached = new VanillaIndexCache(recipes, registryAccess, buildIndex(recipes, registryAccess));
            indexCache = cached;
        }
        return cached.index();
    }

    /**
     * 一次性索引所有配方（按产物分组）。个别配方 getResultItem 异常时跳过，
     * 不影响整树解析
     */
    private static Map<Item, List<IndexedRecipe>> buildIndex(RecipeManager recipes, RegistryAccess registryAccess) {
        var index = new LinkedHashMap<Item, List<IndexedRecipe>>();
        for (RecipeHolder<?> holder : recipes.getRecipes()) {
            ItemStack result;
            try {
                result = holder.value().getResultItem(registryAccess);
            } catch (Exception e) {
                continue;
            }
            if (result == null || result.isEmpty()) {
                continue;
            }
            index.computeIfAbsent(result.getItem(), k -> new ArrayList<>()).add(new IndexedRecipe(holder, result));
        }
        return index;
    }

    /**
     * 原版索引条目 → 候选：逐成分提取材料（空成分跳过；标签成分选"源头"变体作代表），
     * 再生成方式显示名/图标（工作台/压印器/机器…）与模组亲和评分。
     * 提不出材料的配方保留为空输入候选，交给外部配方取代。
     */
    private Candidate toCandidate(IndexedRecipe recipe) {
        List<ItemStack> inputs = new ArrayList<>();
        for (Ingredient ingredient : recipe.holder().value().getIngredients()) {
            if (ingredient.isEmpty()) {
                continue;
            }
            ItemStack[] stacks = ingredient.getItems();
            if (stacks.length > 0) {
                // 标签成分（可替代材料）：选"源头"变体作代表，而不是机械取第一个成员。
                // 例：照明面板标签 [亮色,半暗,暗色]——半暗直接由基础材料合成，
                // 亮/暗只是组内互相转换；取亮色会让树多垫一层无谓的转换
                inputs.add(new ItemStack(this.bestTagRepresentative(stacks)));
            }
        }
        // 提不出材料的配方（模组未实现 vanilla getIngredients）保留为空输入候选，
        // 由 JEI 收割的外部配方在 candidates 中取代
        Recipe<?> value = recipe.holder().value();
        Candidate.Method method = Candidate.methodInfo(value);
        var typeId = BuiltInRegistries.RECIPE_TYPE.getKey(value.getType());
        return new Candidate(recipe.holder().id(), recipe.result(), inputs, value instanceof CraftingRecipe,
                modAffinityScore(recipe.result(), inputs), method.label(), method.icon(),
                Candidate.needsFluid(value), typeId == null ? "" : typeId.toString());
    }

    /**
     * 标签成分（可替代材料组）的代表作选择：按标签顺序取第一个"源头"变体——
     * 即存在一条配方，其输入不全是同标签成员（不是组内纯转换）。
     * 例：照明面板标签 [亮色, 半暗, 暗色]——半暗由荧石粉/石英玻璃/铁/红石直接合成（源头），
     * 亮色 ← 半暗、暗色 ← 亮色都是组内转换；选半暗可避免树里多一层无谓转换。
     * 找不到源头（全为纯转换/无配方）时回退第一个成员（标签通常原版在前，安全）。
     */
    private Item bestTagRepresentative(ItemStack[] stacks) {
        if (stacks.length <= 1) {
            return stacks[0].getItem();
        }
        var members = new HashSet<Item>();
        for (ItemStack stack : stacks) {
            members.add(stack.getItem());
        }
        for (ItemStack stack : stacks) {
            Item member = stack.getItem();
            for (IndexedRecipe recipe : this.recipeIndex.getOrDefault(member, List.of())) {
                boolean anyInput = false;
                boolean pureConversion = true;
                for (Ingredient ingredient : recipe.holder().value().getIngredients()) {
                    if (ingredient.isEmpty()) {
                        continue;
                    }
                    anyInput = true;
                    ItemStack[] options = ingredient.getItems();
                    boolean allMember = options.length > 0;
                    for (ItemStack option : options) {
                        if (!members.contains(option.getItem())) {
                            allMember = false;
                            break;
                        }
                    }
                    if (!allMember) {
                        pureConversion = false;   // 有标签外的材料 → 不是组内转换
                        break;
                    }
                }
                if (anyInput && !pureConversion) {
                    return member;   // 该变体可直接由外部材料合成：选它
                }
            }
        }
        return stacks[0].getItem();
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

    /** 外部（收割）配方合成 id 的命名空间前缀，服务端据此区分原版候选与收割候选 */
    private static final String EXTERNAL_NAMESPACE = "ae2intelligence";

    /** 外部配方的确定性 id（内容哈希，跨会话稳定，供配方选择/编辑引用） */
    public static ResourceLocation externalIdOf(ExternalRecipe ext) {
        var sb = new StringBuilder(ext.outputItemId()).append('x').append(ext.outputCount());
        for (ItemStack input : ext.inputs()) {
            sb.append('+').append(input.getItem().builtInRegistryHolder().key().location());
        }
        return ResourceLocation.fromNamespaceAndPath(EXTERNAL_NAMESPACE,
                "jei/" + Integer.toHexString(sb.toString().hashCode()));
    }

    /** 配方等效键：材料（含数量、排序）+ 产物与数量 */
    static String dedupeKey(Candidate candidate) {
        var ids = new ArrayList<String>();
        for (ItemStack input : candidate.inputs()) {
            ids.add(input.getItem().builtInRegistryHolder().key().location().toString());
        }
        Collections.sort(ids);
        return String.join("+", ids) + ">"
                + candidate.output().getItem().builtInRegistryHolder().key().location()
                + "x" + candidate.output().getCount();
    }
}

/**
 * 一条候选配方（树解析与分组的最小单元）：
 * 产物 + 材料 + 方式显示（名/图标）+ 模组亲和评分 + 配方类型 uid。
 * 同材料的多个候选在解析器里合为一个配方节点（机器并列）。
 */
record Candidate(ResourceLocation recipeId, ItemStack output, List<ItemStack> inputs,
                 boolean crafting, int score, String method, String methodIcon, boolean fluid,
                 String typeUid) {

    /** 配方方式：显示名（tooltip）+ 代表物品图标（配方节点用） */
    record Method(String label, String icon) {
    }

    /**
     * 配方类型 → 通用兜底标签（"配方节点"用）：取类型 id 的路径部分（如 inscriber、smelting），无图标。
     * 显示名/图标的正式来源是客户端 EMI 分类查询（EmiMethodLookup）——EMI 原生覆盖 AE2
     * 全部分类，此前为 AE2 逐类写死的词条（压印器/充电器/水晶转化）已随之删除，零逐模组维护。
     */
    static Method methodInfo(Recipe<?> recipe) {
        // 注意用"配方类型"注册表而非序列化器：工作台的序列器是 crafting_shaped/shapeless，
        // 类型才是 minecraft:crafting；按序列器查会全部落进兜底分支
        var typeId = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        String key = typeId == null ? "" : typeId.toString();
        String path = key.contains(":") ? key.substring(key.indexOf(':') + 1) : key;
        return new Method(path.isEmpty() ? "机器" : path, "");
    }

    /** 转化配方的流体环境（水）也算材料：作为配方节点下的叶子展示 */
    static boolean needsFluid(Recipe<?> recipe) {
        return recipe instanceof appeng.recipes.transform.TransformRecipe transform
                && transform.getCircumstance().isFluid();
    }
}

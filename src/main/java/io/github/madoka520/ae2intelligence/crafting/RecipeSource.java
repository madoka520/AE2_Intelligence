package io.github.madoka520.ae2intelligence.crafting;

import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver.ExternalRecipe;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;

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
     * 锻造台转化配方三槽（template/base/addition）的反射字段缓存——字段包私有且无
     * getter（见 {@code toCandidate} 的锻造特判）。取不到（意外环境）为空表，
     * 该配方走通用路径提不出材料、被空候选过滤兜底。
     */
    private static final List<java.lang.reflect.Field> SMITHING_SLOTS = smithingSlotFields();

    private static List<java.lang.reflect.Field> smithingSlotFields() {
        try {
            var cls = net.minecraft.world.item.crafting.SmithingTransformRecipe.class;
            return List.of(accessible(cls, "template"), accessible(cls, "base"), accessible(cls, "addition"));
        } catch (ReflectiveOperationException e) {
            return List.of();
        }
    }

    private static java.lang.reflect.Field accessible(Class<?> cls, String name) throws ReflectiveOperationException {
        var field = cls.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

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
            // JEI 收割的外部机器配方：分类 uid 记入候选，客户端据此查 JEI 拿机器名/催化剂图标；
            // 非物品材料（流体 "id 毫桶数" / 化学品 "数量|键"）统一转成 MaterialSpec，
            // 树叶/渲染/截断/样板编码全部按键空间分派（见 MaterialSpec）
            candidates.add(new Candidate(externalIdOf(ext), outputStack, ext.inputs(),
                    false, candidateScore(externalIdOf(ext), outputStack, ext.inputs(),
                            ext.category() == null ? "" : ext.category()), "机器",
                    // 封包合成分类兜底图标 = 封包合成机(其 JEI 分类 EMI 侧查不到;
                    // JEI 侧分类可解析时查看器图标优先)——其余外部候选保持发射器
                    "packagedauto:package_recipe".equals(ext.category())
                            ? "packagedauto:crafter" : "minecraft:dispenser",
                    null, materialsOf(ext), ext.category() == null ? "" : ext.category()));
        }
        // 只要存在提得出材料的候选（物品/流体/化学品任一），就丢弃全空的条目
        // （不规范实现的模组配方 getIngredients 为空，留着只会成为树上的死分支）。
        // 注意"有材料"必须三类一起判：化学结晶器这类配方只有浆液（化学品）输入、
        // 一个物品都没有——只看物品会让原版空候选挤掉带浆液信息的外部候选
        // （铀晶体树丢失纯净铀浆液、样板填不进浆液的根因）
        boolean hasReal = candidates.stream().anyMatch(c -> !c.inputs().isEmpty()
                || c.fluid() != null || !c.materials().isEmpty());
        if (hasReal) {
            candidates.removeIf(c -> c.inputs().isEmpty() && c.materials().isEmpty());
        }
        // 外部配方只补缺口，两条排除线：
        // ①同源副本：与原版候选同 dedupeKey 且分类 id == 原版配方类型 id（真配方的
        //   typeUid 装配方类型 id、收割条目装查看器分类 id，同一条配方两处登记的 id
        //   相同）的收割条目剔除——否则同一条配方会在机器行出现两个入口（真配方 id +
        //   收割合成 id，如 AE2 压印器配方被 EMI 收割后与原版索引并列）。
        //   **只比材料+产物的一刀切版本会误杀跨模组真机器**（2026-10-18 用户实锤
        //   "福鲁伊克斯石英磨粉只检测到 AE 系机器"）：磨粉场景全模组圈材料产物高度
        //   雷同，Mek 富集仓（mekanism:enriching）与 AE2 压印器（ae2:inscriber）撞键
        //   但分类对不上——那是另一台机器，必须保留并入同材料分组（methodNode 机器
        //   并列，熔炼+高炉同款机制）。
        // ②合成配方行恒唯一机器（S-45）：存在同键的真实**合成**候选时，该键的一切
        //   外部条目剔除——工作台人人都有，材料相同的机器版配方（扩展装配器等）并进
        //   合成行只会造成"工作台类型却多台机器"（2026-10-18 用户重申 S-45；
        //   同源判定收紧后这些条目从一刀切挡板里漏了进来，此线补上）。仅合成行如此：
        //   机器配方行的跨模组机器照常保留（①线的产出）
        var realKeyTypes = new HashSet<String>();
        var craftingKeys = new HashSet<String>();
        for (Candidate c : candidates) {
            if (!c.inputs().isEmpty() && !EXTERNAL_NAMESPACE.equals(c.recipeId().getNamespace())) {
                if (!c.typeUid().isEmpty()) {
                    realKeyTypes.add(dedupeKey(c) + "@" + c.typeUid());
                }
                if (c.crafting()) {
                    craftingKeys.add(dedupeKey(c));
                }
            }
        }
        if (!realKeyTypes.isEmpty() || !craftingKeys.isEmpty()) {
            candidates.removeIf(c -> {
                if (!EXTERNAL_NAMESPACE.equals(c.recipeId().getNamespace())) {
                    return false;
                }
                if (craftingKeys.contains(dedupeKey(c))) {
                    return true;   // 合成配方行：外部机器条目不进（S-45）
                }
                return !c.typeUid().isEmpty()
                        && realKeyTypes.contains(dedupeKey(c) + "@" + c.typeUid());
            });
        }
        // 诊断：过滤后仍含"全空"候选（物品/流体/化学品皆无）= 该物品的材料链有问题——
        // 外部收割没进 map（外部 0 条）或 hasReal 判定与预期不符
        long empties = candidates.stream().filter(c -> c.inputs().isEmpty()
                && c.materials().isEmpty() && c.fluid() == null).count();
        // 不做全局去重：同材料的多机器候选由 doResolve 分组为一个配方节点（机器并列、玩家点选）
        return candidates;
    }

    /**
     * 某产物的候选<b>配方组数</b>（同材料多机器合为一组）。≤1 = 无分支可选——
     * 选择记忆对它是空语义（单配方物品点机器只应记机器选择，写选择会让节点
     * 误挂"左键恢复全部配方"的锁定提示，用户实锤）
     */
    public static int groupCount(RecipeManager recipes, RegistryAccess registryAccess,
                                 Map<Item, List<ExternalRecipe>> externalRecipes, Item target) {
        var source = new RecipeSource(recipes, registryAccess, externalRecipes);
        var keys = new HashSet<String>();
        for (var c : source.candidates(target)) {
            keys.add(dedupeKey(c));
        }
        return keys.size();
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
        // 锻造台转化配方特判（2026-12-11 用户实锤"锻造台配方没有被识别到"）：
        // Recipe.getIngredients() 是 default 空表，原版大类里只有锻造不覆写它
        // （切石的 SingleItemRecipe/熔炼系都覆写）——template/base/addition 三字段包私有
        // 无 getter，反射取槽；不补这段，锻造配方会因"提不出材料"被空候选过滤整类丢弃。
        // SmithingTrimRecipe（模板复制）无固定产物，在索引层已被空产物过滤自然缺席。
        if (recipe.holder().value() instanceof net.minecraft.world.item.crafting.SmithingTransformRecipe smithing) {
            for (var field : SMITHING_SLOTS) {
                try {
                    if (!(field.get(smithing) instanceof Ingredient ingredient) || ingredient.isEmpty()) {
                        continue;
                    }
                    ItemStack[] stacks = ingredient.getItems();
                    if (stacks.length > 0) {
                        inputs.add(new ItemStack(this.bestTagRepresentative(stacks)));
                    }
                } catch (IllegalAccessException ignored) {
                    // 反射失效（意外环境）：跳过该槽，候选材料缺失由空候选过滤兜底
                }
            }
        } else {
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
        }
        // 提不出材料的配方（模组未实现 vanilla getIngredients）保留为空输入候选，
        // 由 JEI 收割的外部配方在 candidates 中取代
        Recipe<?> value = recipe.holder().value();
        Candidate.Method method = Candidate.methodInfo(value);
        var typeId = BuiltInRegistries.RECIPE_TYPE.getKey(value.getType());
        return new Candidate(recipe.holder().id(), recipe.result(), inputs, value instanceof CraftingRecipe,
                candidateScore(recipe.holder().id(), recipe.result(), inputs,
                        typeId == null ? "" : typeId.toString()),
                method.label(), method.icon(),
                Candidate.fluidEnvironment(value), List.of(),
                typeId == null ? "" : typeId.toString());
    }

    /**
     * 标签成分（可替代材料组）的代表作选择：按"原版优先 + 源头变体"双准则——
     * <ul>
     * <li>最优 = 原版（minecraft）成员且是"源头"（存在一条配方，其输入不全是同标签
     *     成员——不是组内纯转换）。例：{@code c:glass_blocks/cheap} 里原版玻璃
     *     （沙子烧成）与天境速沙玻璃（流沙烧成）都是源头，但标签成员序随模组加载序
     *     漂移，机械取首个会随机选中速沙玻璃（2026-10-18 用户实锤"石英玻璃材料只有
     *     速沙玻璃没有普通玻璃"）——原版成员对玩家永远是更标准的那块玻璃；</li>
     * <li>其次 = 标签序里第一个源头变体（避开组内纯转换垫层，照明面板标签
     *     [亮色,半暗,暗色]——半暗由基础材料直接合成，亮/暗只是组内互相转换）；</li>
     * <li>再次 = 首个原版成员；找不到任何判定时回退第一个成员（标签通常原版在前）。</li>
     * </ul>
     */
    private Item bestTagRepresentative(ItemStack[] stacks) {
        if (stacks.length <= 1) {
            return stacks[0].getItem();
        }
        var members = new HashSet<Item>();
        for (ItemStack stack : stacks) {
            members.add(stack.getItem());
        }
        Item firstSource = null;
        Item firstMinecraft = null;
        for (ItemStack stack : stacks) {
            Item member = stack.getItem();
            boolean minecraft = "minecraft".equals(
                    member.builtInRegistryHolder().key().location().getNamespace());
            if (minecraft && firstMinecraft == null) {
                firstMinecraft = member;
            }
            boolean source = this.isTagSource(member, members);
            if (source && firstSource == null) {
                firstSource = member;
            }
            if (minecraft && source) {
                return member;   // 原版 + 源头 = 最优代表（无论在标签里的次序）
            }
        }
        return firstSource != null ? firstSource
                : firstMinecraft != null ? firstMinecraft : stacks[0].getItem();
    }

    /** 成员是否"源头"变体：有配方且输入不全在本标签内（不是组内纯转换） */
    private boolean isTagSource(Item member, HashSet<Item> members) {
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
                return true;
            }
        }
        return false;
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

    /**
     * 候选排序综合分（TREE_SPEC S-54，2026-12-11 用户定稿"原版与模组自身的合成表排序优先"）：
     * <b>层级（千位）+ 模组亲和（个位）</b>，{@code eligibleCandidates} 按其降序稳定排序。
     * <ul>
     * <li><b>2000 原版</b>：配方 id 命名空间 = {@code minecraft}（工作台/熔炉等本家配方）；
     * 收割候选的合成 id 命名空间恒为本模组，不会误入此层。</li>
     * <li><b>1000 本家</b>（满足其一）：判据 a——机器是本模组的：配方类型 id（vanilla 候选）
     * / 查看器分类 id（收割候选）的命名空间 == 产物命名空间（模组自家机器的分类普遍是
     * 自家命名空间）；判据 b——参与物品全为本模组或原版：全部输入的命名空间
     * ∈ {minecraft, 产物命名空间}。</li>
     * <li><b>0 桥接</b>：其余（第三方机器 + 第三方材料参与的跨模组桥接）。</li>
     * </ul>
     * 次级键沿用模组亲和（同分稳定保序）；产物为原版物品时判据 b 退化为"材料全原版"。
     */
    private static int candidateScore(ResourceLocation recipeId, ItemStack output,
                                       List<ItemStack> inputs, String typeUid) {
        if ("minecraft".equals(recipeId.getNamespace())) {
            return 2000;
        }
        String outputNs = output.getItem().builtInRegistryHolder().key().location().getNamespace();
        boolean ownMachine = false;
        if (!typeUid.isEmpty() && typeUid.indexOf(':') >= 0) {
            ownMachine = outputNs.equals(typeUid.substring(0, typeUid.indexOf(':')));
        }
        boolean ownMaterials = true;
        for (ItemStack input : inputs) {
            String ns = input.getItem().builtInRegistryHolder().key().location().getNamespace();
            if (!"minecraft".equals(ns) && !ns.equals(outputNs)) {
                ownMaterials = false;
                break;
            }
        }
        return (ownMachine || ownMaterials ? 1000 : 0) + modAffinityScore(output, inputs);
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

    /** 外部配方的非物品材料 → 统一材料键列表 */
    private static List<MaterialSpec> materialsOf(ExternalRecipe ext) {
        return parseMaterials(ext.fluidInputs(), ext.chemicalInputs());
    }

    /**
     * 非物品材料的收割格式 → 统一材料键列表（public：样板编辑等复用）：
     * 流体 "id 毫桶数" / 化学品 "数量|键"
     */
    public static List<MaterialSpec> parseMaterials(List<String> fluidInputs, List<String> chemicalInputs) {
        var result = new ArrayList<MaterialSpec>();
        for (String spec : fluidInputs) {
            String[] seg = spec.split(" ");
            long amount = 0;
            try {
                amount = Long.parseLong(seg[seg.length - 1]);
            } catch (NumberFormatException ignored) {
                // 数量段异常：按未知（0）处理
            }
            result.add(new MaterialSpec(MaterialSpec.FLUID, seg[0], amount));
        }
        for (String spec : chemicalInputs) {
            int bar = spec.indexOf('|');
            String key = bar >= 0 ? spec.substring(bar + 1) : spec;
            long amount = 0;
            if (bar > 0) {
                try {
                    amount = Long.parseLong(spec.substring(0, bar));
                } catch (NumberFormatException ignored) {
                    // 数量段异常：按未知（0）处理
                }
            }
            result.add(new MaterialSpec(MaterialSpec.CHEMICAL, key, amount));
        }
        return result;
    }

    /** 转化配方的流体环境（样板编辑用它把流体编码为处理样板输入，如 水×1000mB）；非流体环境返回 null */
    @Nullable
    public static net.minecraft.world.level.material.Fluid fluidEnvironmentOf(Recipe<?> recipe) {
        return Candidate.fluidEnvironment(recipe);
    }

    /**
     * 样板输入列组装（编辑器预填与批量编码共用，六处合并写法的单一权威）：
     * 物品同类合并数量叠加（收割输入是按树"格数"语义展开的单件列表，不合并会拆成
     * 一格一个 ×1）；流体/化学品输入经 {@link MaterialSpec#toGenericStack} 按键空间编码
     * 追加在物品之后。
     */
    public static List<appeng.api.stacks.GenericStack> mergedInputs(List<ItemStack> itemInputs,
                                                                    List<String> fluidInputs,
                                                                    List<String> chemicalInputs) {
        var merged = new LinkedHashMap<Item, Integer>();
        for (ItemStack stack : itemInputs) {
            if (!stack.isEmpty()) {
                merged.merge(stack.getItem(), 1, Integer::sum);
            }
        }
        var inputs = new ArrayList<appeng.api.stacks.GenericStack>();
        for (var entry : merged.entrySet()) {
            inputs.add(appeng.api.stacks.GenericStack.fromItemStack(
                    new ItemStack(entry.getKey(), entry.getValue())));
        }
        for (var spec : parseMaterials(fluidInputs, chemicalInputs)) {
            var materialStack = spec.toGenericStack();
            if (materialStack != null) {
                inputs.add(materialStack);
            }
        }
        return inputs;
    }

    /**
     * 原版配方的材料 → 代表物品列表（每个非空材料取首个候选物品，空材料跳过）——
     * 处理样板没有摆放位置概念，输入列按"材料数"聚合（配合 {@link #mergedInputs} 合并同类）
     */
    public static List<ItemStack> representativeItems(List<Ingredient> ingredients) {
        var stacks = new ArrayList<ItemStack>();
        for (Ingredient ingredient : ingredients) {
            if (ingredient.isEmpty()) {
                continue;
            }
            ItemStack[] items = ingredient.getItems();
            if (items.length > 0) {
                stacks.add(items[0]);
            }
        }
        return stacks;
    }

    /** 按收割稳定 id（{@link #externalIdOf}）在收割暂存表里反查外部配方定义；查不到返回 null */
    @Nullable
    public static ExternalRecipe findExternal(Map<Item, List<ExternalRecipe>> externalRecipes, String recipeId) {
        for (var defs : externalRecipes.values()) {
            for (var def : defs) {
                if (externalIdOf(def).toString().equals(recipeId)) {
                    return def;
                }
            }
        }
        return null;
    }
}

/**
 * 一条候选配方（树解析与分组的最小单元）：
 * 产物 + 材料 + 方式显示（名/图标）+ 模组亲和评分 + 配方类型 uid。
 * 同材料的多个候选在解析器里合为一个配方节点（机器并列）。
 */
record Candidate(ResourceLocation recipeId, ItemStack output, List<ItemStack> inputs,
                 boolean crafting, int score, String method, String methodIcon,
                 @Nullable net.minecraft.world.level.material.Fluid fluid,
                 List<MaterialSpec> materials, String typeUid) {

    /** 配方方式：显示名（tooltip）+ 代表物品图标（配方节点用） */
    record Method(String label, String icon) {
    }

    /**
     * 配方类型 → 通用兜底标签（"配方节点"用）：取类型 id 的路径部分（如 inscriber、smelting）。
     * 显示名/图标的正式来源是客户端查看器分类查询（RecipeBrowsers/EMI/JEI）；
     * 查不到分类时（典型：纯 JEI 环境，AE2 只带 EMI 插件）用"类型 id 同名物品"作兜底图标
     * ——科技模组的机器方块普遍与配方类型同名（ae2:inscriber 既是类型也是方块物品），
     * 通用启发式零逐模组维护，客户端再用该物品的本地化悬浮名当机器名。
     */
    static Method methodInfo(Recipe<?> recipe) {
        // 注意用"配方类型"注册表而非序列化器：工作台的序列器是 crafting_shaped/shapeless，
        // 类型才是 minecraft:crafting；按序列器查会全部落进兜底分支
        var typeId = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        String key = typeId == null ? "" : typeId.toString();
        String path = key.contains(":") ? key.substring(key.indexOf(':') + 1) : key;
        String icon = "";
        if (typeId != null && BuiltInRegistries.ITEM.get(typeId) != Items.AIR) {
            icon = typeId.toString();
        }
        return new Method(path.isEmpty() ? "机器" : path, icon);
    }

    /**
     * 转化配方的流体环境：不限定水——返回环境要求的代表流体（标签环境取首个）。
     * 该流体是 AE2 一等材料（AEKey 空间物品/流体平级）：树上以流体本体叶子呈现，
     * 样板编辑直接把它编码为处理样板输入（如 水×1000mB），不引入任何桶形态；非流体环境返回 null。
     */
    @Nullable
    static net.minecraft.world.level.material.Fluid fluidEnvironment(Recipe<?> recipe) {
        if (recipe instanceof appeng.recipes.transform.TransformRecipe transform
                && transform.getCircumstance().isFluid()) {
            for (var fluid : transform.getCircumstance().getFluidsForRendering()) {
                if (fluid != net.minecraft.world.level.material.Fluids.EMPTY) {
                    return fluid;
                }
            }
        }
        return null;
    }
}

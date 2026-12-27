package io.github.madoka520.ae2intelligence.client.gui.browser;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import io.github.madoka520.ae2intelligence.crafting.records.ExternalRecipeDef;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * EMI 实现：收割走 byOutput 烘焙索引（免逐条构建布局），分类查询/工作台位/流体渲染
 * 直连 EMI API。就绪检查（配方索引已烘焙）是全部能力的统一入口。
 */
public class EmiBrowser implements RecipeBrowser {

    /** EMI 是否就绪（配方索引已烘焙；加载极早期或未安装时为 false） */
    @Override
    public boolean available() {
        try {
            EmiRecipeManager manager = EmiApi.getRecipeManager();
            return manager != null && !manager.getCategories().isEmpty();
        } catch (Throwable t) {
            return false;   // EMI 未初始化完成（客户端加载极早期）
        }
    }

    /**
     * EMI 的堆渲染器画流体（EmiStack 渲染路径，EMI 时代在本界面验证过观感正确：
     * 静置贴图 + tint，与 EMI 配方界面完全一致）。16px 基准，缩放由调用方 pose 负责。
     */
    @Override
    public boolean renderFluid(net.minecraft.client.gui.GuiGraphics context, int x, int y,
                               net.minecraft.world.level.material.Fluid fluid, int amountMb) {
        if (!available()) {
            return false;
        }
        EmiStack.of(fluid, amountMb).render(context, x, y, 0);
        return true;
    }

    // （化学品索引已随本分支 1.20.1 首版裁撤——材料上溯只保流体：按流体注册表反查
    //  建 EmiStack，"有机器配方的流体"（热力膨胀熔融体系等）照常上溯；气体等
    //  非物品非流体堆不进材料清单。）

    /**
     * 收集 EMI 中产出指定物品集合的全部配方（扁平列表，无需像 JEI 版那样为每条配方
     * 构建渲染布局再从槽位视图反推）。跳过 minecraft 命名空间
     * （服务端原版索引已精确覆盖，避免重复与失真）。
     */
    @Override
    public List<ExternalRecipeDef> harvest(Set<Item> targets) {
        if (!available() || targets.isEmpty()) {
            return List.of();
        }
        var manager = EmiApi.getRecipeManager();
        List<ExternalRecipeDef> result = new ArrayList<>();
        for (Item target : targets) {
            // 逐目标诊断计数：机器行无材料补不上链时，读日志即可定位卡在哪个跳过分支
            int scanned = 0;
            int unsupported = 0;
            int noOutput = 0;
            int noInputs = 0;
            int failed = 0;
            int before = result.size();
            for (EmiRecipe recipe : manager.getRecipesByOutput(EmiStack.of(target))) {
                scanned++;
                try {
                    switch (harvestRecipe(recipe, target, result)) {
                        case VERDICT_BLACKLISTED -> unsupported++;
                        case VERDICT_NO_OUTPUT -> noOutput++;
                        case VERDICT_NO_INPUTS -> noInputs++;
                        default -> { }   // VERDICT_ADDED：已收录
                    }
                } catch (Throwable ignored) {
                    failed++;
                }
            }
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[收割] {}: EMI 产出配方 {} 条 -> 收割 {} 条 (跳过: 不支持配方树 {} / 无匹配输出 {} / 提不出输入 {} / 异常 {})",
                    target.getDefaultInstance().getHoverName().getString(), scanned, result.size() - before,
                    unsupported, noOutput, noInputs, failed);
        }
        return result;
    }

    /**
     * 从一条 EMI 配方提取输入/输出：输入取首个代表物品并按所需数量展开成多份单件
     * （与树的"格数"语义对齐）；流体输入按 AE2 一等材料收集（"流体id 毫桶数"），
     * 供树上挂流体叶子与样板编码；输出取匹配目标的数量。
     * 模组声明不参与合成树（supportsRecipeTree = false）的配方跳过。
     */
    /** 收割判定的返回码：0=收录 / 1=类别黑名单 / 2=无产物 / 3=无输入 */
    private static final int VERDICT_ADDED = 0;
    private static final int VERDICT_BLACKLISTED = 1;
    private static final int VERDICT_NO_OUTPUT = 2;
    private static final int VERDICT_NO_INPUTS = 3;

    private int harvestRecipe(EmiRecipe recipe, Item target, List<ExternalRecipeDef> out) {
        if ("minecraft".equals(recipe.getId().getNamespace()) || !recipe.supportsRecipeTree()) {
            return VERDICT_BLACKLISTED;
        }
        long outputCount = 0;
        for (EmiStack stack : recipe.getOutputs()) {
            if (stack.getItemStack().getItem() == target) {
                outputCount = Math.max(outputCount, Math.max(1, stack.getAmount()));
            }
        }
        if (outputCount <= 0) {
            return VERDICT_NO_OUTPUT;
        }
        List<ItemStack> inputs = new ArrayList<>();
        List<String> fluidInputs = new ArrayList<>();
        collectInputs(recipe, inputs, fluidInputs);
        if (inputs.isEmpty() && fluidInputs.isEmpty()) {
            return VERDICT_NO_INPUTS;
        }
        if ("emi".equals(recipe.getCategory().id.getNamespace())) {
            // EMI 自家的合成伪配方（世界交互/燃料/堆肥/标签解析/材料页等，id 全在 emi:
            // 命名空间）：没有真实机器、无法编码样板——收割成假分支纯污染
            // （2026-09-14 实锤：花复制/锄地/流体交互混进树）
            return 4;
        }
        if (isBlacklistedCategory(recipe.getCategory().id.toString(),
                recipe.getCategory().getName().getString())) {
            return 4;   // 类别黑名单：任务奖励等伪配方整类跳过（2026-09-14 生产实锤）
        }
        out.add(new ExternalRecipeDef(
                BuiltInRegistries.ITEM.getKey(target).toString(),
                (int) Math.min(Integer.MAX_VALUE, outputCount), inputs,
                recipe.getCategory().id.toString(), fluidInputs, List.of()));
        return VERDICT_ADDED;
    }

    /**
     * 从一条 EMI 配方的输入列表收集两类材料（物品/流体）：
     * 物品按所需数量展开成多份单件（与树的"格数"语义对齐）；流体记 "流体id 毫桶数"；
     * 其余堆类型（气体等化学品，本分支不带）跳过。
     */
    private void collectInputs(EmiRecipe recipe, List<ItemStack> inputs,
                               List<String> fluidInputs) {
        for (EmiIngredient ingredient : recipe.getInputs()) {
            if (ingredient.getEmiStacks().isEmpty()) {
                continue;
            }
            EmiStack first = representativeStack(ingredient);
            if (first == null) {
                continue;   // 全空（id=emi:empty）：曾漏进化学品清单成假键"emi:empty"（2026-09-14 实锤 83 条）
            }
            // 流体材料：AE2 样板可直接编码（GenericStack(AEFluidKey, mB)），树上挂流体叶子
            var fluid = first.getKeyOfType(net.minecraft.world.level.material.Fluid.class);
            if (fluid != null && fluid != net.minecraft.world.level.material.Fluids.EMPTY) {
                fluidInputs.add(net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(fluid)
                        + " " + Math.max(1, first.getAmount()));
                continue;
            }
            ItemStack representative = first.getItemStack();
            if (representative.isEmpty()) {
                // 非物品非流体堆（气体等化学品，本分支 1.20.1 不带化学品链）：跳过
                continue;
            }
            // 材料按所需数量展开为多份单件（clamp 64 防御异常数量）
            int count = (int) Math.max(1, Math.min(64, ingredient.getAmount()));
            for (int i = 0; i < count; i++) {
                var single = representative.copy();
                single.setCount(1);
                inputs.add(single);
            }
        }
    }

    /**
     * 标签成分的代表栈：原版（minecraft）成员优先，否则首个非空栈——标签成员序随
     * 模组加载序漂移，机械取首个会随机选中冷门模组变体（2026-10-18 用户实锤
     * "石英玻璃材料只有天境速沙玻璃没有普通玻璃"，同修 RecipeSource.bestTagRepresentative）。
     */
    @Nullable
    private static EmiStack representativeStack(EmiIngredient ingredient) {
        EmiStack first = null;
        for (EmiStack stack : ingredient.getEmiStacks()) {
            if (stack.isEmpty()) {
                continue;
            }
            if (first == null) {
                first = stack;
            }
            if ("minecraft".equals(stack.getId().getNamespace())) {
                return stack;
            }
        }
        return first;
    }

    /**
     * 材料链上溯（main 的 harvestChemicals 改名而来，化学品索引分支已删）：收集 EMI
     * 中产出指定材料的机器配方。键只会是流体 id（本分支不带化学品）——流体注册表
     * 反查建 EmiStack（与树叶子同键空间），逐产物反查 byOutput 索引；产出键空间恒
     * {@link MaterialSpec#FLUID}。
     */
    @Override
    public List<MaterialRecipeDef> harvestMaterials(Set<String> materialKeys) {
        if (!available() || materialKeys.isEmpty()) {
            return List.of();
        }
        var manager = EmiApi.getRecipeManager();
        List<MaterialRecipeDef> result = new ArrayList<>();
        for (String key : materialKeys) {
            // 流体注册表反查建 EmiStack——热力膨胀熔融体系等"有机器配方的流体"上溯
            var fluidId = net.minecraft.resources.ResourceLocation.tryParse(key);
            var fluid = fluidId == null ? null
                    : net.minecraft.core.registries.BuiltInRegistries.FLUID.get(fluidId);
            if (fluid == null || fluid == net.minecraft.world.level.material.Fluids.EMPTY) {
                continue;   // 不是注册流体（本分支没有化学品键）：没有可反查的 EmiStack
            }
            EmiStack target = EmiStack.of(fluid, 1000);
            for (EmiRecipe recipe : manager.getRecipesByOutput(target)) {
                if ("minecraft".equals(recipe.getId().getNamespace()) || !recipe.supportsRecipeTree()
                        || "emi".equals(recipe.getCategory().id.getNamespace())) {
                    continue;
                }
                long outputAmount = 0;
                for (EmiStack out : recipe.getOutputs()) {
                    if (out.getId().equals(target.getId())) {
                        outputAmount = Math.max(1, out.getAmount());
                        break;
                    }
                }
                if (outputAmount <= 0) {
                    continue;
                }
                List<ItemStack> inputs = new ArrayList<>();
                List<String> fluidInputs = new ArrayList<>();
                collectInputs(recipe, inputs, fluidInputs);
                if (inputs.isEmpty() && fluidInputs.isEmpty()) {
                    continue;
                }
                result.add(new MaterialRecipeDef(MaterialSpec.FLUID, key,
                        (int) Math.min(Integer.MAX_VALUE, outputAmount), inputs,
                        recipe.getCategory().id.toString(), fluidInputs, List.of()));
            }
        }
        return result;
    }

    // ---------- 分类查询（缓存：空结果也缓存，避免反复遍历分类表） ----------

    /** 分类 id → 分类信息 */
    private final Map<ResourceLocation, Optional<MethodInfo>> cache = new ConcurrentHashMap<>();
    /** 分类 id → 工作台位图标列表 */
    private final Map<ResourceLocation, List<ItemStack>> workstations = new ConcurrentHashMap<>();

    /** 按配方 id（优先）或类型 uid 解析 EMI 分类 → 机器显示名/图标（带缓存） */
    @Override
    @Nullable
    public MethodInfo byRecipe(ResourceLocation recipeId, String typeUid) {
        ResourceLocation categoryId = categoryIdOf(recipeId, typeUid);
        return categoryId == null ? null : byCategory(categoryId);
    }

    /** 解析配方所属的 EMI 分类 id：先配方 id 反查，失败用 typeUid 当分类 id */
    @Override
    @Nullable
    public ResourceLocation categoryIdOf(ResourceLocation recipeId, String typeUid) {
        if (!available()) {
            return null;
        }
        EmiRecipe recipe = recipeId == null ? null : EmiApi.getRecipeManager().getRecipe(recipeId);
        if (recipe != null) {
            return recipe.getCategory().id;
        }
        return typeUid != null && !typeUid.isEmpty() ? ResourceLocation.tryParse(typeUid) : null;
    }

    /** 分类 id → 分类信息（带缓存；空结果同样缓存，避免反复遍历） */
    @Nullable
    /** 类别是否命中收割黑名单：id 前缀 或 本地化标题包含（大小写不敏感；配置项可扩展） */
    static boolean isBlacklistedCategory(String categoryId, String categoryTitle) {
        var blacklist = io.github.madoka520.ae2intelligence.SmartTreeConfig.HARVEST_CATEGORY_BLACKLIST.get();
        if (blacklist == null || blacklist.isEmpty()) {
            return false;
        }
        String id = categoryId.toLowerCase();
        String title = categoryTitle.toLowerCase();
        for (String entry : blacklist) {
            String e = entry.toLowerCase();
            if (id.startsWith(e) || title.contains(e)) {
                return true;
            }
        }
        return false;
    }

    private MethodInfo byCategory(ResourceLocation categoryId) {
        return cache.computeIfAbsent(categoryId, id -> Optional.ofNullable(lookup(id))).orElse(null);
    }

    /** 分类的工作台位图标（"什么机器能做这类配方"，如熔炼类别的高炉/其它模组熔炉）；带缓存 */
    @Override
    public List<ItemStack> workstationIcons(ResourceLocation categoryId) {
        return workstations.computeIfAbsent(categoryId, id -> {
            List<ItemStack> icons = new ArrayList<>();
            try {
                EmiRecipeManager manager = EmiApi.getRecipeManager();
                EmiRecipeCategory category = findCategory(manager, id);
                if (category != null) {
                    for (EmiIngredient workstation : manager.getWorkstations(category)) {
                        if (workstation.getEmiStacks().isEmpty()) {
                            continue;
                        }
                        ItemStack stack = workstation.getEmiStacks().get(0).getItemStack();
                        if (!stack.isEmpty()) {
                            icons.add(stack.copy());
                        }
                    }
                }
            } catch (Throwable ignored) {
                // EMI 查询异常：按无工作台位处理
            }
            return icons;
        });
    }

    /** 在 EMI 分类表里按 id 找分类对象 */
    @Nullable
    private EmiRecipeCategory findCategory(EmiRecipeManager manager, ResourceLocation categoryId) {
        for (EmiRecipeCategory c : manager.getCategories()) {
            if (c.id.equals(categoryId)) {
                return c;
            }
        }
        return null;
    }

    /** 实际查询 EMI：分类标题（本地化机器名）+ 首个物品工作台位图标；异常时放弃增强走静态兜底 */
    @Nullable
    private MethodInfo lookup(ResourceLocation categoryId) {
        try {
            EmiRecipeManager manager = EmiApi.getRecipeManager();
            EmiRecipeCategory category = findCategory(manager, categoryId);
            if (category == null) {
                return null;
            }
            String title = category.getName().getString();
            if (title == null || title.isEmpty()) {
                return null;
            }
            // 工作台位 = EMI 里"此配方用什么机器"（通常首个即基础机器方块）；
            // 无工作台位的类别（世界交互/燃料/堆肥等非机器类别）退用类别自身图标
            // （多为 EmiStack 包装的物品，如世界交互 = 草方块）
            ItemStack icon = null;
            for (EmiIngredient workstation : manager.getWorkstations(category)) {
                if (workstation.getEmiStacks().isEmpty()) {
                    continue;
                }
                ItemStack stack = workstation.getEmiStacks().get(0).getItemStack();
                if (!stack.isEmpty()) {
                    icon = stack.copy();
                    break;
                }
            }
            if (icon == null && category.icon instanceof EmiStack categoryStack) {
                ItemStack categoryIcon = categoryStack.getItemStack();
                if (!categoryIcon.isEmpty()) {
                    icon = categoryIcon.copy();
                }
            }
            return new MethodInfo(title, icon);
        } catch (Throwable ignored) {
            // 个别模组分类查询异常：放弃 EMI 增强，走静态兜底
            return null;
        }
    }

    /** 清空查询/工作台位缓存（配方同步后由 ClientSetup 的 RecipesUpdatedEvent 调） */
    @Override
    public void invalidateCaches() {
        cache.clear();
        workstations.clear();
    }
}

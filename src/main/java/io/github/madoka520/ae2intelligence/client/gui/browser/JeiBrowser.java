package io.github.madoka520.ae2intelligence.client.gui.browser;

import io.github.madoka520.ae2intelligence.core.ModLog;
import io.github.madoka520.ae2intelligence.crafting.records.ExternalRecipeDef;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;

/**
 * JEI 实现（从分支 backup/pre-emi-jei 复活 + 收割缓存升级）。
 * <p>
 * JEI 没有公开的 byOutput 索引，收割只能全类目扫描并为每条配方构建渲染布局、
 * 从槽位视图反推输入/输出——大整合包一次全扫可能数百毫秒。因此与 EMI 的烘焙索引
 * 对齐：<b>首次收割一次性全扫建"产出物品 → 配方列表"全量缓存</b>，此后收割（含
 * 同目标的后续收敛轮次）都是查表；缓存按 runtime 实例失效（/reload 后 JEI 重新
 * 初始化、{@link #setRuntime} 换新引用时自动重建）。
 */
public class JeiBrowser implements RecipeBrowser {

    /** JEI runtime（SmartTreeJeiPlugin 在 JEI 就绪回调里经 {@link #setRuntime} 装入；未就绪 = null） */
    @Nullable
    private static IJeiRuntime runtime;

    /** JEI runtime 就绪回调的落点。由 integration 包的 SmartTreeJeiPlugin 转交——本包不反向依赖那个包 */
    public static void setRuntime(@Nullable IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
    }

    /** JEI runtime（未就绪 = null） */
    @Nullable
    public static IJeiRuntime runtime() {
        return runtime;
    }

    /** JEI runtime 是否就绪（收割/查询/流体渲染的统一前置检查） */
    @Override
    public boolean available() {
        return runtime() != null;
    }

    /**
     * JEI 的配方材料渲染器画流体（与 JEI 界面完全一致的观感）。
     * 16px 基准，缩放由调用方 pose 负责；JEI 19.x 的 render 签名是 (GuiGraphics, 材料本身)。
     */
    @Override
    public boolean renderFluid(net.minecraft.client.gui.GuiGraphics context, int x, int y,
                               net.minecraft.world.level.material.Fluid fluid, int amountMb) {
        IJeiRuntime runtime = runtime();
        if (runtime == null) {
            return false;
        }
        // 渲染用满量（1 桶 = 满格视觉）：流体渲染器按数量画液位，材料叶子的数量是
        // 未知省略态（0/演示量），按真实量渲染只剩一线（2026-09-13 实锤"液体没填满"）；
        // 真实需求量由 tooltip 展示
        var stack = new net.neoforged.neoforge.fluids.FluidStack(
                fluid, Math.max(amountMb, net.neoforged.neoforge.fluids.FluidType.BUCKET_VOLUME));
        runtime.getIngredientManager().getIngredientRenderer(stack).render(context, stack);
        return true;
    }

    /**
     * 泛型桥：同上，tooltip 首行（化学品键 = 显示名）。
     * JEI 19.52 起两参/收集式的 getTooltip 均已弃用待移除，走四参重载
     * （Item.TooltipContext + Player；其默认实现仅委托旧路径，行为一致）。
     * 按类型取、传底层成分值——渲染/tooltip 一律如此：JEI 的 getIngredientRenderer/
     * getTooltip 认的是成分类型，传 ITypedIngredient 包装对象会 Unknown ingredient
     * class 直接抛（2026-09-13 JEI 模式实锤：含化学品输入的类目整类目收割归零的根因）。
     */
    private static <T> java.util.List<net.minecraft.network.chat.Component> tooltipTyped(
            mezz.jei.api.runtime.IIngredientManager manager, ITypedIngredient<T> ingredient) {
        var minecraft = Minecraft.getInstance();
        return manager.getIngredientRenderer(ingredient.getType()).getTooltip(
                ingredient.getIngredient(),
                net.minecraft.world.item.Item.TooltipContext.of(minecraft.level),
                minecraft.player,
                net.minecraft.world.item.TooltipFlag.NORMAL);
    }

    // ---------- 收割：全类目扫描 + 全量缓存 ----------

    /** 缓存对应的 runtime 实例（不一致 = /reload 过，需要重建） */
    @Nullable
    private IJeiRuntime harvestCacheSource;
    /** 产出物品 → 外部配方列表（首次收割惰性构建；只在客户端主线程访问，无需并发容器） */
    private final Map<Item, List<ExternalRecipeDef>> harvestCache = new HashMap<>();
    /** 产出材料键（化学品注册 id / 流体 id，裸 id）→ 材料配方列表（同一次全扫顺手构建，
     *  化学品/流体链上溯的查表源，与物品收割同构） */
    private final Map<String, List<io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef>>
            chemicalHarvestCache = new HashMap<>();

    /** 查表产出指定物品集合的全部配方（缓存未构建时先触发全量扫描，见类注释） */
    @Override
    public List<ExternalRecipeDef> harvest(Set<Item> targets) {
        IJeiRuntime runtime = runtime();
        if (runtime == null || targets.isEmpty()) {
            return List.of();
        }
        ensureHarvestCache(runtime);
        List<ExternalRecipeDef> result = new ArrayList<>();
        for (Item target : targets) {
            result.addAll(harvestCache.getOrDefault(target, List.of()));
        }
        return result;
    }

    /**
     * 化学品/流体链上溯（与 EMI 实现对等）：按裸注册 id 查"产出该材料的机器配方"
     * 全量缓存（全类目扫描时对输出槽的流体/化学品顺手建立，含流体——热力膨胀熔融
     * 体系等"有机器配方的流体"同样上溯；EMI 侧经流体注册表反查，本实现扫描时直接收录）。
     */
    @Override
    public List<io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef> harvestChemicals(
            Set<String> chemicalKeys) {
        IJeiRuntime runtime = runtime();
        if (runtime == null || chemicalKeys.isEmpty()) {
            return List.of();
        }
        ensureHarvestCache(runtime);
        List<io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef> result = new ArrayList<>();
        for (String key : chemicalKeys) {
            var defs = chemicalHarvestCache.getOrDefault(key, List.of());
            if (!defs.isEmpty()) {
                result.addAll(defs);
                ModLog.LOGGER.debug("[收割] 材料上溯 {}: JEI 产出配方 {} 条", key, defs.size());
            }
        }
        return result;
    }

    /** 缓存缺失或 runtime 已换新时全量重建（构建期间逐分类隔离异常，坏一个类别不拖垮整体） */
    private void ensureHarvestCache(IJeiRuntime runtime) {
        if (harvestCacheSource == runtime) {
            return;
        }
        var fresh = new HashMap<Item, List<ExternalRecipeDef>>();
        var freshChemicals = new HashMap<String, List<io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef>>();
        IRecipeManager recipeManager = runtime.getRecipeManager();
        // 布局构建需要焦点组参数，收割本身不聚焦 → 传空焦点
        IFocusGroup emptyFocus = runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
        var contributions = new java.util.LinkedHashMap<String, Integer>();
        recipeManager.createRecipeCategoryLookup().get().forEach(category -> {
            try {
                var uid = category.getRecipeType().getUid();
                if ("minecraft".equals(uid.getNamespace())) {
                    return; // 原版类别服务端已覆盖
                }
                int before = harvestedCount(fresh, freshChemicals);
                harvestCategory(recipeManager, category, emptyFocus, fresh, freshChemicals);
                int after = harvestedCount(fresh, freshChemicals);
                contributions.put(uid.toString(), after - before);
            } catch (Throwable t) {
                // 个别模组插件提取失败：跳过该类别，不影响其余（debug 留痕——
                // 该类别产物会退化为原版空材料候选的"光杆机器行"，排障先看这里）
                ModLog.LOGGER.debug("JEI 类目收割失败，整类目跳过: {}", category.getRecipeType().getUid(), t);
            }
        });
        harvestCache.clear();
        harvestCache.putAll(fresh);
        chemicalHarvestCache.clear();
        chemicalHarvestCache.putAll(freshChemicals);
        harvestCacheSource = runtime;
        int defs = fresh.values().stream().mapToInt(List::size).sum();
        int chemDefs = freshChemicals.values().stream().mapToInt(List::size).sum();
        ModLog.LOGGER.debug("JEI 外部配方收割缓存已构建：{} 条机器配方 / {} 条材料配方，逐类别贡献：{}",
                defs, chemDefs, contributions);
    }

    /** 两张收割表的总条数（产物品的机器配方 + 产流体/化学品的材料配方）：逐类目贡献按它算，
     *  只产流体的类目（末影接口酿酒桶等）才不会在诊断日志里显示成 0 */
    private static int harvestedCount(Map<?, ? extends List<?>> machine,
                                      Map<?, ? extends List<?>> material) {
        int count = 0;
        for (var defs : machine.values()) {
            count += defs.size();
        }
        for (var defs : material.values()) {
            count += defs.size();
        }
        return count;
    }

    /** 收割单个 JEI 分类：跳过 minecraft 命名空间（服务端原版层已精确覆盖），逐配方建布局提取槽位 */
    private <R> void harvestCategory(IRecipeManager recipeManager, IRecipeCategory<R> category,
                                     IFocusGroup focus, Map<Item, List<ExternalRecipeDef>> out,
                                     Map<String, List<io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef>> chemOut) {
        // 类别黑名单：任务奖励等伪配方整类跳过（与 EMI 侧同款，2026-09-14 生产实锤）
        if (EmiBrowser.isBlacklistedCategory(
                category.getRecipeType().getUid().toString(), category.getTitle().getString())) {
            return;
        }
        var type = category.getRecipeType();
        if ("minecraft".equals(type.getUid().getNamespace())) {
            return;
        }
        // 逐配方隔离（与 EMI 侧 harvest 的逐条 catch 对等）：单条配方建不出布局/提取失败
        // 只丢它自己。异常冒到类目级会让整个类目的配方一起消失（2026-12-27 生产实锤：一个
        // 空指针连累 16 个类目整体失收，日志里只剩一行"整类目跳过"）
        var failures = new int[1];
        var firstFailure = new Throwable[1];
        recipeManager.createRecipeLookup(type).get().forEach(recipe -> {
            try {
                recipeManager.createRecipeLayoutDrawable(category, recipe, focus)
                        .ifPresent(layout -> harvestRecipe(layout, type.getUid().toString(), out, chemOut));
            } catch (Throwable t) {
                if (failures[0]++ == 0) {
                    firstFailure[0] = t;
                }
            }
        });
        if (failures[0] > 0) {
            ModLog.LOGGER.debug("JEI 类目 {} 有 {} 条配方提取失败，已逐条跳过（附首个异常）",
                    type.getUid(), failures[0], firstFailure[0]);
        }
    }

    /** 一条配方的材料型产出（输出槽里的流体/化学品）：键空间 + 裸 id + 数量 */
    private record MaterialOutput(String kind, String key, long amount) {
    }

    /**
     * 从一个 JEI 配方布局提取输入/输出（按槽位角色）：
     * 输入槽取首个代表物品并按所需数量展开成多份单件（与树的"格数"语义对齐，clamp 64 防御异常数量）；
     * 流体输入槽按 AE2 一等材料收集（"流体id 毫桶数"）；输出取数量最多的槽（多产物配方以主产物计）。
     * 输出槽里的流体/化学品额外进材料产出缓存（化学品链上溯的查表源，harvestChemicals 消费）。
     */
    private void harvestRecipe(IRecipeLayoutDrawable<?> layout, String categoryUid,
                               Map<Item, List<ExternalRecipeDef>> out,
                               Map<String, List<io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef>> chemOut) {
        List<IRecipeSlotView> slots = layout.getRecipeSlotsView().getSlotViews();
        List<ItemStack> inputs = new ArrayList<>();
        List<String> fluidInputs = new ArrayList<>();
        List<String> chemicalInputs = new ArrayList<>();
        List<MaterialOutput> materialOutputs = new ArrayList<>();
        @Nullable
        ItemStack output = null;
        var ingredientManager = runtime() == null
                ? null : runtime().getIngredientManager();
        for (IRecipeSlotView slot : slots) {
            if (slot.getRole() == RecipeIngredientRole.INPUT) {
                // 流体输入（AE2 样板可直接编码）与气体等化学品（树上标注用）：
                // 按材料类型分流——JEI 无化学品 id 公开 API，化学品以显示名为键
                // 成分列表可能含 null：JEI 对建不出有效成分的条目（空物品栈 / Optional.empty）
                // 用 null 占位以保持与配方成分的下标对齐，它自家的流式接口 getAllIngredients()
                // 也是先 Objects::nonNull 过滤——遍历前必须跳过（2026-12-27 生产实锤：末影接口
                // 酿酒桶的试剂槽触发空指针，整个类目失收）
                for (ITypedIngredient<?> ingredient : slot.getAllIngredientsList()) {
                    if (ingredient == null) {
                        continue;
                    }
                    Object value = ingredient.getIngredient();
                    if (ingredient.getType() == mezz.jei.api.neoforge.NeoForgeTypes.FLUID_STACK
                            && value instanceof net.neoforged.neoforge.fluids.FluidStack fluid
                            && !fluid.isEmpty()) {
                        fluidInputs.add(BuiltInRegistries.FLUID.getKey(fluid.getFluid())
                                + " " + Math.max(1, fluid.getAmount()));
                        break;   // 一槽只记首个流体代表
                    }
                    if (!(value instanceof ItemStack) && !(value instanceof net.neoforged.neoforge.fluids.FluidStack)
                            && value != null && ingredientManager != null) {
                        var lines = tooltipTyped(ingredientManager, ingredient);
                        if (!lines.isEmpty()) {
                            String name = lines.get(0).getString();
                            if (!name.isBlank()) {
                                // 键优先化学品注册 id（Applied Mekanistics 联动按 id 构造样板输入），
                                // 联动不可用时降级用显示名
                                var chemicalId = io.github.madoka520.ae2intelligence.compat.AmCompatibility
                                        .chemicalIdOf(value);
                                String key = chemicalId != null ? chemicalId.toString() : name;
                                chemicalInputs.add("0|" + key);   // JEI 不暴露化学品数量：0 = 未知
                                break;
                            }
                        }
                    }
                }
            }
            if (slot.getRole() == RecipeIngredientRole.OUTPUT) {
                // 材料型产出（流体/化学品）：进上溯缓存——溶解室产浆液、熔融体系产流体等
                collectMaterialOutput(slot, ingredientManager, materialOutputs);
            }
            List<ItemStack> stacks = slot.getItemStacks().toList();
            if (stacks.isEmpty()) {
                continue;
            }
            ItemStack primary = representativeStack(stacks);
            if (slot.getRole() == RecipeIngredientRole.OUTPUT) {
                if (output == null || primary.getCount() > output.getCount()) {
                    output = primary.copy();
                }
            } else if (slot.getRole() == RecipeIngredientRole.INPUT) {
                int count = Math.max(1, Math.min(64, primary.getCount()));
                for (int i = 0; i < count; i++) {
                    var single = primary.copy();
                    single.setCount(1);
                    inputs.add(single);
                }
            }
        }
        boolean hasInputs = !inputs.isEmpty() || !fluidInputs.isEmpty() || !chemicalInputs.isEmpty();
        if (!hasInputs || (output == null && materialOutputs.isEmpty())) {
            return;
        }
        if (output != null) {
            out.computeIfAbsent(output.getItem(), item -> new ArrayList<>()).add(new ExternalRecipeDef(
                    output.getItem().builtInRegistryHolder().key().location().toString(),
                    Math.max(1, output.getCount()), inputs, categoryUid, fluidInputs, chemicalInputs));
        }
        for (MaterialOutput material : materialOutputs) {
            chemOut.computeIfAbsent(material.key(), k -> new ArrayList<>())
                    .add(new io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef(
                            material.kind(), material.key(),
                            (int) Math.min(Integer.MAX_VALUE, Math.max(1, material.amount())),
                            inputs, categoryUid, fluidInputs, chemicalInputs));
        }
    }

    /**
     * 槽位代表物品：原版（minecraft）成员优先，否则首个——标签成员序随模组加载序
     * 漂移，机械取首个会随机选中冷门模组变体（2026-10-18 用户实锤"石英玻璃材料
     * 只有天境速沙玻璃没有普通玻璃"，同 EmiBrowser.representativeStack /
     * RecipeSource.bestTagRepresentative 一并修）。
     */
    private static ItemStack representativeStack(List<ItemStack> stacks) {
        for (ItemStack stack : stacks) {
            if ("minecraft".equals(
                    stack.getItem().builtInRegistryHolder().key().location().getNamespace())) {
                return stack;
            }
        }
        return stacks.get(0);
    }

    /** 输出槽里的流体/化学品 → 材料产出记录（键与输入侧同约定：注册 id 优先、显示名降级） */
    private void collectMaterialOutput(IRecipeSlotView slot,
                                       @Nullable mezz.jei.api.runtime.IIngredientManager ingredientManager,
                                       List<MaterialOutput> out) {
        for (ITypedIngredient<?> ingredient : slot.getAllIngredientsList()) {
            if (ingredient == null) {
                continue;   // null 占位（见 harvestRecipe 的说明）
            }
            Object value = ingredient.getIngredient();
            if (ingredient.getType() == mezz.jei.api.neoforge.NeoForgeTypes.FLUID_STACK
                    && value instanceof net.neoforged.neoforge.fluids.FluidStack fluid
                    && !fluid.isEmpty()) {
                out.add(new MaterialOutput(
                        io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.FLUID,
                        BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString(),
                        Math.max(1, fluid.getAmount())));
                return;
            }
            if (!(value instanceof ItemStack) && !(value instanceof net.neoforged.neoforge.fluids.FluidStack)
                    && value != null && ingredientManager != null) {
                var chemicalId = io.github.madoka520.ae2intelligence.compat.AmCompatibility.chemicalIdOf(value);
                long amount = io.github.madoka520.ae2intelligence.compat.AmCompatibility.chemicalAmountOf(value);
                if (chemicalId == null) {
                    // 联动不可用：显示名降级键（与输入侧同约定），数量未知
                    var lines = tooltipTyped(ingredientManager, ingredient);
                    if (lines.isEmpty() || lines.get(0).getString().isBlank()) {
                        return;
                    }
                    String name = lines.get(0).getString();
                    out.add(new MaterialOutput(
                            io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.CHEMICAL, name, 1));
                    return;
                }
                out.add(new MaterialOutput(
                        io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.CHEMICAL,
                        chemicalId.toString(), Math.max(1, amount)));
                return;
            }
        }
    }

    // ---------- 缓存失效（配方同步 / /reload 后由 ClientSetup 调；JEI reload 不换 runtime 实例） ----------

    /** 清空收割全量缓存与查询缓存：下一次收割/查询按新配方数据重建 */
    @Override
    public void invalidateCaches() {
        harvestCache.clear();
        chemicalHarvestCache.clear();
        harvestCacheSource = null;
        methodCache.clear();
        workstationCache.clear();
    }

    // ---------- 分类查询（缓存：空结果也缓存，避免反复遍历 JEI 分类表） ----------

    /** 分类 uid → 分类信息 */
    private final Map<ResourceLocation, Optional<MethodInfo>> methodCache = new ConcurrentHashMap<>();
    /** 分类 uid → 催化剂（工作台位）图标列表 */
    private final Map<ResourceLocation, List<ItemStack>> workstationCache = new ConcurrentHashMap<>();

    /**
     * 无催化剂类别的图标兜底（分类 uid → 图标物品 id）：AE2 世界交互没有"机器"催化剂，
     * EMI 侧靠类别自带图标（充能赛特斯石英水晶，EmiStack 可提物品）兜底；JEI 侧类别图标
     * 是 IDrawable 提不出物品，静态映射对齐。只影响配方节点图标，不进工作台位并列
     * （workstationIcons 仍为空，与 EMI 行为一致）。
     */
    private static final Map<ResourceLocation, ResourceLocation> CATEGORY_ICON_FALLBACK = Map.of(
            ResourceLocation.fromNamespaceAndPath("ae2", "transform"),
            ResourceLocation.fromNamespaceAndPath("ae2", "charged_certus_quartz_crystal"));

    /** 按配方查显示信息：先经原版配方管理器反查配方类型（JEI 分类 uid 与其一致），失败用 typeUid 直查 */
    @Override
    @Nullable
    public MethodInfo byRecipe(ResourceLocation recipeId, String typeUid) {
        if (!available()) {
            return null;
        }
        ResourceLocation categoryId = categoryIdOf(recipeId, typeUid);
        return categoryId == null ? null : byCategoryId(categoryId);
    }

    /** 解析配方所属的 JEI 分类 uid：配方 id → 原版配方类型 id（JEI 由此建分类），失败用 typeUid 当 uid */
    @Override
    @Nullable
    public ResourceLocation categoryIdOf(ResourceLocation recipeId, String typeUid) {
        if (!available()) {
            return null;
        }
        if (recipeId != null) {
            var conn = Minecraft.getInstance().getConnection();
            if (conn != null) {
                var holder = conn.getRecipeManager().byKey(recipeId);
                if (holder.isPresent()) {
                    var id = BuiltInRegistries.RECIPE_TYPE.getKey(holder.get().value().getType());
                    if (id != null) {
                        return id;
                    }
                }
            }
        }
        return typeUid != null && !typeUid.isEmpty() ? ResourceLocation.tryParse(typeUid) : null;
    }

    /** 分类 uid → 分类信息（带缓存；空结果同样缓存） */
    @Nullable
    private MethodInfo byCategoryId(ResourceLocation categoryId) {
        return methodCache.computeIfAbsent(categoryId, id -> Optional.ofNullable(lookupMethod(id))).orElse(null);
    }

    /** 实际查询 JEI：分类标题（本地化机器名）+ 首个物品催化剂图标；异常时放弃增强走静态兜底 */
    @Nullable
    private MethodInfo lookupMethod(ResourceLocation categoryId) {
        var runtime = runtime();
        if (runtime == null) {
            return null;
        }
        try {
            var jeiRecipes = runtime.getRecipeManager();
            var jeiType = jeiRecipes.getRecipeType(categoryId);
            if (jeiType.isEmpty()) {
                return null;
            }
            IRecipeCategory<?> category = jeiRecipes.getRecipeCategory(jeiType.get());
            if (category == null) {
                return null;
            }
            String title = category.getTitle().getString();
            if (title == null || title.isEmpty()) {
                return null;
            }
            // 催化剂 = JEI 里"此配方用什么机器"（通常首个即基础机器方块）；
            // JEI 的分类自带图标是 IDrawable（提不出 ItemStack，不像 EMI 能当图标兜底），
            // 无催化剂类别 icon 保持 null，调用方退回服务端静态标签
            ItemStack icon = null;
            for (ITypedIngredient<?> catalyst : jeiRecipes
                    .createRecipeCatalystLookup(jeiType.get()).get().toList()) {
                var stack = catalyst.getItemStack();
                if (stack.isPresent()) {
                    icon = stack.get().copy();
                    break;
                }
            }
            if (icon == null) {
                icon = categoryIconFallback(categoryId);
            }
            return new MethodInfo(title, icon);
        } catch (Throwable ignored) {
            // 个别模组分类查询异常：放弃 JEI 增强，走静态兜底
            return null;
        }
    }

    /** 分类的分类查询兜底图标（见 {@link #CATEGORY_ICON_FALLBACK}）；物品未注册返回 null */
    @Nullable
    private static ItemStack categoryIconFallback(ResourceLocation categoryId) {
        var iconId = CATEGORY_ICON_FALLBACK.get(categoryId);
        if (iconId == null) {
            return null;
        }
        var iconItem = BuiltInRegistries.ITEM.get(iconId);
        return iconItem == Items.AIR ? null : new ItemStack(iconItem);
    }

    /** 分类的全部物品催化剂（"什么机器能做这类配方"）；runtime 未就绪时不缓存（就绪后可重查） */
    @Override
    public List<ItemStack> workstationIcons(ResourceLocation categoryId) {
        IJeiRuntime runtime = runtime();
        if (runtime == null) {
            return List.of();
        }
        return workstationCache.computeIfAbsent(categoryId, id -> {
            List<ItemStack> icons = new ArrayList<>();
            try {
                var jeiRecipes = runtime.getRecipeManager();
                var jeiType = jeiRecipes.getRecipeType(id);
                if (jeiType.isPresent()) {
                    for (ITypedIngredient<?> catalyst : jeiRecipes
                            .createRecipeCatalystLookup(jeiType.get()).get().toList()) {
                        var stack = catalyst.getItemStack();
                        if (stack.isPresent()) {
                            icons.add(stack.get().copy());
                        }
                    }
                }
            } catch (Throwable ignored) {
                // 个别模组催化剂查询异常：按无工作台位处理
            }
            return icons;
        });
    }
}

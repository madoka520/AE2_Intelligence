package io.github.madoka520.ae2intelligence.client.gui;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * EMI 分类查询：配方 → 分类标题（已本地化的机器/方式名）+ 工作台位机器图标。
 * <p>
 * 整合包里任意模组的配方分类只要有 EMI 插件就有标题和图标（AE2 原生支持 EMI），
 * 无需逐模组维护映射。EMI 未就绪 / 分类无工作台位时返回 null，
 * 调用方退回服务端随树数据带来的静态标签。
 * JEI 版本的完整实现见分支 backup/pre-emi-jei。
 */
public final class EmiMethodLookup {

    /** 分类显示信息：标题（机器名）+ 图标（工作台位物品，可能为 null） */
    public record MethodInfo(String title, @Nullable ItemStack icon) {
    }

    /** 分类 id → 分类信息（空结果也缓存，避免反复遍历分类表） */
    private static final Map<ResourceLocation, Optional<MethodInfo>> CACHE = new ConcurrentHashMap<>();
    /** 分类 id → 工作台位图标列表（含空表缓存） */
    private static final Map<ResourceLocation, List<ItemStack>> WORKSTATIONS = new ConcurrentHashMap<>();

    /** 工具类只放静态成员，禁止实例化 */
    private EmiMethodLookup() {
    }

    /**
     * 按配方查显示信息：先经配方 id 反查 EMI 配方所属分类（原版索引/带 EMI 插件的模组），
     * 失败再用 typeUid 当分类 id 直接查（外部收割配方自带的 EMI 分类 uid）。
     * EMI 未就绪/查不到返回 null。
     */
    @Nullable
    public static MethodInfo byRecipe(ResourceLocation recipeId, String typeUid) {
        ResourceLocation categoryId = categoryIdOf(recipeId, typeUid);
        return categoryId == null ? null : byCategory(categoryId);
    }

    /** 解析配方所属的 EMI 分类 id：先配方 id 反查，失败用 typeUid 当分类 id；EMI 未就绪返回 null */
    @Nullable
    public static ResourceLocation categoryIdOf(ResourceLocation recipeId, String typeUid) {
        if (!SmartTreeEmiPlugin.available()) {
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
    public static MethodInfo byCategory(ResourceLocation categoryId) {
        return CACHE.computeIfAbsent(categoryId, id -> Optional.ofNullable(lookup(id))).orElse(null);
    }

    /** 分类的工作台位图标（"什么机器能做这类配方"，如熔炼类别的高炉/其它模组熔炉）；带缓存 */
    public static List<ItemStack> workstationIcons(ResourceLocation categoryId) {
        return WORKSTATIONS.computeIfAbsent(categoryId, id -> {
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
    private static EmiRecipeCategory findCategory(EmiRecipeManager manager, ResourceLocation categoryId) {
        for (EmiRecipeCategory c : manager.getCategories()) {
            if (c.id.equals(categoryId)) {
                return c;
            }
        }
        return null;
    }

    /** 实际查询 EMI：分类标题（本地化机器名）+ 首个物品工作台位图标；异常时放弃增强走静态兜底 */
    @Nullable
    private static MethodInfo lookup(ResourceLocation categoryId) {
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
}

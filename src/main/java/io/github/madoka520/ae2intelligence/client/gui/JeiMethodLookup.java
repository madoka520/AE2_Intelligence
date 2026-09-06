package io.github.madoka520.ae2intelligence.client.gui;

import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * JEI 配方分类查询：配方类型 → 分类标题（已本地化的机器/方式名）+ 催化剂机器图标。
 * <p>
 * 整合包里任意模组的配方分类 JEI 都有注册（标题随语言本地化，催化剂通常就是机器方块），
 * 无需逐模组维护映射。runtime 未就绪 / 分类无催化剂时返回 null，
 * 调用方退回服务端随树数据带来的静态标签。
 */
public final class JeiMethodLookup {

    /** 分类显示信息：标题（机器名）+ 图标（催化剂物品，可能为 null） */
    public record MethodInfo(String title, @Nullable ItemStack icon) {
    }

    /** 配方类型 uid → 分类信息（空结果也缓存，避免反复遍历） */
    private static final Map<ResourceLocation, Optional<MethodInfo>> CACHE = new ConcurrentHashMap<>();

    /** 工具类只放静态成员，禁止实例化 */
    private JeiMethodLookup() {
    }

    /**
     * 按配方查显示信息：优先用配方类型 uid（JEI 分类 uid，外部收割配方也带）直接查分类，
     * 否则经客户端配方管理器由配方 id 反查类型 uid。runtime 未就绪/查不到返回 null。
     */
    @Nullable
    public static MethodInfo byRecipe(net.minecraft.resources.ResourceLocation recipeId, String typeUid) {
        if (!SmartTreeJeiPlugin.available()) {
            return null;
        }
        if (typeUid != null && !typeUid.isEmpty()) {
            var uid = net.minecraft.resources.ResourceLocation.tryParse(typeUid);
            if (uid != null) {
                return byRecipeTypeId(uid);
            }
        }
        var conn = net.minecraft.client.Minecraft.getInstance().getConnection();
        if (conn == null) {
            return null;
        }
        var holder = conn.getRecipeManager().byKey(recipeId);
        if (holder.isEmpty()) {
            return null;
        }
        var id = net.minecraft.core.registries.BuiltInRegistries.RECIPE_TYPE.getKey(holder.get().value().getType());
        return id == null ? null : byRecipeTypeId(id);
    }

    /** 按配方类型 uid 直接查（带缓存；空结果同样缓存，避免反复遍历 JEI 分类） */
    @Nullable
    public static MethodInfo byRecipeTypeId(ResourceLocation recipeTypeId) {
        return CACHE.computeIfAbsent(recipeTypeId, id -> Optional.ofNullable(lookup(id))).orElse(null);
    }

    /** 实际查询 JEI：分类标题（本地化机器名）+ 首个物品催化剂图标；异常时放弃增强走静态兜底 */
    @Nullable
    private static MethodInfo lookup(ResourceLocation recipeTypeId) {
        var runtime = SmartTreeJeiPlugin.runtime();
        if (runtime == null) {
            return null;
        }
        try {
            var jeiRecipes = runtime.getRecipeManager();
            var jeiType = jeiRecipes.getRecipeType(recipeTypeId);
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
            // 催化剂 = JEI 里"此配方用什么机器"（通常首个即基础机器方块）
            ItemStack icon = null;
            for (ITypedIngredient<?> catalyst : jeiRecipes
                    .createRecipeCatalystLookup(jeiType.get()).get().toList()) {
                var stack = catalyst.getItemStack();
                if (stack.isPresent()) {
                    icon = stack.get().copy();
                    break;
                }
            }
            return new MethodInfo(title, icon);
        } catch (Throwable ignored) {
            // 个别模组分类查询异常：放弃 JEI 增强，走静态兜底
            return null;
        }
    }
}

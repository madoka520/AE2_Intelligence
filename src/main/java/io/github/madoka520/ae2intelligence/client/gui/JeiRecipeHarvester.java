package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * JEI 配方收割器：借助各模组自己的 JEI 插件，提取任意模组机器配方的
 * 输入/输出（按槽位，可替代材料取第一代表物品），喂给服务端合成树。
 * <p>
 * 只在 JEI runtime 就绪时可用（调用前用 {@link #available()} 判断，加载极早期可能未就绪）。
 */
public final class JeiRecipeHarvester {

    private JeiRecipeHarvester() {
    }

    public static boolean available() {
        return SmartTreeJeiPlugin.runtime() != null;
    }

    /**
     * 收集 JEI 中产出指定物品集合的全部配方。
     * 跳过 minecraft 命名空间的类别（服务端原版层已精确覆盖，避免重复与失真）。
     */
    public static List<SmartTreeNetwork.ExternalDef> harvest(Set<Item> targets) {
        IJeiRuntime runtime = SmartTreeJeiPlugin.runtime();
        if (runtime == null || targets.isEmpty()) {
            return List.of();
        }
        IRecipeManager recipeManager = runtime.getRecipeManager();
        IFocusGroup emptyFocus = runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
        List<SmartTreeNetwork.ExternalDef> result = new ArrayList<>();
        recipeManager.createRecipeCategoryLookup().get().forEach(category -> {
            try {
                harvestCategory(recipeManager, category, emptyFocus, targets, result);
            } catch (Throwable ignored) {
                // 个别模组插件提取失败：跳过该类别，不影响其余
            }
        });
        return result;
    }

    private static <R> void harvestCategory(IRecipeManager recipeManager, IRecipeCategory<R> category,
                                            IFocusGroup focus, Set<Item> targets,
                                            List<SmartTreeNetwork.ExternalDef> out) {
        var type = category.getRecipeType();
        if ("minecraft".equals(type.getUid().getNamespace())) {
            return; // 原版类别服务端已覆盖
        }
        recipeManager.createRecipeLookup(type).get().forEach(recipe ->
                recipeManager.createRecipeLayoutDrawable(category, recipe, focus)
                        .ifPresent(layout -> harvestRecipe(layout, type.getUid().toString(), targets, out)));
    }

    private static void harvestRecipe(IRecipeLayoutDrawable<?> layout, String categoryUid, Set<Item> targets,
                                      List<SmartTreeNetwork.ExternalDef> out) {
        List<IRecipeSlotView> slots = layout.getRecipeSlotsView().getSlotViews();
        List<ItemStack> inputs = new ArrayList<>();
        @Nullable ItemStack output = null;
        for (IRecipeSlotView slot : slots) {
            List<ItemStack> stacks = slot.getItemStacks().toList();
            if (stacks.isEmpty()) {
                continue;
            }
            ItemStack primary = stacks.get(0);
            if (slot.getRole() == RecipeIngredientRole.OUTPUT) {
                if (output == null || primary.getCount() > output.getCount()) {
                    output = primary.copy();
                }
            } else if (slot.getRole() == RecipeIngredientRole.INPUT) {
                // 材料按所需数量展开为多份（与树的"格数"语义对齐）
                int count = Math.max(1, primary.getCount());
                for (int i = 0; i < count; i++) {
                    var single = primary.copy();
                    single.setCount(1);
                    inputs.add(single);
                }
            }
        }
        if (output == null || inputs.isEmpty() || !targets.contains(output.getItem())) {
            return;
        }
        out.add(new SmartTreeNetwork.ExternalDef(
                output.getItem().builtInRegistryHolder().key().location().toString(),
                output.getCount(), inputs, categoryUid));
    }
}

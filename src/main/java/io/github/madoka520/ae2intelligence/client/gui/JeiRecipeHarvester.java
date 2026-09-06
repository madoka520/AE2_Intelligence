package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.crafting.TreeData;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * JEI 配方收割器：借助各模组自己的 JEI 插件，提取任意模组机器配方的
 * 输入/输出（按槽位，可替代材料取第一代表物品），喂给服务端合成树。
 * <p>
 * 只在 JEI runtime 就绪时可用（调用前用 {@link #available()} 判断，加载极早期可能未就绪）。
 */
public final class JeiRecipeHarvester {

    /** 工具类只放静态成员，禁止实例化 */
    private JeiRecipeHarvester() {
    }

    /** JEI runtime 是否就绪（收割前必须判断，游戏加载极早期可能未就绪） */
    public static boolean available() {
        return SmartTreeJeiPlugin.available();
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

    /** 收割单个 JEI 分类：跳过 minecraft 命名空间（服务端原版层已精确覆盖），逐配方建布局提取槽位 */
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

    /**
     * 从一个 JEI 配方布局提取输入/输出（按槽位角色）：
     * 输入槽取首个代表物品并按所需数量展开成多份单件（与树的"格数"语义对齐）；
     * 输出取数量最多的槽。产物不在目标集合内则整条丢弃。
     */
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

    // ---------- 收割编排（从 SmartTreeScreen 抽出；静态状态：单屏幕场景足够） ----------

    /** 收割轮数上限（防未收敛循环：树展开可能暴露新的未解析物品）与当前根目标（变化时重置轮数） */
    private static final int MAX_ROUNDS = 3;
    private static int harvestRounds = 0;
    private static String lastHarvestRoot = "";

    /**
     * 树更新后按需收割：树上出现"无配方/无材料"节点时，从 JEI 收割任意模组机器配方
     * 发给服务端重解析，最多 3 轮直到收敛（树展开可能暴露新的未解析物品）。
     */
    public static void harvestAndSend(BlockPos pos, Direction side, List<TreeData.Row> rows) {
        String rootId = rows.isEmpty() ? ""
                : BuiltInRegistries.ITEM.getKey(rows.get(0).stack().getItem()).toString();
        if (!rootId.equals(lastHarvestRoot)) {
            lastHarvestRoot = rootId;
            harvestRounds = 0;
        }
        if (harvestRounds >= MAX_ROUNDS || !available()) {
            return;
        }
        // 收集未解析物品：无配方原料 + 有配方但提不出材料的节点
        var unresolved = new java.util.LinkedHashSet<Item>();
        for (var row : rows) {
            if (!row.label().isEmpty()) {
                continue;   // 配方节点/「水」是展示层，不参与收割
            }
            boolean noRecipe = row.recipeId() == null && !row.truncated() && !row.cycle() && !row.blacklisted();
            boolean noInputs = row.recipeId() != null && (row.inputsSummary().isEmpty() || row.inputsSummary().equals("-"));
            if (noRecipe || noInputs) {
                unresolved.add(row.stack().getItem());
            }
        }
        if (unresolved.isEmpty()) {
            return;
        }
        var defs = harvest(unresolved);
        if (defs.isEmpty()) {
            return;
        }
        harvestRounds++;
        PacketDistributor.sendToServer(new SmartTreeNetwork.ExternalRecipes(pos, side, defs));
    }
}

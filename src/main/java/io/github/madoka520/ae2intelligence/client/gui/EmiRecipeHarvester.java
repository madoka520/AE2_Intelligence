package io.github.madoka520.ae2intelligence.client.gui;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import io.github.madoka520.ae2intelligence.crafting.TreeData;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * EMI 配方收割器：树上出现服务端解析不了的物品时，从 EMI 已烘焙的 byOutput 索引
 * 直接取出任意模组机器配方的输入/输出（扁平列表——无需像 JEI 版那样为每条配方
 * 构建渲染布局再从槽位视图反推），喂给服务端合成树。
 * <p>
 * 只在 EMI 就绪时可用（调用前用 {@link #available()} 判断，加载极早期可能未就绪）。
 * JEI 版本的完整实现见分支 backup/pre-emi-jei。
 */
public final class EmiRecipeHarvester {

    /** 工具类只放静态成员，禁止实例化 */
    private EmiRecipeHarvester() {
    }

    /** EMI 是否就绪（收割前必须判断，游戏加载极早期可能未就绪） */
    public static boolean available() {
        return SmartTreeEmiPlugin.available();
    }

    /**
     * 收集 EMI 中产出指定物品集合的全部配方。
     * 跳过 minecraft 命名空间（服务端原版索引已精确覆盖，避免重复与失真）。
     */
    public static List<SmartTreeNetwork.ExternalDef> harvest(Set<Item> targets) {
        if (!available() || targets.isEmpty()) {
            return List.of();
        }
        var manager = EmiApi.getRecipeManager();
        List<SmartTreeNetwork.ExternalDef> result = new ArrayList<>();
        for (Item target : targets) {
            for (EmiRecipe recipe : manager.getRecipesByOutput(EmiStack.of(target))) {
                try {
                    harvestRecipe(recipe, target, result);
                } catch (Throwable ignored) {
                    // 个别模组配方数据异常：跳过该条，不影响其余
                }
            }
        }
        return result;
    }

    /**
     * 从一条 EMI 配方提取输入/输出：输入取首个代表物品并按所需数量展开成多份单件
     * （与树的"格数"语义对齐），流体等非物品材料跳过；输出取匹配目标的数量。
     * 模组声明不参与合成树（supportsRecipeTree = false）的配方跳过。
     */
    private static void harvestRecipe(EmiRecipe recipe, Item target, List<SmartTreeNetwork.ExternalDef> out) {
        if ("minecraft".equals(recipe.getId().getNamespace()) || !recipe.supportsRecipeTree()) {
            return;
        }
        long outputCount = 0;
        for (EmiStack stack : recipe.getOutputs()) {
            if (stack.getItemStack().getItem() == target) {
                outputCount = Math.max(outputCount, Math.max(1, stack.getAmount()));
            }
        }
        if (outputCount <= 0) {
            return;
        }
        List<ItemStack> inputs = new ArrayList<>();
        for (EmiIngredient ingredient : recipe.getInputs()) {
            if (ingredient.getEmiStacks().isEmpty()) {
                continue;
            }
            ItemStack representative = ingredient.getEmiStacks().get(0).getItemStack();
            if (representative.isEmpty()) {
                continue;   // 流体等非物品材料：树只处理物品
            }
            // 材料按所需数量展开为多份单件（clamp 64 防御异常数量）
            int count = (int) Math.max(1, Math.min(64, ingredient.getAmount()));
            for (int i = 0; i < count; i++) {
                var single = representative.copy();
                single.setCount(1);
                inputs.add(single);
            }
        }
        if (inputs.isEmpty()) {
            return;
        }
        out.add(new SmartTreeNetwork.ExternalDef(
                target.builtInRegistryHolder().key().location().toString(),
                (int) Math.min(Integer.MAX_VALUE, outputCount), inputs,
                recipe.getCategory().id.toString()));
    }

    // ---------- 收割编排（静态状态：单屏幕场景足够） ----------

    /** 收割轮数上限（防未收敛循环：树展开可能暴露新的未解析物品）与当前根目标（变化时重置轮数） */
    private static final int MAX_ROUNDS = 3;
    private static int harvestRounds = 0;
    private static String lastHarvestRoot = "";

    /**
     * 树更新后按需收割：树上出现"无配方/无材料"节点时，从 EMI 收割任意模组机器配方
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
        // 收集未解析物品（判定必须看子行的结构，不能只看本行字段）：
        // 1) 原料叶子：无配方、无任何子行（截断/环/黑名单/多配方 hub 除外——hub 有配方节点子行）；
        // 2) 配方已定但提不出材料：配方/方式子行的材料摘要为空。
        // （物品行自身永远不带摘要——此前把所有已解析物品都误判进收割名单，
        //  EMI 全覆盖后每条配方都被收割出重复候选，机器行出现双份）
        var unresolved = new LinkedHashSet<Item>();
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (!row.label().isEmpty()) {
                // 方法行材料摘要为空 → 其父物品（DFS 序的上一行）需要收割补材料。
                // 典型场景：Mekanism 机器配方在原版索引里提不出材料（getIngredients 空），
                // 解析出"有机器无材料"的方法行——hub 与单组两种形态都要覆盖，
                // EMI 里的同款配方带真实材料，收割回来即被采用（hasReal 淘汰空材料候选）
                if (row.recipeId() != null && row.inputsSummary().isEmpty() && i > 0) {
                    unresolved.add(rows.get(i - 1).stack().getItem());
                }
                continue;
            }
            var next = i + 1 < rows.size() ? rows.get(i + 1) : null;
            boolean hasMethodChild = next != null && next.depth() == row.depth() + 1 && !next.label().isEmpty();
            if (row.recipeId() == null) {
                if (!row.truncated() && !row.cycle() && !row.blacklisted() && !hasMethodChild) {
                    unresolved.add(row.stack().getItem());
                }
            } else if (hasMethodChild && next.inputsSummary().isEmpty()) {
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

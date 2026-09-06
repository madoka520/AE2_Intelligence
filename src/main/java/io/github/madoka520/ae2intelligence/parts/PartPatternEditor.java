package io.github.madoka520.ae2intelligence.parts;

import appeng.api.stacks.GenericStack;
import appeng.parts.encoding.EncodingMode;
import io.github.madoka520.ae2intelligence.crafting.RecipeSource;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * 处理样板编辑的打开与预填（从部件类抽出，部件只保留入口）：
 * 双击树节点 → 处理模式，输入槽按配方材料预填、输出槽放产物，用户在此基础上调整。
 * 配方来源的优先级：节点携带的配方 id → 按产物找非合成配方（截断节点）→
 * JEI 收割的外部配方 → 无配方兜底（输出仅预填产物）。
 * 合成配方的样板由智能树批量生成，不手工编辑（直接拒绝进入）。
 */
final class PartPatternEditor {

    /** 工具类只放静态成员，禁止实例化 */
    private PartPatternEditor() {
    }

    /** 打开部件的处理样板编辑界面（预填逻辑见类注释） */
    static void open(PartSmartPatternEncodingTerminal part, ServerPlayer player, String itemId, String recipeId) {
        var logic = part.getLogic();
        var level = part.getLevel();
        logic.getEncodedInputInv().clear();
        logic.getEncodedOutputInv().clear();
        logic.setMode(EncodingMode.PROCESSING);

        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(itemId));
        var id = ResourceLocation.tryParse(recipeId);
        RecipeHolder<?> holder = id != null && level != null && level.getServer() != null
                ? level.getServer().getRecipeManager().byKey(id).orElse(null) : null;
        // 截断节点没有已确定的配方 id（空 recipeId）：按产物自行找一条非合成配方
        if (holder == null && (recipeId == null || recipeId.isBlank())) {
            holder = findProcessingRecipeFor(part, item);
        }
        if (holder != null && holder.value() instanceof CraftingRecipe) {
            // 合成配方的样板由智能树批量生成，不允许进处理样板编辑
            return;
        }
        if (holder != null && level != null) {
            // 输入：按配方材料顺序填充（处理样板无摆放位置概念）
            var inputs = logic.getEncodedInputInv();
            int slot = 0;
            for (Ingredient ingredient : holder.value().getIngredients()) {
                if (ingredient.isEmpty() || slot >= inputs.size()) {
                    continue;
                }
                ItemStack[] stacks = ingredient.getItems();
                if (stacks.length > 0) {
                    inputs.setStack(slot++, GenericStack.fromItemStack(stacks[0]));
                }
            }
            logic.getEncodedOutputInv().setStack(0, GenericStack.fromItemStack(
                    holder.value().getResultItem(level.registryAccess())));
        } else {
            fillFromExternalRecipe(part, logic, item, recipeId);
        }
        part.getHost().markForSave();
        appeng.menu.MenuOpener.open(part.getMenuType(player), player, appeng.menu.locator.MenuLocators.forPart(part));
    }

    /** 无原版配方可用时按 JEI 收割的外部配方预填（截断节点按产物取第一条收割配方） */
    private static void fillFromExternalRecipe(PartSmartPatternEncodingTerminal part,
                                               appeng.parts.encoding.PatternEncodingLogic logic,
                                               Item item, String recipeId) {
        var externalDef = findExternalRecipe(part, recipeId);
        if (externalDef == null && (recipeId == null || recipeId.isBlank())) {
            var externals = part.externalRecipes.get(item);
            if (externals != null && !externals.isEmpty()) {
                externalDef = externals.get(0);
            }
        }
        if (externalDef != null) {
            // JEI 收割的外部配方：输入输出都按收割结果预填
            var inputs = logic.getEncodedInputInv();
            int slot = 0;
            for (ItemStack input : externalDef.inputs()) {
                if (slot >= inputs.size()) {
                    break;
                }
                var single = input.copy();
                single.setCount(1);
                inputs.setStack(slot++, GenericStack.fromItemStack(single));
            }
            var outputItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse(externalDef.outputItemId()));
            logic.getEncodedOutputInv().setStack(0, GenericStack.fromItemStack(
                    new ItemStack(outputItem, Math.max(1, externalDef.outputCount()))));
        } else {
            // 无配方兜底：输出预填该物品（正常情况下客户端已按"配方已确定"挡住）
            logic.getEncodedOutputInv().setStack(0, GenericStack.fromItemStack(new ItemStack(item)));
        }
    }

    /** 按产物遍历找第一条非合成配方（截断节点没有配方 id，双击编辑时的兜底查找） */
    private static RecipeHolder<?> findProcessingRecipeFor(PartSmartPatternEncodingTerminal part, Item item) {
        var level = part.getLevel();
        if (level == null || level.getServer() == null) {
            return null;
        }
        for (RecipeHolder<?> holder : level.getServer().getRecipeManager().getRecipes()) {
            try {
                var result = holder.value().getResultItem(level.registryAccess());
                if (result != null && !result.isEmpty() && result.getItem() == item
                        && !(holder.value() instanceof CraftingRecipe)) {
                    return holder;
                }
            } catch (Exception ignored) {
                // 个别模组配方 getResultItem 异常：跳过
            }
        }
        return null;
    }

    /** 按外部配方的确定性 id（RecipeSource.externalIdOf）在部件暂存表里反查定义 */
    private static RecipeTreeResolver.ExternalRecipe findExternalRecipe(PartSmartPatternEncodingTerminal part,
                                                                       String recipeId) {
        for (var defs : part.externalRecipes.values()) {
            for (var def : defs) {
                if (RecipeSource.externalIdOf(def).toString().equals(recipeId)) {
                    return def;
                }
            }
        }
        return null;
    }
}

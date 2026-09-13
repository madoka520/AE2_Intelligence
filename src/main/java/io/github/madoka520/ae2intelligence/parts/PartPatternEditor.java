package io.github.madoka520.ae2intelligence.parts;

import appeng.api.stacks.GenericStack;
import appeng.parts.encoding.EncodingMode;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;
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

import javax.annotation.Nullable;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;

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

    /** 打开部件的处理样板编辑界面（预填逻辑见类注释；materialSpec 非空 = 材料节点路径） */
    static void open(PartSmartPatternEncodingTerminal part, ServerPlayer player, String itemId,
                     String recipeId, String materialSpec) {
        var logic = part.getLogic();
        var level = part.getLevel();
        logic.getEncodedInputInv().clear();
        logic.getEncodedOutputInv().clear();
        logic.setMode(EncodingMode.PROCESSING);

        // 材料路径（双击材料节点或材料配方机器行）：按收割的材料配方填充
        // （输出 = 材料本身，经 MaterialSpec.toGenericStack 按键空间编码——化学品需要
        // Applied Mekanistics 的 MekanismKey；未装/查不到配方则不开编辑）。
        // 路由判据：材料规格非空 或 配方 id 为化学品合成 id（ChemRecipeIds 单一权威）
        var recipeIdLoc = ResourceLocation.tryParse(recipeId == null ? "" : recipeId);
        boolean materialPath = (materialSpec != null && !materialSpec.isBlank())
                || io.github.madoka520.ae2intelligence.crafting.ChemRecipeIds.is(recipeIdLoc);
        if (materialPath) {
            fillFromChemicalRecipe(part, logic, recipeId);
            if (logic.getEncodedOutputInv().getStack(0) == null) {
                return;   // 材料配方没找到/键空间无法编码：样板编不出材料输出，不开编辑
            }
            part.getHost().markForSave();
            appeng.menu.MenuOpener.open(part.getMenuType(player), player,
                    appeng.menu.locator.MenuLocators.forPart(part));
            return;
        }

        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(itemId));
        var id = ResourceLocation.tryParse(recipeId);
        RecipeHolder<?> holder = id != null && level != null && level.getServer() != null
                ? level.getServer().getRecipeManager().byKey(id).orElse(null) : null;
        if (holder != null && holder.value() instanceof CraftingRecipe) {
            // 合成配方的样板由智能树批量生成，不允许进处理样板编辑
            return;
        }
        // 未带配方 id 的双击（hub/样板覆盖/根节点）：配方按"选择记忆的配方 > 首条收割配方 >
        // 原版兜底"解析——hub 不再要求玩家先手动选分支才能编辑
        if (holder == null && (recipeId == null || recipeId.isBlank())) {
            var ext = findPreferredExternalRecipe(part, level, itemId);
            if (ext != null) {
                fillFromExternalDef(logic, item, ext);
                part.getHost().markForSave();
                appeng.menu.MenuOpener.open(part.getMenuType(player), player,
                        appeng.menu.locator.MenuLocators.forPart(part));
                return;
            }
            holder = findProcessingRecipeFor(part, item);
        }
        if (holder != null && level != null) {
            // 输入：按配方材料聚合（处理样板无摆放位置概念）。
            // 同类物品合并数量叠加：配方要 2×生物燃料就是一个格子 ×2——
            // 收割的外部输入是"按格数展开的单件列表"（树的语义），不合并会拆成一格一个
            var inputs = logic.getEncodedInputInv();
            var merged = new java.util.LinkedHashMap<Item, Integer>();
            for (Ingredient ingredient : holder.value().getIngredients()) {
                if (ingredient.isEmpty()) {
                    continue;
                }
                ItemStack[] stacks = ingredient.getItems();
                if (stacks.length > 0) {
                    merged.merge(stacks[0].getItem(), 1, Integer::sum);
                }
            }
            int slot = 0;
            for (var entry : merged.entrySet()) {
                if (slot >= inputs.size()) {
                    break;
                }
                inputs.setStack(slot++, GenericStack.fromItemStack(new ItemStack(entry.getKey(), entry.getValue())));
            }
            // 转化配方的流体环境是 AE2 一等材料：直接编码为流体输入（如 水×1000mB），
            // 不是水桶——AEKey 空间里物品与流体平级，AE2 样板原生支持
            var fluid = RecipeSource.fluidEnvironmentOf(holder.value());
            if (fluid != null && slot < inputs.size()) {
                inputs.setStack(slot++, new GenericStack(
                        appeng.api.stacks.AEFluidKey.of(fluid),
                        net.neoforged.neoforge.fluids.FluidType.BUCKET_VOLUME));
            }
            logic.getEncodedOutputInv().setStack(0, GenericStack.fromItemStack(
                    holder.value().getResultItem(level.registryAccess())));
        } else {
            fillFromExternalRecipe(part, logic, item, recipeId);
        }
        part.getHost().markForSave();
        appeng.menu.MenuOpener.open(part.getMenuType(player), player, appeng.menu.locator.MenuLocators.forPart(part));
    }

    /** 无原版配方可用时按收割的外部配方预填（按 recipeId 反查；未带 id 时取首条） */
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
            fillFromExternalDef(logic, item, externalDef);
        } else {
            // 无配方兜底：输出预填该物品（正常情况下客户端已按"配方已确定"挡住）
            logic.getEncodedOutputInv().setStack(0, GenericStack.fromItemStack(new ItemStack(item)));
        }
    }

    /**
     * hub/样板覆盖节点双击（未带配方 id）的首选收割配方：选择记忆里选过的配方 > 该产物首条
     */
    @Nullable
    private static RecipeTreeResolver.ExternalRecipe findPreferredExternalRecipe(
            PartSmartPatternEncodingTerminal part, net.minecraft.world.level.Level level, String itemId) {
        if (level.getServer() != null) {
            String selected = io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory
                    .get(level.getServer()).selectionsView().get(itemId);
            if (selected != null) {
                var bySelection = findExternalRecipe(part, selected);
                if (bySelection != null) {
                    return bySelection;
                }
            }
        }
        var defs = part.externalRecipes.get(BuiltInRegistries.ITEM.get(ResourceLocation.parse(itemId)));
        return defs != null && !defs.isEmpty() ? defs.get(0) : null;
    }

    /** 按收割定义填输入（物品合并数量 + 材料按 MaterialSpec 编码）与输出 */
    private static void fillFromExternalDef(appeng.parts.encoding.PatternEncodingLogic logic,
                                            Item item, RecipeTreeResolver.ExternalRecipe externalDef) {
        // 同类物品合并数量叠加（配方要 2×生物燃料 = 一个格子 ×2）：收割输入是
        // 按树"格数"语义展开的单件列表，逐份占格会拆成多个 1× 格子
        var inputs = logic.getEncodedInputInv();
        var merged = new java.util.LinkedHashMap<Item, Integer>();
        for (ItemStack input : externalDef.inputs()) {
            if (!input.isEmpty()) {
                merged.merge(input.getItem(), 1, Integer::sum);
            }
        }
        int slot = 0;
        for (var entry : merged.entrySet()) {
            if (slot >= inputs.size()) {
                break;
            }
            inputs.setStack(slot++, GenericStack.fromItemStack(
                    new ItemStack(entry.getKey(), entry.getValue())));
        }
        // 流体输入与化学品输入：统一 MaterialSpec，按键空间编码
        // （流体 → AEFluidKey；化学品 → Applied Mekanistics 的 MekanismKey）
        for (var spec : RecipeSource.parseMaterials(externalDef.fluidInputs(), externalDef.chemicalInputs())) {
            if (slot >= inputs.size()) {
                break;
            }
            var materialStack = spec.toGenericStack();
            if (materialStack != null) {
                inputs.setStack(slot++, materialStack);
            }
        }
        var outputItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse(externalDef.outputItemId()));
        logic.getEncodedOutputInv().setStack(0, GenericStack.fromItemStack(
                new ItemStack(outputItem, Math.max(1, externalDef.outputCount()))));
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

    /**
     * 材料节点路径的样板填充（双击材料节点，如 洗矿机/溶解室配方）：
     * 按 recipeId（ae2intelligence:chem/<hash>）反查收割的材料配方——输入照常
     * （物品合并数量 + 流体/化学品按 MaterialSpec 编码），输出 = 材料本身
     * （统一经 {@link io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec#toGenericStack}
     * 按键空间编码——未来新键空间的输出无需再改这里；未装联动/查不到配方直接不开编辑）。
     */
    private static void fillFromChemicalRecipe(PartSmartPatternEncodingTerminal part,
                                               appeng.parts.encoding.PatternEncodingLogic logic,
                                               String recipeId) {
        var def = findChemicalRecipe(part, recipeId);
        if (def == null) {
            int total = 0;
            for (var byKey : part.materialRecipes.values()) {
                for (var defs : byKey.values()) {
                    total += defs.size();
                }
            }
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[双击] 化学配方未命中: 期望 {}，暂存共 {} 条", recipeId, total);
            return;
        }
        var output = new io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec(
                def.kind(), def.chemicalKey(), def.outputAmount()).toGenericStack();
        if (output == null) {
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[双击] 材料输出无法编码（联动缺失/化学品查不到）: {}:{}",
                    def.kind(), def.chemicalKey());
            return;
        }
        var inputs = logic.getEncodedInputInv();
        int slot = 0;
        var merged = new java.util.LinkedHashMap<Item, Integer>();
        for (ItemStack input : def.inputs()) {
            if (!input.isEmpty()) {
                merged.merge(input.getItem(), 1, Integer::sum);
            }
        }
        for (var entry : merged.entrySet()) {
            if (slot >= inputs.size()) {
                break;
            }
            inputs.setStack(slot++, GenericStack.fromItemStack(
                    new ItemStack(entry.getKey(), entry.getValue())));
        }
        for (var spec : RecipeSource.parseMaterials(def.fluidInputs(), def.chemicalInputs())) {
            if (slot >= inputs.size()) {
                break;
            }
            var materialStack = spec.toGenericStack();
            if (materialStack != null) {
                inputs.setStack(slot++, materialStack);
            }
        }
        logic.getEncodedOutputInv().setStack(0, output);
    }

    /** 按材料配方的确定性合成 id（ae2intelligence:chem/<hash>，单一权威 ChemRecipeIds）
     *  在按键空间分组暂存的配方表里反查定义 */
    static MaterialRecipeDef findChemicalRecipe(
            PartSmartPatternEncodingTerminal part, String recipeId) {
        for (var byKey : part.materialRecipes.values()) {
            for (var defs : byKey.values()) {
                for (var def : defs) {
                    if (io.github.madoka520.ae2intelligence.crafting.ChemRecipeIds.of(def)
                            .toString().equals(recipeId)) {
                        return def;
                    }
                }
            }
        }
        return null;
    }
}

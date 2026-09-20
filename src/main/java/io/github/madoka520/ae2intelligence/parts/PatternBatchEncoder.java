package io.github.madoka520.ae2intelligence.parts;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.implementations.blockentities.ICraftingMachine;
import appeng.api.networking.IGrid;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.GenericStack;
import appeng.blockentity.crafting.MolecularAssemblerBlockEntity;
import appeng.helpers.patternprovider.PatternContainer;
import io.github.madoka520.ae2intelligence.SmartTreeConfig;
import io.github.madoka520.ae2intelligence.crafting.RecipeSource;
import io.github.madoka520.ae2intelligence.network.records.BatchEncodePatterns;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.fluids.FluidType;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 批量编码样板（阶段 C，服务端执行）：按客户端组好的节点计划逐条编码投放——
 * <ul>
 * <li><b>跳过</b>：网络已有该物品样板（craftables 判定，与绿色样板节点同口径）、
 *     空白样板不足、配方失效；</li>
 * <li><b>合成样板</b>（CraftingRecipe）：{@code PatternDetailsHelper.encodeCraftingPattern}
 *     （shaped 配方按宽高重排进 3×3 稀疏网格，shapeless 依序），投放目标 =
 *     分子装配室样板槽（{@code INV_MAIN} 第 9 格，即 combined 库存 grid 0-8 后的一格）；
 *     装配室都满 → 兜底"贴着 ICraftingMachine（装配室）的供应器"→ 再兜底玩家背包；</li>
 * <li><b>处理样板</b>：原版非合成配方按材料合并编码；收割外部配方按稳定 id 反查；
 *     投放目标 = <b>贴着该机器的供应器</b>（枚举 PatternContainer，块形态扫 6 邻、
 *     部件形态取正面，比对机器方块物品 == 客户端机器提示），无匹配 → 玩家背包。</li>
 * </ul>
 * 每条消耗 1 张空白样板（ME 网络存储优先，背包兜底）；统计回报聊天栏；结束后重发树（新样板物品变绿）。
 */
final class PatternBatchEncoder {

    /** 工具类只放静态成员，禁止实例化 */
    private PatternBatchEncoder() {
    }

    /** 空白样板物品 id（消耗源 = 玩家背包） */
    private static final String BLANK_PATTERN_ID = "ae2:blank_pattern";

    static void run(PartSmartPatternEncodingTerminal part, ServerPlayer player,
                    List<BatchEncodePatterns.Entry> entries) {
        Level level = part.getLevel();
        if (level == null || level.getServer() == null) {
            return;
        }
        // 网络已有样板的物品（与树 patternCovered 同口径）
        Set<Item> covered = part.buildPatternState(level).covered();
        // 样板缓存索引（产物物品 → 槽位）：批量时命中且网络里有对应机器 → 从缓存取出部署
        // （不重复生成、不耗空白）；网络里没有机器/没空位 → 留在缓存（跳过计数）
        var cacheSlots = new java.util.HashMap<Item, Integer>();
        io.github.madoka520.ae2intelligence.crafting.PatternCacheData cacheData = null;
        if (level.getServer() != null) {
            // 网络分份缓存（2026-09-19）：批量编码锚在编码终端部件上，取其所在网络的份
            cacheData = io.github.madoka520.ae2intelligence.crafting.PatternCaches.cacheFor(part);
            var cacheHandler = cacheData.handler();
            for (int s = 0; s < cacheHandler.getSlots(); s++) {
                var stack = cacheHandler.getStackInSlot(s);
                if (stack.isEmpty()) {
                    continue;
                }
                var details = PatternDetailsHelper.decodePattern(stack, level);
                var output = details == null ? null : details.getPrimaryOutput();
                if (output != null && output.what() instanceof appeng.api.stacks.AEItemKey key
                        && output.amount() > 0) {
                    cacheSlots.putIfAbsent(key.getItem(), s);
                }
            }
        }
        IGrid grid = part.getMainNode().getGrid();
        var providers = providers(grid);

        int crafted = 0;
        int toAssembler = 0;
        int toProvider = 0;
        int toCache = 0;
        int toPlayer = 0;
        int skippedExisting = 0;
        int fromCache = 0;
        int skippedCache = 0;
        int skippedNoBlank = 0;
        int skippedInvalid = 0;
        int skippedNoCompat = 0;
        var namesAssembler = new java.util.ArrayList<String>();
        var namesProvider = new java.util.ArrayList<String>();
        var namesCache = new java.util.ArrayList<String>();
        var namesPlayer = new java.util.ArrayList<String>();

        for (var entry : entries) {
            // 材料配方（化学品/流体输出的机器配方）：itemId 为自描述材料键（"键空间:id"）——
            // 按稳定配方 id 反查收割暂存，输出经 MaterialSpec.toGenericStack 构造（化学品需
            // Applied Mekanistics；缺联动跳过并计数）。判重按 AEKey（网络可合成查询），
            // 缓存判重不适用（缓存槽索引按物品产物建）
            if (io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.isMaterialKey(entry.itemId())) {
                var def = PartPatternEditor.findChemicalRecipe(part, entry.recipeId());
                if (def == null) {
                    skippedInvalid++;
                    io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                            "[批量诊断] {} @ {} → 跳过(材料配方未命中暂存)", entry.itemId(), entry.recipeId());
                    continue;
                }
                var output = new io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec(
                        def.kind(), def.chemicalKey(), Math.max(1, def.outputAmount())).toGenericStack();
                if (output == null) {
                    skippedNoCompat++;
                    io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                            "[批量诊断] {} @ {} → 跳过(材料输出无法编码:联动缺失/键查不到)",
                            entry.itemId(), entry.recipeId());
                    continue;
                }
                if (grid.getCraftingService().isCraftable(output.what())) {
                    skippedExisting++;
                    io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                            "[批量诊断] {} @ {} → 跳过(已有样板)", entry.itemId(), entry.recipeId());
                    continue;
                }
                ItemStack pattern = encodeMaterialRecipe(def);
                if (pattern.isEmpty()) {
                    skippedInvalid++;
                    continue;
                }
                if (!consumeBlank(player, grid)) {
                    skippedNoBlank++;
                    continue;
                }
                String where = placeProcessing(level, providers, pattern, entry.machineItemId(), player, part);
                crafted++;
                var name = def.chemicalKey();
                if (where == null) {
                    toPlayer++;
                    namesPlayer.add(name);
                } else {
                    switch (where) {
                        case "assembler" -> {
                            toAssembler++;
                            namesAssembler.add(name);
                        }
                        case "cache" -> {
                            toCache++;
                            namesCache.add(name);
                        }
                        default -> {
                            toProvider++;
                            namesProvider.add(name);
                        }
                    }
                }
                io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                        "[批量诊断] {} @ {} → {} → {}", entry.itemId(), entry.recipeId(), where, name);
                continue;
            }
            var itemLoc = ResourceLocation.tryParse(entry.itemId());
            Item item = itemLoc == null ? null : BuiltInRegistries.ITEM.get(itemLoc);
            if (item == null || item == Items.AIR) {
                skippedInvalid++;
                continue;
            }
            if (covered.contains(item)) {
                skippedExisting++;
                io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                        "[批量诊断] {} @ {} → 跳过(已有样板)", entry.itemId(), entry.recipeId());
                continue;
            }
            Integer cacheSlot = cacheSlots.get(item);
            if (cacheSlot != null) {
                // 缓存里有该物品的样板：网络里有对应机器（供应器/装配室有空位）→ 取出部署；
                // 没有 → 留在缓存（跳过）。部署走与新生成相同的投放链，但失败 NEVER 掉背包
                var cached = cacheData.handler().getStackInSlot(cacheSlot);
                String where = cached.getItem() == appeng.core.definitions.AEItems.CRAFTING_PATTERN.get()
                        ? tryPlaceCrafting(level, grid, providers, cached)
                        : tryPlaceProcessing(level, providers, cached, entry.machineItemId());
                if (where != null) {
                    cacheData.handler().setStackInSlot(cacheSlot, ItemStack.EMPTY);
                    fromCache++;
                    var cacheName = entry.itemId();
                    switch (where) {
                        case "assembler" -> {
                            toAssembler++;
                            namesAssembler.add(cacheName);
                        }
                        default -> {
                            toProvider++;
                            namesProvider.add(cacheName);
                        }
                    }
                    crafted++;
                    io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                            "[批量诊断] {} @ {} → 缓存取用 → {}", entry.itemId(), entry.recipeId(), where);
                    continue;
                }
                skippedCache++;
                io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                        "[批量诊断] {} @ {} → 跳过(缓存已有,网络无对应机器)", entry.itemId(), entry.recipeId());
                continue;
            }
            // 先编码后消耗：编不出（配方失效）不浪费空白样板
            ItemStack pattern = encode(part, level, entry);
            if (pattern.isEmpty()) {
                skippedInvalid++;
                io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                        "[批量诊断] {} @ {} → 跳过(编码失败:配方失效)", entry.itemId(), entry.recipeId());
                continue;
            }
            if (!consumeBlank(player, grid)) {
                skippedNoBlank++;
                io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                        "[批量诊断] {} @ {} → 跳过(缺空白样板)", entry.itemId(), entry.recipeId());
                continue;
            }
            // 投放
            String where;
            if (pattern.getItem() == appeng.core.definitions.AEItems.CRAFTING_PATTERN.get()) {
                where = placeCrafting(level, grid, providers, pattern, player, part);
            } else {
                where = placeProcessing(level, providers, pattern, entry.machineItemId(), player, part);
            }
            crafted++;
            var name = entry.itemId();
            switch (where) {
                case "assembler" -> {
                    toAssembler++;
                    namesAssembler.add(name);
                }
                case "provider" -> {
                    toProvider++;
                    namesProvider.add(name);
                }
                case "cache" -> {
                    toCache++;
                    namesCache.add(name);
                }
                default -> {
                    toPlayer++;
                    namesPlayer.add(name);
                }
            }
            // 本批次已生成的物品立即视为已有（同批重复条目不会二次生成）
            covered.add(item);
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[批量诊断] {} @ {} → {} (machine={})", entry.itemId(), entry.recipeId(), where,
                    entry.machineItemId());
        }

        if (crafted == 0 && skippedExisting == 0) {
            // 原因片段作 Component 参数传给翻译键（服务端不解析语言，客户端按自身 locale 渲染）
            Component reason = skippedInvalid > 0
                    ? Component.translatable("message.ae2intelligence.batch.reason_invalid", skippedInvalid)
                    : skippedNoBlank > 0
                    ? Component.translatable("message.ae2intelligence.batch.reason_no_blank", skippedNoBlank)
                    : Component.empty();
            player.sendSystemMessage(Component.translatable("message.ae2intelligence.batch.none", reason)
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        var report = Component.translatable("message.ae2intelligence.batch.report",
                        crafted, toAssembler, toProvider, toCache, toPlayer)
                .withStyle(ChatFormatting.GREEN);
        if (skippedExisting > 0) {
            report = report.copy().append(Component.translatable(
                            "message.ae2intelligence.batch.skip_existing", skippedExisting)
                    .withStyle(ChatFormatting.GRAY));
        }
        if (fromCache > 0) {
            report = report.copy().append(Component.translatable(
                            "message.ae2intelligence.batch.from_cache", fromCache)
                    .withStyle(ChatFormatting.AQUA));
        }
        if (skippedCache > 0) {
            report = report.copy().append(Component.translatable(
                            "message.ae2intelligence.batch.skip_cache", skippedCache)
                    .withStyle(ChatFormatting.YELLOW));
        }
        if (skippedNoBlank > 0) {
            report = report.copy().append(Component.translatable(
                            "message.ae2intelligence.batch.skip_no_blank", skippedNoBlank)
                    .withStyle(ChatFormatting.YELLOW));
        }
        if (skippedNoCompat > 0) {
            report = report.copy().append(Component.translatable(
                            "message.ae2intelligence.batch.skip_no_compat", skippedNoCompat)
                    .withStyle(ChatFormatting.YELLOW));
        }
        if (skippedInvalid > 0) {
            report = report.copy().append(Component.translatable(
                            "message.ae2intelligence.batch.skip_invalid", skippedInvalid)
                    .withStyle(ChatFormatting.RED));
        }
        player.sendSystemMessage(report);
        // 逐去向的物品清单（超过 6 个折叠计数）——合成样板进装配室/缓存的不会在树上
        // 变绿（craftables 只统计供应器里的样板），清单是它们去向的唯一可见反馈
        appendDetail(player, "message.ae2intelligence.dest.assembler", namesAssembler, ChatFormatting.AQUA);
        appendDetail(player, "message.ae2intelligence.dest.provider", namesProvider, ChatFormatting.GREEN);
        appendDetail(player, "message.ae2intelligence.dest.cache", namesCache, ChatFormatting.YELLOW);
        appendDetail(player, "message.ae2intelligence.dest.player", namesPlayer, ChatFormatting.GRAY);
    }

    /** 追加一行去向明细（空清单跳过；超过 6 个名字折叠计数）。名字清单的 分隔符/折叠尾缀
     *  走翻译键（服务端发 Component 树，客户端按 locale 渲染——与树屏 joinNames 同构） */
    private static void appendDetail(ServerPlayer player, String whereKey, List<String> names,
                                     ChatFormatting color) {
        if (names.isEmpty()) {
            return;
        }
        var shown = Component.empty();
        int limit = Math.min(6, names.size());
        for (int i = 0; i < limit; i++) {
            if (i > 0) {
                shown.append(Component.translatable("message.ae2intelligence.sep"));
            }
            shown.append(Component.literal(names.get(i)));
        }
        if (names.size() > limit) {
            shown.append(Component.translatable("message.ae2intelligence.list_more", names.size()));
        }
        player.sendSystemMessage(Component.translatable("message.ae2intelligence.batch.detail",
                        Component.translatable(whereKey), shown)
                .withStyle(ChatFormatting.GRAY).withStyle(color));
    }

    // ---------- 编码 ----------

    /**
     * 材料配方（化学品/流体输出的机器配方）→ 处理样板：物品输入按同类合并数量叠加
     * （与收割配方路径同语义），流体/化学品输入经 {@link MaterialSpec#toGenericStack}
     * 进输入列，输出 = 材料本体（化学品需 Applied Mekanistics，联动缺失返回 EMPTY）。
     */
    private static ItemStack encodeMaterialRecipe(
            io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef def) {
        var output = new io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec(
                def.kind(), def.chemicalKey(), Math.max(1, def.outputAmount())).toGenericStack();
        if (output == null) {
            return ItemStack.EMPTY;
        }
        var inputs = new ArrayList<GenericStack>();
        var merged = new LinkedHashMap<Item, Integer>();
        for (ItemStack stack : def.inputs()) {
            if (!stack.isEmpty()) {
                merged.merge(stack.getItem(), 1, Integer::sum);
            }
        }
        for (var e : merged.entrySet()) {
            inputs.add(GenericStack.fromItemStack(new ItemStack(e.getKey(), e.getValue())));
        }
        for (var spec : RecipeSource.parseMaterials(def.fluidInputs(), def.chemicalInputs())) {
            var materialStack = spec.toGenericStack();
            if (materialStack != null) {
                inputs.add(materialStack);
            }
        }
        return PatternDetailsHelper.encodeProcessingPattern(inputs, List.of(output));
    }

    /** 编码一条：合成配方 → 合成样板；其余（原版机器配方/收割配方）→ 处理样板；失败返回 EMPTY */
    @Nullable
    private static ItemStack encode(PartSmartPatternEncodingTerminal part, Level level,
                                    BatchEncodePatterns.Entry entry) {
        var id = ResourceLocation.tryParse(entry.recipeId());
        RecipeHolder<?> holder = id == null ? null
                : level.getServer().getRecipeManager().byKey(id).orElse(null);
        if (holder != null && holder.value() instanceof CraftingRecipe) {
            @SuppressWarnings("unchecked")
            RecipeHolder<CraftingRecipe> craftingHolder = (RecipeHolder<CraftingRecipe>) holder;
            return encodeCrafting(craftingHolder, craftingHolder.value(), level);
        }
        // 处理样板：原版非合成配方（材料合并 + 转化配方流体环境）
        if (holder != null) {
            var merged = new LinkedHashMap<Item, Integer>();
            for (var ingredient : holder.value().getIngredients()) {
                if (ingredient.isEmpty()) {
                    continue;
                }
                ItemStack[] stacks = ingredient.getItems();
                if (stacks.length > 0) {
                    merged.merge(stacks[0].getItem(), 1, Integer::sum);
                }
            }
            var inputs = new ArrayList<GenericStack>();
            for (var e : merged.entrySet()) {
                inputs.add(GenericStack.fromItemStack(new ItemStack(e.getKey(), e.getValue())));
            }
            var fluid = RecipeSource.fluidEnvironmentOf(holder.value());
            if (fluid != null) {
                inputs.add(new GenericStack(AEFluidKey.of(fluid), FluidType.BUCKET_VOLUME));
            }
            var result = holder.value().getResultItem(level.registryAccess());
            if (result.isEmpty()) {
                return ItemStack.EMPTY;
            }
            return PatternDetailsHelper.encodeProcessingPattern(inputs,
                    List.of(GenericStack.fromItemStack(result.copy())));
        }
        // 收割的外部机器配方：按稳定 id 反查暂存定义
        var ext = findExternal(part, entry.recipeId());
        if (ext == null) {
            return ItemStack.EMPTY;
        }
        var inputs = new ArrayList<GenericStack>();
        var merged = new LinkedHashMap<Item, Integer>();
        for (ItemStack stack : ext.inputs()) {
            if (!stack.isEmpty()) {
                merged.merge(stack.getItem(), 1, Integer::sum);
            }
        }
        for (var e : merged.entrySet()) {
            inputs.add(GenericStack.fromItemStack(new ItemStack(e.getKey(), e.getValue())));
        }
        for (var spec : RecipeSource.parseMaterials(ext.fluidInputs(), ext.chemicalInputs())) {
            var materialStack = spec.toGenericStack();
            if (materialStack != null) {
                inputs.add(materialStack);
            }
        }
        Item output = BuiltInRegistries.ITEM.get(ResourceLocation.parse(ext.outputItemId()));
        return PatternDetailsHelper.encodeProcessingPattern(inputs, List.of(GenericStack.fromItemStack(
                new ItemStack(output, Math.max(1, ext.outputCount())))));
    }

    /** 合成样板：shaped 按宽高重排进 3×3 稀疏网格（位置错装配室做不出来），shapeless 依序 */
    private static ItemStack encodeCrafting(RecipeHolder<CraftingRecipe> holder, CraftingRecipe recipe,
                                            Level level) {
        ItemStack out = recipe.getResultItem(level.registryAccess());
        if (out.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack[] sparse = new ItemStack[9];
        java.util.Arrays.fill(sparse, ItemStack.EMPTY);
        var ingredients = recipe.getIngredients();
        if (recipe instanceof ShapedRecipe shaped) {
            int w = Math.min(3, shaped.getWidth());
            for (int i = 0; i < ingredients.size() && i < shaped.getWidth() * shaped.getHeight(); i++) {
                var stacks = ingredients.get(i).getItems();
                if (stacks.length == 0) {
                    continue;
                }
                int gridIndex = (i / shaped.getWidth()) * 3 + (i % shaped.getWidth());
                if (gridIndex < 9) {
                    sparse[gridIndex] = stacks[0];
                }
            }
        } else {
            int slot = 0;
            for (var ingredient : ingredients) {
                if (slot >= 9) {
                    break;
                }
                var stacks = ingredient.getItems();
                if (stacks.length > 0) {
                    sparse[slot++] = stacks[0];
                }
            }
        }
        return PatternDetailsHelper.encodeCraftingPattern(holder, sparse, out.copy(),
                SmartTreeConfig.ALLOW_TAG_SUBSTITUTION.get(), false);
    }

    /** 按收割稳定 id 反查部件暂存的外部配方 */
    @Nullable
    private static io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver.ExternalRecipe findExternal(
            PartSmartPatternEncodingTerminal part, String recipeId) {
        for (var defs : part.externalRecipes().values()) {
            for (var def : defs) {
                if (RecipeSource.externalIdOf(def).toString().equals(recipeId)) {
                    return def;
                }
            }
        }
        return null;
    }

    // ---------- 投放 ----------

    /** 合成样板投放：装配室样板槽 → 贴装配室的供应器 → 样板缓存 → 玩家背包 */
    private static String placeCrafting(Level level, IGrid grid, List<Provider> providers,
                                        ItemStack pattern, ServerPlayer player, PartSmartPatternEncodingTerminal part) {
        String where = tryPlaceCrafting(level, grid, providers, pattern);
        return where != null ? where : placeIntoCache(level, pattern, player, part);
    }

    /** 处理样板投放：贴着该机器的供应器（方块物品比对客户端机器提示）→ 样板缓存 → 玩家背包 */
    private static String placeProcessing(Level level, List<Provider> providers, ItemStack pattern,
                                          @Nullable String machineItemId, ServerPlayer player,
                                          PartSmartPatternEncodingTerminal part) {
        String where = tryPlaceProcessing(level, providers, pattern, machineItemId);
        return where != null ? where : placeIntoCache(level, pattern, player, part);
    }

    /** 样板缓存兜底（槽满/无匹配机器/无装配室）：满页自动<b>扩一页</b>（无上限），
     *  扩容失败（无 server）才进玩家背包 */
    private static String placeIntoCache(Level level, ItemStack pattern, ServerPlayer player,
                                          PartSmartPatternEncodingTerminal part) {
        if (level.getServer() != null) {
            // 样板不可堆叠：找空槽直插；全满先扩一页再插新页首格（分份缓存经部件网络解析）
            var data = io.github.madoka520.ae2intelligence.crafting.PatternCaches.cacheFor(part);
            var handler = data.handler();
            int slot = -1;
            for (int i = 0; i < handler.getSlots(); i++) {
                if (handler.getStackInSlot(i).isEmpty()) {
                    slot = i;
                    break;
                }
            }
            if (slot < 0) {
                slot = handler.getSlots();
                data.growByPage();
            }
            handler.setStackInSlot(slot, pattern.copy());
            return "cache";
        }
        return giveToPlayer(player, pattern);
    }

    /** 合成样板投放（无兜底）：装配室样板槽 → 贴装配室的供应器；null = 无处可放
     *  （新生成与缓存取用共用；缓存取用失败须留在缓存，NEVER 掉背包） */
    @Nullable
    private static String tryPlaceCrafting(Level level, IGrid grid, List<Provider> providers, ItemStack pattern) {
        if (grid != null) {
            for (Class<?> machineClass : grid.getMachineClasses()) {
                if (!MolecularAssemblerBlockEntity.class.isAssignableFrom(machineClass)) {
                    continue;
                }
                for (var machine : grid.getMachines(machineClass)) {
                    if (!(machine instanceof MolecularAssemblerBlockEntity assembler)) {
                        continue;
                    }
                    // INV_MAIN = combined(gridInv 0-9, patternInv 10)：gridInv 是 9+1 格
                    //（9 格合成网格 + 1 格内部输出位，GUI 不显示）——样板槽是第 10 格
                    //（AE2 菜单 RestrictedInputSlot 同用 10；曾误插第 9 格 = 隐形输出位，用户实锤"装配室里没有"）
                    var inv = assembler.getSubInventory(MolecularAssemblerBlockEntity.INV_MAIN);
                    if (inv.getStackInSlot(10).isEmpty() && inv.insertItem(10, pattern, true).isEmpty()) {
                        inv.insertItem(10, pattern, false);
                        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                                "[批量诊断] 装配室投放 @ {}（插入后样板槽非空: {}）",
                                assembler.getBlockPos().toShortString(), !inv.getStackInSlot(10).isEmpty());
                        return "assembler";
                    } else {
                        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                                "[批量诊断] 装配室 {} 样板槽不可用（占用: {}）",
                                assembler.getBlockPos().toShortString(), !inv.getStackInSlot(10).isEmpty());
                    }
                }
            }
        }
        // 兜底：贴着 ICraftingMachine（分子装配室等）的供应器——AE2 原生布局同样有效
        for (var provider : providers) {
            if (provider.facesCraftingMachine(level) && insertIntoProvider(provider.container(), pattern)) {
                return "provider";
            }
        }
        return null;
    }

    /** 处理样板投放（无兜底）：贴着该机器的供应器；null = 无处可放（缓存取用失败留在缓存） */
    @Nullable
    private static String tryPlaceProcessing(Level level, List<Provider> providers, ItemStack pattern,
                                             @Nullable String machineItemId) {
        if (machineItemId != null && !machineItemId.isEmpty()) {
            for (var provider : providers) {
                if (provider.facesMachine(level, machineItemId) && insertIntoProvider(provider.container(), pattern)) {
                    return "provider";
                }
            }
        }
        return null;
    }

    /** 网格上的样板供应器（含部件/方块两种形态），携带其"机器面"坐标 */
    private static List<Provider> providers(@Nullable IGrid grid) {
        var out = new ArrayList<Provider>();
        if (grid == null) {
            return out;
        }
        for (Class<?> machineClass : grid.getMachineClasses()) {
            if (!PatternContainer.class.isAssignableFrom(machineClass)) {
                continue;
            }
            for (var machine : grid.getMachines(machineClass)) {
                if (!(machine instanceof PatternContainer container)) {
                    continue;
                }
                var faces = new ArrayList<BlockPos>();
                if (machine instanceof BlockEntity be) {
                    // 供应器方块：对六面推送（与 AE2 推送逻辑同口径）
                    for (Direction dir : Direction.values()) {
                        faces.add(be.getBlockPos().relative(dir));
                    }
                } else if (machine instanceof appeng.parts.AEBasePart part) {
                    // 供应器部件：正面（部件贴着的那一格）
                    var cablePos = part.getHost().getBlockEntity().getBlockPos();
                    faces.add(cablePos.relative(part.getSide()));
                }
                out.add(new Provider(container, faces));
            }
        }
        return out;
    }

    /** 供应器 + 其机器面坐标 */
    private record Provider(PatternContainer container, List<BlockPos> faces) {

        /** 机器面上是否有指定方块物品（按物品 id 比对，用于"贴着该机器的供应器"匹配） */
        boolean facesMachine(Level level, String machineItemId) {
            for (BlockPos pos : this.faces) {
                var blockItem = level.getBlockState(pos).getBlock().asItem();
                if (blockItem != Items.AIR
                        && BuiltInRegistries.ITEM.getKey(blockItem).toString().equals(machineItemId)) {
                    return true;
                }
            }
            return false;
        }

        /** 机器面上是否有 AE2 合成机器（分子装配室等，ICraftingMachine 能力存在即算）。
         *  NEVER 用 acceptsPlans() 当判据——它的语义是"当前能否接合成工单"，
         *  装配室自带样板槽有样板时就返回 false（实锤：第一轮占掉自带槽后，
         *  全部贴装配室的供应器被误判不可用，合成样板直落缓存） */
        boolean facesCraftingMachine(Level level) {
            for (BlockPos pos : this.faces) {
                for (Direction dir : Direction.values()) {
                    if (ICraftingMachine.of(level, pos, dir) != null) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    /** 插进供应器样板库存的首个空位 */
    private static boolean insertIntoProvider(PatternContainer container, ItemStack pattern) {
        var inv = container.getTerminalPatternInventory();
        for (int slot = 0; slot < inv.size(); slot++) {
            if (!inv.getStackInSlot(slot).isEmpty()) {
                continue;
            }
            if (inv.insertItem(slot, pattern, true).isEmpty()) {
                inv.insertItem(slot, pattern, false);
                return true;
            }
        }
        return false;
    }

    /** 背包兜底（满则掉在玩家脚下，不丢东西） */
    private static String giveToPlayer(ServerPlayer player, ItemStack pattern) {
        if (!player.getInventory().add(pattern)) {
            player.drop(pattern, false);
        }
        return "player";
    }

    /**
     * 消耗 1 张空白样板：<b>ME 网络存储优先</b>（经 StorageService 提取，玩家身份
     * 记账——有权限/存储分区的网络行为一致），网络没有再从玩家背包兜底
     */
    private static boolean consumeBlank(ServerPlayer player, @Nullable IGrid grid) {
        var blank = BuiltInRegistries.ITEM.get(ResourceLocation.parse(BLANK_PATTERN_ID));
        if (grid != null) {
            long got = grid.getStorageService().getInventory().extract(
                    appeng.api.stacks.AEItemKey.of(new ItemStack(blank)), 1,
                    appeng.api.config.Actionable.MODULATE, new appeng.me.helpers.PlayerSource(player));
            if (got >= 1) {
                return true;
            }
        }
        int slot = player.getInventory().findSlotMatchingItem(new ItemStack(blank));
        if (slot == -1) {
            return false;
        }
        player.getInventory().removeItem(slot, 1);
        return true;
    }
}

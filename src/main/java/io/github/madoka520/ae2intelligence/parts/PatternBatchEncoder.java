package io.github.madoka520.ae2intelligence.parts;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.implementations.blockentities.ICraftingMachine;
import appeng.api.networking.IGrid;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.GenericStack;
import appeng.helpers.patternprovider.PatternContainer;
import io.github.madoka520.ae2intelligence.config.SmartTreeConfig;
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
 *     <b>贴着 ICraftingMachine（装配室等）的供应器</b>（PatternContainer 同契约容器，
 *     含扩展样板供应器等附属供应器）；NEVER 进分子装配室自带样板槽（槽内样板网络
 *     不可见且锁死装配室承接工单，2026-10-18 定稿）；无匹配供应器 → 样板缓存 → 背包；</li>
 * <li><b>处理样板</b>：原版非合成配方按材料合并编码；收割外部配方按稳定 id 反查；
 *     投放目标 = <b>贴着该机器的供应器</b>（枚举 PatternContainer，块形态扫 6 邻、
 *     部件形态取正面，比对机器方块物品 == 客户端机器提示），无匹配 → 玩家背包。</li>
 * </ul>
 * 每条消耗 1 张空白样板（ME 网络存储优先，背包兜底）；统计回报聊天栏；结束后重发树（新样板物品变绿）。
 */
public final class PatternBatchEncoder {

    /** 工具类只放静态成员，禁止实例化 */
    private PatternBatchEncoder() {
    }

    /** 空白样板物品 id（消耗源 = 玩家背包） */
    private static final String BLANK_PATTERN_ID = "ae2:blank_pattern";

    public static void run(TreeTerminalSession session, ServerPlayer player,
                    List<BatchEncodePatterns.Entry> entries) {
        Level level = session.level();
        if (level == null || level.getServer() == null) {
            return;
        }
        // 网络已有样板的物品（与树 patternCovered 同口径）
        Set<Item> covered = session.buildPatternState(level).covered();
        IGrid grid = session.grid();
        if (grid == null) {
            // 会话网格不可达（无线断链/部件失电）：批量要耗空白样板，静默编一半更糟，
            // 给明确反馈后整批不动
            player.sendSystemMessage(Component.translatable(
                            "message.ae2intelligence.wireless.not_linked")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        // 样板缓存索引（产物物品 → 机器+槽位）：批量时命中且网络里有对应机器 → 从缓存取出部署
        // （不重复生成、不耗空白）；网络里没有机器/没空位 → 留在缓存（跳过计数）。
        // 2026-10-13 缓存实体化：缓存=网络上的样板缓存器方块（按坐标稳定排序），
        // 不再有"网络分份 SavedData + 终端保管网络名"那套身份机制
        List<io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity> caches = cacheMachines(grid);
        var cacheSlots = indexCacheSlots(level, caches);
        var providers = providers(grid);

        // 预检（2026-10-18 用户定稿"不足以生成全部样板时应拒绝生成并提示"——无部分成功，
        // 半套样板比没有更误导）：按各条目的跳过条件数出真正要耗空白样板的数量
        //（缓存命中条目取出部署不耗空白，从需求里扣除），网络存储+背包的空白样板
        // 挂不上需求 → 整批拒绝，一条都不编。执行期空白被挪走等竞态仍回落到逐条跳过
        int blanksNeeded = countBlanksNeeded(session, grid, covered, cacheSlots, entries);
        // 缓存器门槛（2026-10-19 用户定稿"没有缓存器则禁止生成样板，NEVER 落背包"）：
        // 供应器放不下的样板以缓存为唯一去处，网络上一台都没有 = 没有安全的兜底位
        if (caches.isEmpty()) {
            player.sendSystemMessage(Component.translatable(
                            "message.ae2intelligence.batch.no_cache")
                    .withStyle(ChatFormatting.RED));
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[批量诊断] 整批拒绝: 网络上没有样板缓存器");
            return;
        }
        long blanksAvailable = countBlanks(player, grid);
        if (blanksNeeded > blanksAvailable) {
            player.sendSystemMessage(Component.translatable(
                            "message.ae2intelligence.batch.no_blank_refuse",
                            blanksNeeded, blanksAvailable)
                    .withStyle(ChatFormatting.RED));
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[批量诊断] 整批拒绝: 空白样板不足 需 {} 现有 {}", blanksNeeded, blanksAvailable);
            return;
        }

        // 逐条目编码投放（材料配方 / 物品两条路），计数与名单记在 tally；最后聊天栏报告
        var context = new Context(session, level, grid, covered, cacheSlots, caches, providers, player);
        var tally = new Tally();
        for (var entry : entries) {
            encodeEntry(context, entry, tally);
        }
        report(player, tally);
    }

    /** 样板缓存索引：产物物品 → 样板缓存器 + 槽位（首个命中格）。批量时命中且网络里有对应机器
     *  → 从缓存取出部署（不重复生成、不耗空白） */
    private static Map<Item, CacheRef> indexCacheSlots(
            Level level, List<io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity> caches) {
        var cacheSlots = new java.util.HashMap<Item, CacheRef>();
        for (var cache : caches) {
            var cacheHandler = cache.handler();
            for (int s = 0; s < cacheHandler.getSlots(); s++) {
                var stack = cacheHandler.getStackInSlot(s);
                if (stack.isEmpty()) {
                    continue;
                }
                var details = PatternDetailsHelper.decodePattern(stack, level);
                var output = details == null ? null : details.getPrimaryOutput();
                if (output != null && output.what() instanceof appeng.api.stacks.AEItemKey key
                        && output.amount() > 0) {
                    cacheSlots.putIfAbsent(key.getItem(), new CacheRef(cache, s));
                }
            }
        }
        return cacheSlots;
    }

    /** 预检：数出真正要耗空白样板的条目数（缓存命中取出部署不耗空白，从需求里扣除） */
    private static int countBlanksNeeded(TreeTerminalSession session, IGrid grid, Set<Item> covered,
                                         Map<Item, CacheRef> cacheSlots, List<BatchEncodePatterns.Entry> entries) {
        int blanksNeeded = 0;
        for (var entry : entries) {
            if (io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.isMaterialKey(entry.itemId())) {
                var def = PartPatternEditor.findChemicalRecipe(session, entry.recipeId());
                if (def == null) {
                    continue;   // 配方失效：不耗空白
                }
                var output = new io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec(
                        def.kind(), def.chemicalKey(), Math.max(1, def.outputAmount())).toGenericStack();
                if (output == null || grid.getCraftingService().isCraftable(output.what())) {
                    continue;   // 输出无法编码 / 网络已有：不耗空白
                }
                blanksNeeded++;
                continue;
            }
            var preLoc = ResourceLocation.tryParse(entry.itemId());
            Item preItem = preLoc == null ? Items.AIR : BuiltInRegistries.ITEM.get(preLoc);
            if (preItem == Items.AIR || covered.contains(preItem) || cacheSlots.containsKey(preItem)) {
                continue;   // 无效物品 / 已有样板 / 缓存取用：不耗空白
            }
            blanksNeeded++;
        }
        return blanksNeeded;
    }

    /** 逐条目处理：材料配方（itemId 为自描述材料键）与物品配方两条路；计数与名单记进 tally。
     *  方法里的 return 即原主循环里的 continue——本条处理到此为止，换下一条 */
    private static void encodeEntry(Context context, BatchEncodePatterns.Entry entry, Tally tally) {
        // 材料配方（化学品/流体输出的机器配方）：itemId 为自描述材料键（"键空间:id"）——
        // 按稳定配方 id 反查收割暂存，输出经 MaterialSpec.toGenericStack 构造（化学品需
        // Applied Mekanistics；缺联动跳过并计数）。判重按 AEKey（网络可合成查询），
        // 缓存判重不适用（缓存槽索引按物品产物建）
        if (io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.isMaterialKey(entry.itemId())) {
            var def = PartPatternEditor.findChemicalRecipe(context.session(), entry.recipeId());
            if (def == null) {
                tally.skippedInvalid++;
                tally.namesInvalid.add(entry.itemId());
                io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                        "[批量诊断] {} @ {} → 跳过(材料配方未命中暂存)", entry.itemId(), entry.recipeId());
                return;
            }
            var output = new io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec(
                    def.kind(), def.chemicalKey(), Math.max(1, def.outputAmount())).toGenericStack();
            if (output == null) {
                tally.skippedNoCompat++;
                tally.namesNoCompat.add(def.chemicalKey());
                io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                        "[批量诊断] {} @ {} → 跳过(材料输出无法编码:联动缺失/键查不到)",
                        entry.itemId(), entry.recipeId());
                return;
            }
            if (context.grid().getCraftingService().isCraftable(output.what())) {
                tally.skippedExisting++;
                tally.namesExisting.add(def.chemicalKey());
                io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                        "[批量诊断] {} @ {} → 跳过(已有样板)", entry.itemId(), entry.recipeId());
                return;
            }
            ItemStack pattern = encodeMaterialRecipe(def);
            if (pattern.isEmpty()) {
                tally.skippedInvalid++;
                tally.namesInvalid.add(def.chemicalKey());
                return;
            }
            if (!consumeBlank(context.player(), context.grid())) {
                tally.skippedNoBlank++;
                tally.namesNoBlank.add(def.chemicalKey());
                return;
            }
            String where = placeProcessing(context.level(), context.providers(), pattern, entry.machineItemIds(),
                    context.player(), context.caches());
            tally.crafted++;
            var name = def.chemicalKey();
            switch (where == null ? "cache" : where) {
                case "provider" -> {
                    tally.toProvider++;
                    tally.namesProvider.add(name);
                }
                default -> {
                    tally.toCache++;
                    tally.namesCache.add(name);
                }
            }
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[批量诊断] {} @ {} → {} → {}", entry.itemId(), entry.recipeId(), where, name);
            return;
        }
        var itemLoc = ResourceLocation.tryParse(entry.itemId());
        Item item = itemLoc == null ? null : BuiltInRegistries.ITEM.get(itemLoc);
        if (item == null || item == Items.AIR) {
            tally.skippedInvalid++;
            tally.namesInvalid.add(entry.itemId());
            return;
        }
        // 展示名（跳过原因/去向名单用——原始 id 对玩家不友好）
        var displayName = item.getDescription().getString();
        if (context.covered().contains(item)) {
            tally.skippedExisting++;
            tally.namesExisting.add(displayName);
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[批量诊断] {} @ {} → 跳过(已有样板)", entry.itemId(), entry.recipeId());
            return;
        }
        var cacheRef = context.cacheSlots().get(item);
        if (cacheRef != null) {
            // 缓存里有该物品的样板：网络里有对应机器（贴机器供应器有空位）→ 取出部署；
            // 没有 → 留在缓存（跳过）。部署走与新生成相同的投放链，但失败 NEVER 掉背包
            var cached = cacheRef.be().handler().getStackInSlot(cacheRef.slot());
            String where = cached.getItem() == appeng.core.definitions.AEItems.CRAFTING_PATTERN.get()
                    ? tryPlaceCrafting(context.level(), context.providers(), cached)
                    : tryPlaceProcessing(context.level(), context.providers(), cached, entry.machineItemIds());
            if (where != null) {
                cacheRef.be().handler().setStackInSlot(cacheRef.slot(), ItemStack.EMPTY);
                tally.fromCache++;
                tally.toProvider++;
                tally.namesProvider.add(displayName);
                tally.crafted++;
                io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                        "[批量诊断] {} @ {} → 缓存取用 → {}", entry.itemId(), entry.recipeId(), where);
                return;
            }
            tally.skippedCache++;
            tally.namesCacheSkip.add(displayName);
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[批量诊断] {} @ {} → 跳过(缓存已有,网络无对应机器)", entry.itemId(), entry.recipeId());
            return;
        }
        // 先编码后消耗：编不出（配方失效）不浪费空白样板
        ItemStack pattern = encode(context.session(), context.level(), entry);
        if (pattern.isEmpty()) {
            tally.skippedInvalid++;
            tally.namesInvalid.add(displayName);
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[批量诊断] {} @ {} → 跳过(编码失败:配方失效)", entry.itemId(), entry.recipeId());
            return;
        }
        if (!consumeBlank(context.player(), context.grid())) {
            tally.skippedNoBlank++;
            tally.namesNoBlank.add(displayName);
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[批量诊断] {} @ {} → 跳过(缺空白样板)", entry.itemId(), entry.recipeId());
            return;
        }
        // 投放
        String where;
        if (pattern.getItem() == appeng.core.definitions.AEItems.CRAFTING_PATTERN.get()) {
            where = placeCrafting(context.level(), context.providers(), pattern, context.player(), context.caches());
        } else {
            where = placeProcessing(context.level(), context.providers(), pattern, entry.machineItemIds(),
                    context.player(), context.caches());
        }
        tally.crafted++;
        var name = displayName;
        switch (where) {
            case "provider" -> {
                tally.toProvider++;
                tally.namesProvider.add(name);
            }
            default -> {
                tally.toCache++;
                tally.namesCache.add(name);
            }
        }
        // 本批次已生成的物品立即视为已有（同批重复条目不会二次生成）
        context.covered().add(item);
        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                "[批量诊断] {} @ {} → {} (machines={})", entry.itemId(), entry.recipeId(), where,
                entry.machineItemIds());
    }

    /** 聊天栏报告：一条都没生成 = 罗列全部非零跳过类目；否则统计 + 各去向的明细 */
    private static void report(ServerPlayer player, Tally tally) {
        // 一条都没生成：罗列全部非零跳过类目（原来只报失效/缺空白其一，缓存已有、
        // 需联动等原因会整段沉默——2026-10-18 用户定稿"其他原因也要说明"）
        if (tally.crafted == 0) {
            var reasons = Component.empty();
            if (tally.skippedExisting > 0) {
                reasons = reasons.append(Component.translatable(
                        "message.ae2intelligence.batch.skip_existing", tally.skippedExisting));
            }
            if (tally.skippedCache > 0) {
                reasons = reasons.append(Component.translatable(
                        "message.ae2intelligence.batch.skip_cache", tally.skippedCache));
            }
            if (tally.skippedNoBlank > 0) {
                reasons = reasons.append(Component.translatable(
                        "message.ae2intelligence.batch.skip_no_blank", tally.skippedNoBlank));
            }
            if (tally.skippedNoCompat > 0) {
                reasons = reasons.append(Component.translatable(
                        "message.ae2intelligence.batch.skip_no_compat", tally.skippedNoCompat));
            }
            if (tally.skippedInvalid > 0) {
                reasons = reasons.append(Component.translatable(
                        "message.ae2intelligence.batch.skip_invalid", tally.skippedInvalid));
            }
            player.sendSystemMessage(Component.translatable("message.ae2intelligence.batch.none", reasons)
                    .withStyle(ChatFormatting.GRAY));
            appendSkipDetails(player, tally.namesExisting, tally.namesCacheSkip, tally.namesNoBlank,
                    tally.namesNoCompat, tally.namesInvalid);
            return;
        }
        var report = Component.translatable("message.ae2intelligence.batch.report",
                        tally.crafted, tally.toProvider, tally.toCache)
                .withStyle(ChatFormatting.GREEN);
        if (tally.skippedExisting > 0) {
            report = report.copy().append(Component.translatable(
                            "message.ae2intelligence.batch.skip_existing", tally.skippedExisting)
                    .withStyle(ChatFormatting.GRAY));
        }
        if (tally.fromCache > 0) {
            report = report.copy().append(Component.translatable(
                            "message.ae2intelligence.batch.from_cache", tally.fromCache)
                    .withStyle(ChatFormatting.AQUA));
        }
        if (tally.skippedCache > 0) {
            report = report.copy().append(Component.translatable(
                            "message.ae2intelligence.batch.skip_cache", tally.skippedCache)
                    .withStyle(ChatFormatting.YELLOW));
        }
        if (tally.skippedNoBlank > 0) {
            report = report.copy().append(Component.translatable(
                            "message.ae2intelligence.batch.skip_no_blank", tally.skippedNoBlank)
                    .withStyle(ChatFormatting.YELLOW));
        }
        if (tally.skippedNoCompat > 0) {
            report = report.copy().append(Component.translatable(
                            "message.ae2intelligence.batch.skip_no_compat", tally.skippedNoCompat)
                    .withStyle(ChatFormatting.YELLOW));
        }
        if (tally.skippedInvalid > 0) {
            report = report.copy().append(Component.translatable(
                            "message.ae2intelligence.batch.skip_invalid", tally.skippedInvalid)
                    .withStyle(ChatFormatting.RED));
        }
        player.sendSystemMessage(report);
        // 逐去向的物品清单（超过 6 个折叠计数）——进缓存的不会在树上变绿
        // （craftables 只统计供应器里的样板），清单是它们去向的可见反馈
        appendDetail(player, "message.ae2intelligence.dest.provider", tally.namesProvider, ChatFormatting.GREEN);
        appendDetail(player, "message.ae2intelligence.dest.cache", tally.namesCache, ChatFormatting.YELLOW);
        appendSkipDetails(player, tally.namesExisting, tally.namesCacheSkip, tally.namesNoBlank,
                tally.namesNoCompat, tally.namesInvalid);
    }

    /** 一批执行期间不变的现场（run 开头备齐）。covered 会被逐条目处理追加：
     *  同批已生成的物品立即视为已有，重复条目不二次生成 */
    private record Context(TreeTerminalSession session, Level level, IGrid grid, Set<Item> covered,
                           Map<Item, CacheRef> cacheSlots,
                           List<io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity> caches,
                           List<Provider> providers, ServerPlayer player) {
    }

    /** 一批的统计：去向计数、各类跳过的计数与名单（聊天栏报告用） */
    private static final class Tally {
        int crafted;
        int toProvider;
        int toCache;
        int skippedExisting;
        int fromCache;
        int skippedCache;
        int skippedNoBlank;
        int skippedInvalid;
        int skippedNoCompat;
        final List<String> namesProvider = new ArrayList<>();
        final List<String> namesCache = new ArrayList<>();
        // 跳过原因各自的物品名单（2026-10-18 用户定稿"其他原因也要说明"——只给计数
        // 不指名，玩家无从知道哪条为什么没生成；名单与去向明细同构折叠展示）
        final List<String> namesExisting = new ArrayList<>();
        final List<String> namesCacheSkip = new ArrayList<>();
        final List<String> namesNoBlank = new ArrayList<>();
        final List<String> namesInvalid = new ArrayList<>();
        final List<String> namesNoCompat = new ArrayList<>();
    }

    /** 跳过原因的物品名单（与去向明细同构：空清单跳过、超 6 个折叠计数——
     *  只给计数不指名，玩家无从知道哪条为什么没生成） */
    private static void appendSkipDetails(ServerPlayer player,
                                          List<String> namesExisting, List<String> namesCacheSkip,
                                          List<String> namesNoBlank, List<String> namesNoCompat,
                                          List<String> namesInvalid) {
        appendDetail(player, "message.ae2intelligence.dest.existing", namesExisting, ChatFormatting.GRAY);
        appendDetail(player, "message.ae2intelligence.dest.cache_skip", namesCacheSkip, ChatFormatting.YELLOW);
        appendDetail(player, "message.ae2intelligence.dest.no_blank", namesNoBlank, ChatFormatting.YELLOW);
        appendDetail(player, "message.ae2intelligence.dest.no_compat", namesNoCompat, ChatFormatting.YELLOW);
        appendDetail(player, "message.ae2intelligence.dest.invalid", namesInvalid, ChatFormatting.RED);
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
        var inputs = RecipeSource.mergedInputs(def.inputs(), def.fluidInputs(), def.chemicalInputs());
        return PatternDetailsHelper.encodeProcessingPattern(inputs, List.of(output));
    }

    /** 编码一条：合成配方 → 合成样板；其余（原版机器配方/收割配方）→ 处理样板；失败返回 EMPTY */
    @Nullable
    private static ItemStack encode(TreeTerminalSession session, Level level,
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
            var inputs = RecipeSource.mergedInputs(
                    RecipeSource.representativeItems(holder.value().getIngredients()), List.of(), List.of());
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
        var ext = RecipeSource.findExternal(session.externalRecipes(), entry.recipeId());
        if (ext == null) {
            return ItemStack.EMPTY;
        }
        var inputs = RecipeSource.mergedInputs(ext.inputs(), ext.fluidInputs(), ext.chemicalInputs());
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

    // ---------- 投放 ----------

    /** 合成样板投放：贴装配室（ICraftingMachine）的供应器 → 样板缓存器 → 玩家背包 */
    private static String placeCrafting(Level level, List<Provider> providers,
                                        ItemStack pattern, ServerPlayer player,
                                        List<io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity> caches) {
        String where = tryPlaceCrafting(level, providers, pattern);
        return where != null ? where : placeIntoCache(pattern, player, caches);
    }

    /** 处理样板投放：贴着机器清单内任一机器的供应器（按清单序——选中/首选机器优先）→
     *  样板缓存器 → 玩家背包。2026-10-18 用户定稿"没有首选机器时应自动放入列表里其它
     *  机器的供应器"——单提示匹配在网络里没有那台机器时会把样板错落缓存 */
    private static String placeProcessing(Level level, List<Provider> providers, ItemStack pattern,
                                          List<String> machineItemIds, ServerPlayer player,
                                          List<io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity> caches) {
        String where = tryPlaceProcessing(level, providers, pattern, machineItemIds);
        return where != null ? where : placeIntoCache(pattern, player, caches);
    }

    /** 网络上的样板缓存器（按坐标稳定排序——多台时投放/代开的目标顺序确定）；
     *  owner=方块实体自身进机器表精确类索引（GridHelper/Grid 源码实证） */
    static List<io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity> cacheMachines(IGrid grid) {
        var out = new java.util.ArrayList<io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity>();
        for (var node : grid.getMachineNodes(io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity.class)) {
            if (node.getOwner() instanceof io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity be) {
                out.add(be);
            }
        }
        out.sort(java.util.Comparator.comparing(
                io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity::getBlockPos));
        return out;
    }

    /** 网络上第一台样板缓存器（管理终端缓存按钮代开用；无 = null） */
    @Nullable
    public static io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity firstCacheMachine(@Nullable IGrid grid) {
        if (grid == null) {
            return null;
        }
        var machines = cacheMachines(grid);
        return machines.isEmpty() ? null : machines.get(0);
    }

    /** 缓存条目定位（判重索引的值形态：哪台缓存器的哪个槽） */
    private record CacheRef(io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity be, int slot) {
    }

    /** 样板缓存器兜底（槽满/无匹配供应器）：满页自动<b>扩一页</b>（无上限）；
     *  缓存器是唯一兜底位——网络无缓存器时整批已在门槛拒绝，NEVER 落背包
     *  （2026-10-19 用户定稿；2026-10-13 缓存实体化） */
    private static String placeIntoCache(ItemStack pattern, ServerPlayer player,
                                         List<io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity> caches) {
        // 样板不可堆叠：按坐标序找第一台有空槽的缓存器直插
        for (var cache : caches) {
            var handler = cache.handler();
            for (int i = 0; i < handler.getSlots(); i++) {
                if (handler.getStackInSlot(i).isEmpty()) {
                    handler.setStackInSlot(i, pattern.copy());
                    return "cache";
                }
            }
        }
        // 全部满页：首台扩一页插新页首格（满页自动扩一页无上限；缓存器门槛已保证
        // 网络至少一台——NEVER 落背包,2026-10-19 用户定稿）
        var first = caches.get(0);
        int slot = first.handler().getSlots();
        first.growByPage();
        first.handler().setStackInSlot(slot, pattern.copy());
        return "cache";
    }

    /** 合成样板投放（无兜底）：贴 ICraftingMachine（装配室等）的供应器，或<b>自带
     *  合成执行能力的样板容器</b>（2026-10-20 用户实锤"工程电路板合成样板被放进缓存器——
     *  装配矩阵样板核心没被识别"：ExtendedAE 装配矩阵的样板核心是"供应器+执行器"
     *  融合体，自身直接实现 ICraftingProvider，合成样板放进去即驱动合成核心，不需要
     *  邻接装配室）；null = 无处可放（新生成与缓存取用共用；缓存取用失败留在缓存）。
     *  NEVER 投放分子装配室自带样板槽（2026-10-18 定稿）：装配室不是 ICraftingProvider，
     *  槽内样板网络不可见（不绿点、判重不命中）；且 acceptsPlans()=槽空——槽里一旦有样板，
     *  相邻供应器就再也推不了合成工单给它，装配室被锁成手动/漏斗喂料的独立合成位 */
    @Nullable
    private static String tryPlaceCrafting(Level level, List<Provider> providers, ItemStack pattern) {
        for (var provider : providers) {
            if ((provider.facesCraftingMachine(level) || provider.selfCrafting())
                    && insertIntoProvider(provider.container(), pattern)) {
                return "provider";
            }
        }
        return null;
    }

    /** 处理样板投放（无兜底）：贴着机器清单内任一机器的供应器（清单序 = 选中/首选优先，
     *  前面的机器没有对应供应器时自动落到后面机器的——同一条配方这些机器都能执行）；
     *  null = 无处可放（缓存取用失败留在缓存） */
    @Nullable
    private static String tryPlaceProcessing(Level level, List<Provider> providers, ItemStack pattern,
                                             List<String> machineItemIds) {
        for (String machineItemId : machineItemIds) {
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

        /** 自带合成执行能力（装配矩阵样板核心这类融合体）：PatternContainer 且自身直接
         *  实现 ICraftingProvider 且不经 AE2 供应器逻辑（PatternProviderLogicHost——
         *  AE2 原版/扩展供应器都走它，普通供应器自身不挂 ICraftingProvider，判据互斥）。
         *  插入失败（容量满/过滤器拒收）自然落到下一台/缓存，无需特判 */
        boolean selfCrafting() {
            return this.container() instanceof appeng.api.networking.crafting.ICraftingProvider
                    && !(this.container() instanceof appeng.helpers.patternprovider.PatternProviderLogicHost);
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

    /**
     * 现有空白样板总数（整批拒绝预检用）：ME 网络存储可提取量（模拟，与 {@link #consumeBlank}
     * 同源同身份）+ 玩家背包持有量（主背包+副手，与消耗兜底同口径）
     */
    private static long countBlanks(ServerPlayer player, @Nullable IGrid grid) {
        var blank = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(BLANK_PATTERN_ID)));
        long available = 0;
        if (grid != null) {
            available += grid.getStorageService().getInventory().extract(
                    appeng.api.stacks.AEItemKey.of(blank), Integer.MAX_VALUE,
                    appeng.api.config.Actionable.SIMULATE, new appeng.me.helpers.PlayerSource(player));
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            var stack = player.getInventory().getItem(i);
            if (stack.is(blank.getItem())) {
                available += stack.getCount();
            }
        }
        return available;
    }
}

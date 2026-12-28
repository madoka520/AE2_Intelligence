package io.github.madoka520.ae2intelligence.client.gui.browser;

import io.github.madoka520.ae2intelligence.core.ModLog;
import io.github.madoka520.ae2intelligence.crafting.records.ExternalRecipeDef;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;
import io.github.madoka520.ae2intelligence.crafting.TreeData;
import io.github.madoka520.ae2intelligence.network.records.TerminalAnchor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;


import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import io.github.madoka520.ae2intelligence.network.records.ExternalRecipes;
import io.github.madoka520.ae2intelligence.network.records.ChemicalRecipes;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;
/**
 * 收割编排（查看器无关）：树到达后按需收割——树上出现"无配方/无材料"节点时，
 * 从当前查看器（{@link RecipeBrowsers}，EMI/JEI）收割任意模组机器配方发给服务端重解析。
 * <p>
 * 收割在客户端做<b>不动点闭包</b>（替代历史逐轮级联）：查看器的产出索引本地全量可用，
 * 从树的未解析集合出发——收割 → 从收割结果发现新材料（配方输入物品 / 化学品输入）→
 * 继续收割 → 直到没有新内容或预算封顶。全程零网络往返，最后一次性发送，
 * 服务端一轮合并重发即收敛。<b>没有"轮次"概念</b>：逐轮级联每轮只向下暴露 2 层
 * （要等服务器重发树才"看见"下一层），轮次上限会把深树掐死在半路（铜链深 15 层
 * 卡在第 4 棵树），且轮数按根物品记账会被玩家的选择/截断交互烧光——整个机制已删。
 * <p>
 * 未解析判定必须看子行的结构，不能只看本行字段（历史教训：物品行自身永远不带摘要，
 * 曾把所有已解析物品都误判进收割名单，收割全覆盖后每条配方都被收割出重复候选，机器行双份）。
 */
public final class TreeHarvest {

    /**
     * 闭包预算（防枢纽物品把半个索引拉进来）：外部配方条数上限（ExternalRecipes
     * 载荷列表上限 256，留余量）、材料配方条数上限、物品数上限、单批收割物品数。
     * 预算<b>逐条</b>检查——一批收割可能带回几十条配方（一个化学品由多台机器生产），
     * 只在批次间检查会瞬间冲破载荷上限，编码失败直接踢连接（123>64 的实锤案例）。
     * 物品预算 200：种子是全树物品节点（见 {@link #collectUnresolved}），深树靠
     * 已知集合跨多次树更新渐进覆盖（预算截断的物品下次树到达继续）。
     */
    private static final int DEF_BUDGET = 240;
    private static final int ITEM_BUDGET = 200;
    private static final int CHEM_DEF_BUDGET = 200;
    private static final int BATCH = 16;

    /**
     * 本客户端会话<b>已收割发送</b>的物品（跨树更新去重）：种子扩成全树物品后，
     * 不去重会让每次点选/截断交互都整树重发一遍收割载荷（服务端虽会全量去重不重发，
     * 上行流量白烧）。物品在批次出队时标记；配方数据更新（RecipesUpdatedEvent）清空重收。
     */
    private static final Set<Item> KNOWN_ITEMS = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());

    /** 配方数据更新（进世界 / /reload）后清空已知集合：内容可能已变，全部重收 */
    public static void clearKnownItems() {
        KNOWN_ITEMS.clear();
    }

    /**
     * 单包字节上限（C2S custom_payload 协议硬限 32767，与 TreeDataPayload.send 同思路留余量）。
     * 发送前用暂存缓冲<b>实测</b>每条定义的编码字节数，按"条数上限 + 字节上限"双重约束分块
     */
    private static final int MAX_PACKET_BYTES = 30000;
    private static final int CHEM_PACKET_COUNT = 60;
    private static final int DEF_PACKET_COUNT = 240;

    /** 工具类只放静态成员，禁止实例化 */
    private TreeHarvest() {
    }

    /**
     * 树数据到达后调用：按未解析集合做客户端闭包收割，一次性发给服务端重解析（见类注释）。
     *
     * @return 是否派发了收割（true = 含新内容时服务端会合并并重发一次树；
     *         内容全部已知时服务端不重发，调用方的级联标记自然熄灭）
     */
    public static boolean harvestAndSend(TerminalAnchor anchor, List<TreeData.Row> rows,
                                         java.util.Map<String, String> recipeSelections) {
        if (!RecipeBrowsers.available()) {
            return false;
        }
        // 种子：全树物品节点（全覆盖收割）+ 未展开的材料叶子（化学品上溯）
        var seedItems = new LinkedHashSet<Item>();
        var seedChemicals = new LinkedHashSet<String>();
        collectUnresolved(rows, seedItems, seedChemicals);
        // 已知集合过滤：本会话已收割发送过的物品不再重发（服务端稳定键也会去重，这里省上行流量）
        seedItems.removeAll(KNOWN_ITEMS);
        if (seedItems.isEmpty() && seedChemicals.isEmpty()) {
            return false;
        }
        // 闭包循环：收割一批 → 新暴露的输入物品/化学品键入队 → 直到队列空或预算封顶。
        // visited 保证每个物品/化学品整个闭包内只收割一次，循环必然终止
        var defs = new java.util.ArrayList<ExternalRecipeDef>();
        var chemicalDefs = new java.util.ArrayList<MaterialRecipeDef>();
        // 材料配方的按化学品分布（诊断用：判断单化学品配方数偏高是"真有多台机器"
        // 还是"同配方跨分类重复"——后者即机器行重复工作台的同一根因）
        var chemDefCounts = new java.util.LinkedHashMap<String, Integer>();
        var visitedItems = new LinkedHashSet<Item>();
        var visitedChemicals = new LinkedHashSet<String>();
        var itemQueue = new ArrayDeque<Item>(seedItems);
        var chemQueue = new ArrayDeque<String>(seedChemicals);
        while (true) {
            boolean progressed = false;
            if (!itemQueue.isEmpty() && defs.size() < DEF_BUDGET && visitedItems.size() < ITEM_BUDGET) {
                var batch = new LinkedHashSet<Item>();
                while (!itemQueue.isEmpty() && batch.size() < BATCH) {
                    batch.add(itemQueue.poll());
                }
                visitedItems.addAll(batch);
                KNOWN_ITEMS.addAll(batch);   // 出队即标记：预算截断时未出队的物品下次树到达继续
                for (var def : RecipeBrowsers.harvest(batch)) {
                    if (defs.size() >= DEF_BUDGET) {
                        break;
                    }
                    defs.add(def);
                    for (ItemStack input : def.inputs()) {
                        enqueueItem(itemQueue, visitedItems, input.getItem());
                    }
                    // 机器配方的化学品输入会挂成树上的化学品叶子（可上溯）——直接并入闭包，
                    // 省掉"等下一棵树发现叶子再收割"的一整轮往返
                    for (String chem : def.chemicalInputs()) {
                        enqueueChemical(chemQueue, visitedChemicals, chemKeyOf(chem));
                    }
                }
                progressed = true;
            }
            if (!chemQueue.isEmpty() && chemicalDefs.size() < CHEM_DEF_BUDGET) {
                var batch = new LinkedHashSet<String>();
                while (!chemQueue.isEmpty() && batch.size() < BATCH) {
                    batch.add(chemQueue.poll());
                }
                visitedChemicals.addAll(batch);
                for (var def : RecipeBrowsers.get().harvestChemicals(batch)) {
                    if (chemicalDefs.size() >= CHEM_DEF_BUDGET) {
                        break;
                    }
                    chemicalDefs.add(def);
                    chemDefCounts.merge(def.chemicalKey(), 1, Integer::sum);
                    for (ItemStack input : def.inputs()) {
                        enqueueItem(itemQueue, visitedItems, input.getItem());
                    }
                    for (String chem : def.chemicalInputs()) {
                        enqueueChemical(chemQueue, visitedChemicals, chemKeyOf(chem));
                    }
                    // 流体输入同样并入闭包（2026-10-25 用户实锤"盐水上没看到处理机器"的一半根因：
                    // 锂的蒸发配方收割到后，其输入盐水被漏在队外——材料配方的输入只入了化学品，
                    // 流体没人管，得等下一棵树把盐水当叶子再发现，慢一整轮且依赖树上挂出叶子）
                    for (String fluid : def.fluidInputs()) {
                        enqueueChemical(chemQueue, visitedChemicals, fluidKeyOf(fluid));
                    }
                }
                progressed = true;
            }
            if (!progressed) {
                break;
            }
        }
        boolean sent = false;
        if (!defs.isEmpty()) {
            for (var chunk : chunkByBytes(defs, ExternalRecipeDef.CODEC, DEF_PACKET_COUNT)) {
                PacketDistributor.sendToServer(new ExternalRecipes(anchor, chunk));
            }
            sent = true;
        }
        if (!chemicalDefs.isEmpty()) {
            for (var chunk : chunkByBytes(chemicalDefs, MaterialRecipeDef.CODEC, CHEM_PACKET_COUNT)) {
                PacketDistributor.sendToServer(new ChemicalRecipes(anchor, chunk));
            }
            sent = true;
        }
        if (sent) {
            var distribution = new java.util.ArrayList<String>();
            chemDefCounts.entrySet().stream()
                    .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                    .forEach(e -> distribution.add(e.getKey() + "×" + e.getValue()));
            ModLog.LOGGER.debug(
                    "[收割] 闭包完成: 外部配方 {} 条 / 材料配方 {} 条（覆盖物品 {} / 化学品 {}；分布: {}）",
                    defs.size(), chemicalDefs.size(), visitedItems.size(), visitedChemicals.size(),
                    String.join(", ", distribution));
        }
        return sent;
    }

    /**
     * 按"实际编码字节数 + 条数上限"分块：C2S custom_payload 有 32767 字节协议硬限，
     * 载荷列表另有条数上限，双重约束都必须满足。逐条用暂存缓冲<b>实测</b>编码字节数
     * （按字段估字节数不可靠，ItemStack 组件差异大）。多块时服务端逐块合并、逐块重发树，
     * 客户端每棵到达的树闭包种子趋于空，自然收敛。
     */
    private static <T> List<List<T>> chunkByBytes(List<T> defs,
                                                  net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, T> codec,
                                                  int countCap) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        var scratch = new net.minecraft.network.RegistryFriendlyByteBuf(
                io.netty.buffer.Unpooled.buffer(),
                level == null ? net.minecraft.core.RegistryAccess.EMPTY : level.registryAccess(),
                net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE);
        var chunks = new java.util.ArrayList<List<T>>();
        var current = new java.util.ArrayList<T>();
        int currentBytes = 0;
        try {
            for (T def : defs) {
                scratch.clear();
                codec.encode(scratch, def);
                int size = scratch.writerIndex();
                if (!current.isEmpty()
                        && (current.size() >= countCap || currentBytes + size > MAX_PACKET_BYTES)) {
                    chunks.add(current);
                    current = new java.util.ArrayList<>();
                    currentBytes = 0;
                }
                current.add(def);
                currentBytes += size;
            }
        } finally {
            scratch.release();
        }
        if (!current.isEmpty()) {
            chunks.add(current);
        }
        return chunks;
    }

    /** 物品入队（闭包内去重 + 预算封顶；物品未注册过忽略） */
    private static void enqueueItem(ArrayDeque<Item> queue, Set<Item> visited, Item item) {
        if (item == null || item == net.minecraft.world.item.Items.AIR
                || visited.contains(item) || queue.contains(item)
                || queue.size() + visited.size() >= ITEM_BUDGET) {
            return;
        }
        queue.add(item);
    }

    /** 化学品键入队（同上；键为空忽略） */
    private static void enqueueChemical(ArrayDeque<String> queue, Set<String> visited, String key) {
        if (key == null || key.isBlank() || visited.contains(key) || queue.contains(key)) {
            return;
        }
        queue.add(key);
    }

    /** 收割格式的化学品输入 "数量|键" → 键（与 {@code RecipeSource.parseMaterials} 同格式） */
    private static String chemKeyOf(String formatted) {
        int bar = formatted.indexOf('|');
        return bar >= 0 ? formatted.substring(bar + 1) : formatted;
    }

    /** 流体输入格式 "流体id 毫桶数"（空格分隔）→ 裸流体 id（化学品的 '|' 分隔与之不同） */
    private static String fluidKeyOf(String formatted) {
        int space = formatted.indexOf(' ');
        return space >= 0 ? formatted.substring(0, space) : formatted;
    }

    /**
     * 收集未解析物品/化学品（判定必须看子行的结构，不能只看本行字段）：
     * 1) 原料叶子：无配方、无任何子行（截断/环/黑名单/多配方 hub 除外——hub 有配方节点子行）；
     * 2) 配方已定但提不出材料：配方/方式子行的材料摘要为空
     *    （化学品配方行 ae2intelligence:chem/… 除外——其输入是流体/化学品叶子不进物品摘要，
     *    且父行是材料节点，深度回溯会收割到无关物品）；
     * 3) 仅以合成配方解析的物品：机器配方（粉碎机/熔炼…）在查看器里存在但原版索引
     *    提不出材料被丢弃，合成配方有材料又让上面的收割判定不触发——主动收割，
     *    机器行与合成分支并列进树。
     */
    /**
     * 收集收割种子：<b>物品侧全覆盖</b>——树上每个物品节点（stack 非空的行）都进种子。
     * 历史"三形态"判定（无配方叶子/方法行空材料/crafting-only）只覆盖未解析物品，
     * <b>已由原版机器配方解析的物品永远不触发收割</b>——EMI 里的替代机器进不来
     * （实锤：AE2 印刷电路板有压印配方所以"已解析"，ExtendedAE 电路切片器的配方
     * 收割不到，机器行里找不到切片器）。全覆盖后重复内容由服务端稳定键 +
     * candidates() 同材料去重挡住（机器行不会双份），客户端已知集合防重发。
     * 化学品侧维持原判定：只有未展开的材料叶子（无机器行子行）才上溯收割。
     */
    private static void collectUnresolved(List<TreeData.Row> rows, Set<Item> unresolved,
                                          Set<String> unresolvedChemicals) {
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (!row.label().isEmpty()) {
                // 材料行（label=键 是展示层门控）：没有机器行子行 = 还没上溯展开，
                // 收割它的生产配方（溶解室/洗矿机…），下一轮树会展开成完整材料链。
                // 是否有可上溯的配方源由键空间描述符声明（化学品 true，流体暂无）
                if (!row.material().isEmpty()) {
                    var spec = io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.parse(row.material());
                    if (spec != null && MaterialKinds
                            .of(spec.kind()).harvestUpstream()) {
                        var next = i + 1 < rows.size() ? rows.get(i + 1) : null;
                        boolean hasMethodChild = next != null && next.depth() == row.depth() + 1
                                && !next.label().isEmpty();
                        // 函数引用节点（fn="r"）不算未展开：同类型材料在定义框处已上溯
                        if (!hasMethodChild && row.fn().isEmpty()) {
                            unresolvedChemicals.add(spec.id());
                        }
                    }
                }
                // 方法行（label="机器"）不再单独判定：其父物品必然是物品行，
                // 已被物品侧全覆盖收进种子（原形态2 的"空材料→收割父物品"并入）
                continue;
            }
            // 物品节点：stack 非空 = 物品行（机器行/文字行 stack 为空自然跳过）。
            // 截断/环/黑名单/引用行也一并收割——内容先暂存，状态放开时即刻可用。
            // 未加载节点（S-58，fn="f"）不收：它的子树没算，收割它的配方等于把懒加载
            // 省下的那部分索引又整个拉回来（用户加载它之后，新树里它已是普通节点，自然进种子）
            if (!row.stack().isEmpty() && !"f".equals(row.fn())) {
                unresolved.add(row.stack().getItem());
            }
        }
    }
}

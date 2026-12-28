package io.github.madoka520.ae2intelligence.parts;

import appeng.api.networking.IGrid;
import appeng.helpers.patternprovider.PatternContainer;
import io.github.madoka520.ae2intelligence.core.ModLog;
import io.github.madoka520.ae2intelligence.crafting.PatternTypeInference;
import io.github.madoka520.ae2intelligence.network.records.TerminalAnchor;
import io.github.madoka520.ae2intelligence.network.records.PatternDef;
import io.github.madoka520.ae2intelligence.network.records.PatternGraph;
import io.github.madoka520.ae2intelligence.network.records.PatternLink;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 样板关系图的纯逻辑层（2026-12-07 无线自持改造从管理部件类抽出）：网络样板扫描/
 * 定位匹配/签名/分块推送——只吃 {@link IGrid}，部件与无线会话两个实现共享一份。
 */
public final class PatternGraphs {

    /** 样板数上限（超限截断并告警） */
    private static final int MAX_PATTERNS = 2000;
    /** 单包样板数上限 */
    private static final int PATTERNS_PER_PACKET = 128;
    /** 连线数上限（随末块发送，超限截断） */
    private static final int MAX_LINKS = 2000;

    /** 工具类只放静态成员，禁止实例化 */
    private PatternGraphs() {
    }

    /** 扫描命中的一条样板定位：所在供应器容器 + 槽位 + 样板堆拷贝
     *  （双击编辑载入 / 单击取出都经它反取真实样板） */
    public record PatternRef(PatternContainer container, int slot, ItemStack stack) {
    }

    /** 一次网络扫描的结果：样板清单（含对齐的样板定位）+ 同类型连线 + 诊断计数 */
    public record PatternScan(List<PatternDef> defs, List<PatternRef> refs, List<PatternLink> links,
                              int containers, int visible, int slots, int decoded, int failed) {
    }

    /** 扫描中一条样板的中间形态（含物品对象集合，判型用；stack = 供应器里那条样板的拷贝） */
    private record Collected(String typeId, String recipeId, String outputItemId, int outputAmount,
                             PatternContainer container, int slot, ItemStack stack,
                             LinkedHashSet<String> inputIds) {
    }

    /** 清单签名（轮询比对用：内容未变不重发） */
    public static long signatureOf(PatternScan scan) {
        return 31L * scan.defs().hashCode() + scan.links().hashCode();
    }

    /** 匹配点击目标的真实样板定位：下标命中且内容一致优先（扫描输出稳定排序，双端一致）；
     *  失配（两次轮询间清单变了）回退按内容匹配——内容相同的多条样板取出其一即可，
     *  匹配不到返回 null */
    @Nullable
    public static PatternRef matchPatternRef(PatternScan scan, PatternDef target, int index) {
        if (index >= 0 && index < scan.defs().size() && scan.defs().get(index).equals(target)) {
            return scan.refs().get(index);
        }
        for (int i = 0; i < scan.defs().size(); i++) {
            if (scan.defs().get(i).equals(target)) {
                return scan.refs().get(i);
            }
        }
        return null;
    }

    /** 把一次扫描结果按锚分块推送（超限截断；links 只随末块） */
    public static void sendChunks(ServerPlayer player, TerminalAnchor anchor, PatternScan scan) {
        if (scan.defs().isEmpty()) {
            PacketDistributor.sendToPlayer(player, new PatternGraph(
                    anchor, true, 0, List.of(), List.of()));
            return;
        }
        var links = scan.links().size() > MAX_LINKS ? scan.links().subList(0, MAX_LINKS) : scan.links();
        for (int from = 0; from < scan.defs().size(); from += PATTERNS_PER_PACKET) {
            var chunk = scan.defs().subList(from, Math.min(scan.defs().size(), from + PATTERNS_PER_PACKET));
            boolean last = from + PATTERNS_PER_PACKET >= scan.defs().size();
            PacketDistributor.sendToPlayer(player, new PatternGraph(
                    anchor, last, from, new ArrayList<>(chunk), last ? new ArrayList<>(links) : List.of()));
        }
    }

    /**
     * 枚举网格全部样板容器（与原版样板访问终端同口径：可见性过滤），解码每条样板 →
     * 判型 + 产物 + 输入物品清单。按 类型/产物 排序稳定输出（签名与连线下标都依赖稳定序），
     * 再按"同类型内 from 的产物 ∈ to 的输入"生成连线。
     */
    public static PatternScan scanPatterns(@Nullable IGrid grid, Level level) {
        var collected = new ArrayList<Collected>();
        int containers = 0;
        int visible = 0;
        int slots = 0;
        int decoded = 0;
        int failed = 0;
        if (grid != null) {
            for (Class<?> machineClass : grid.getMachineClasses()) {
                if (!PatternContainer.class.isAssignableFrom(machineClass)) {
                    continue;
                }
                for (var machine : grid.getMachines(machineClass)) {
                    if (!(machine instanceof PatternContainer container)) {
                        continue;
                    }
                    containers++;
                    if (!container.isVisibleInTerminal()) {
                        continue;
                    }
                    visible++;
                    var inv = container.getTerminalPatternInventory();
                    for (int slot = 0; slot < inv.size(); slot++) {
                        slots++;
                        ItemStack stack = inv.getStackInSlot(slot);
                        if (stack.isEmpty()) {
                            continue;
                        }
                        var details = appeng.api.crafting.PatternDetailsHelper.decodePattern(stack, level);
                        var output = details == null ? null : details.getPrimaryOutput();
                        if (output == null || output.amount() <= 0
                                || !(output.what() instanceof appeng.api.stacks.AEItemKey outKey)) {
                            failed++;
                            continue;
                        }
                        // 输入：物品输入去重清单（possibleInputs 首个物品；流体/化学品不进物品图）
                        var inputItems = new LinkedHashSet<Item>();
                        var inputIds = new LinkedHashSet<String>();
                        for (var input : details.getInputs()) {
                            var possible = input.getPossibleInputs();
                            if (possible.length == 0 || !(possible[0].what() instanceof appeng.api.stacks.AEItemKey inKey)) {
                                continue;
                            }
                            if (inputItems.add(inKey.getItem())) {
                                inputIds.add(BuiltInRegistries.ITEM.getKey(inKey.getItem()).toString());
                            }
                        }
                        // 类型：合成系样板按样板类直接判型；处理样板按 产物+输入集合 反查配方索引
                        String typeId;
                        String recipeId = "";
                        // 合成系样板按样板类直接判型（Java 21 模式 switch——原 instanceof
                        // 链）；处理样板按 产物+输入集合 反查配方索引；null 选择器并入
                        // 反查分支（原 instanceof 链天然 null 安全，switch 需 case null）
                        switch (details) {
                            case appeng.crafting.pattern.AECraftingPattern crafting ->
                                    typeId = "minecraft:crafting";
                            case appeng.crafting.pattern.AESmithingTablePattern smithing ->
                                    typeId = "minecraft:smithing";
                            case appeng.crafting.pattern.AEStonecuttingPattern stonecutting ->
                                    typeId = "minecraft:stonecutting";
                            case null, default -> {
                                var match = PatternTypeInference.infer(level, outKey.getItem(), inputItems);
                                if (match != null) {
                                    typeId = match.typeId();
                                    recipeId = match.recipeId() == null ? "" : match.recipeId();
                                } else {
                                    typeId = "ae2intelligence:custom";
                                }
                            }
                        }
                        collected.add(new Collected(typeId, recipeId,
                                BuiltInRegistries.ITEM.getKey(outKey.getItem()).toString(),
                                (int) Math.min(Integer.MAX_VALUE, output.amount()),
                                container, slot, stack.copy(), inputIds));
                        decoded++;
                    }
                }
            }
        }
        if (collected.size() > MAX_PATTERNS) {
            ModLog.LOGGER.warn(
                    "[样板管理] 样板数超过上限 {}，截断", MAX_PATTERNS);
            collected = new ArrayList<>(collected.subList(0, MAX_PATTERNS));
        }
        collected.sort(Comparator.comparing(Collected::outputItemId).thenComparing(Collected::typeId));
        var defs = new ArrayList<PatternDef>(collected.size());
        var refs = new ArrayList<PatternRef>(collected.size());
        for (var c : collected) {
            defs.add(new PatternDef(c.typeId(), c.recipeId(), c.outputItemId(),
                    c.outputAmount(), List.copyOf(c.inputIds())));
            refs.add(new PatternRef(c.container(), c.slot(), c.stack()));
        }
        // 连线：同模组（产物物品命名空间）内 feeder 的产物是 consumer 的输入 →
        // consumer 在上、feeder 在下（"产物在上、材料在下"，与合成树同构）。
        // 命名空间预计算一份，不在 O(n²) 循环里逐对重复解析
        var mods = new String[collected.size()];
        for (int i = 0; i < collected.size(); i++) {
            mods[i] = namespaceOf(collected.get(i).outputItemId());
        }
        var links = new ArrayList<PatternLink>();
        for (int consumer = 0; consumer < collected.size(); consumer++) {
            for (int feeder = 0; feeder < collected.size(); feeder++) {
                if (consumer == feeder) {
                    continue;
                }
                if (mods[consumer].equals(mods[feeder])
                        && collected.get(consumer).inputIds().contains(collected.get(feeder).outputItemId())) {
                    links.add(new PatternLink(consumer, feeder));
                }
            }
        }
        return new PatternScan(defs, refs, links, containers, visible, slots, decoded, failed);
    }

    /** 物品 id → 命名空间（模组 id）；解析失败回 unknown */
    public static String namespaceOf(String itemId) {
        var loc = ResourceLocation.tryParse(itemId);
        return loc != null ? loc.getNamespace() : "unknown";
    }
}

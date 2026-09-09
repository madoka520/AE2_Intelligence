package io.github.madoka520.ae2intelligence.crafting;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 树数据的行编解码器：服务端（{@code PartSmartPatternEncodingTerminal.serializeTree}）编码、
 * 客户端（{@code SmartTreeScreen.onTreeData}）解码共用这一份格式定义，
 * 避免列布局知识散落两端（加列时只改这里）。
 * <p>
 * 行格式（16 列，分号分隔）：
 * {@code depth;item;branchRecipe;recipeId;truncated;cycle;inputsSummary;blacklisted;amount;processing;patternCovered;patternCollapsed;label;machines;material;fn}
 * 其中 recipeId 为 "-" 表示空；label 非空 = 配方/方式节点或材料叶子（门控标记）；
 * machines 为 "配方id@类型uid@兜底图标id" 引用的逗号列表；
 * material 非空 = 非物品材料叶子（"键空间:id 数量"，见 {@link MaterialSpec}——
 * 流体/化学品/未来键空间统一表示；截断键 = id，与物品截断同一记忆集合）；
 * fn = 函数折叠标记（S-42："r" 引用节点 / "d" 定义框 / "-" 无）。
 * 头部行：{@code #bl;itemId}（物品黑名单）、{@code #mbl;machineKey}（机器黑名单，TREE_SPEC S-20）、
 * {@code #sel;itemId;recipeId;machine}（生效的配方选择 + 机器选择，machine "-" = 未选）。
 */
public final class TreeData {

    /** 工具类只放静态成员，禁止实例化 */
    private TreeData() {
    }

    /** 一行 = 一个节点（客户端展示用的全部字段） */
    public record Row(int depth, ItemStack stack, @Nullable ResourceLocation branchRecipe,
                      @Nullable ResourceLocation recipeId, boolean truncated, boolean cycle,
                      String inputsSummary, boolean blacklisted, int amount,
                      boolean processing, boolean patternCovered, boolean patternCollapsed,
                      String label, List<String> machines, String material, String fn) {
    }

    /** 整棵树的解析结果：节点行 + 物品黑名单 + 机器黑名单 + 生效配方选择 + 机器选择 */
    public record Parsed(List<Row> rows, List<String> blacklist, List<String> machineBlacklist,
                         Map<String, String> selections, Map<String, String> machines) {
    }

    /**
     * 样板管理终端森林的一个分区：模组标题 + 一棵样板目标合成树（及其函数定义组）。
     * 树的解析逻辑与编码终端完全一致（同一 resolver/记忆/收割暂存），仅顶层多了分区头。
     */
    public record ForestGroup(String title, RecipeTreeResolver.Node tree,
                              List<RecipeTreeResolver.Node> definitions) {
        /** 分区头节点（label 行：客户端按文字节点渲染模组名） */
        RecipeTreeResolver.Node header() {
            return new RecipeTreeResolver.Node(ItemStack.EMPTY, null, null, 1,
                    false, false, false, false, false, false, title, "");
        }
    }

    /** 样板图节点工厂（样板管理终端）：带样板标记的绿色节点；cycle=true 为环叶子 */
    public static RecipeTreeResolver.Node patternNode(net.minecraft.world.item.Item item, boolean cycle) {
        return new RecipeTreeResolver.Node(new ItemStack(item), null, null, 1,
                false, false, cycle, false, true, false, "", "");
    }

    /**
     * 森林编码（样板管理终端）：每个分区 = 模组头行（depth 0，label=模组名）+
     * 该分区合成树（depth 1 起，子树自然 +1）+ 函数定义组（同为 depth 1 起的独立根）。
     * 无黑名单/选择头行（只读总览，交互记忆属于编码终端）。
     */
    public static String encodeForest(List<ForestGroup> groups) {
        StringBuilder sb = new StringBuilder();
        for (ForestGroup group : groups) {
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.info(
                    "[样板管理] encodeForest: 分区 {} 根 {} 子数 {} 定义数 {}",
                    group.title(),
                    BuiltInRegistries.ITEM.getKey(group.tree().output.getItem()),
                    group.tree().children.size(), group.definitions().size());
            appendRow(sb, group.header(), 0);
            // 目标树根(1) + 定义组作为根的子树(2, fn="d" 定义框) + 真实子分支(2)——
            // 定义组挂在树内而非平铺独立树：分区顶层只出现"有样板的物品"的树
            //（用户实锤：独立平铺时无样板的材料定义组也占了一棵树）
            emitRow(sb, group.tree(), 1);
            for (RecipeTreeResolver.Node definition : group.definitions()) {
                appendRow(sb, definition, 2);
            }
            for (RecipeTreeResolver.Node child : group.tree().children) {
                appendRow(sb, child, 2);
            }
        }
        return sb.toString();
    }

    /**
     * 服务端编码（无函数定义组）：黑名单/选择头行 + 主树全部行。
     */
    public static String encode(RecipeTreeResolver.Node root,
                                Iterable<Item> blacklist, Iterable<String> machineBlacklist,
                                Map<Item, ResourceLocation> selections,
                                Map<String, ResourceLocation> materialSelections,
                                Map<String, String> machines) {
        return encode(root, List.of(), blacklist, machineBlacklist, selections, materialSelections, machines);
    }

    /**
     * 完整入口：黑名单/选择头行 + 主树全部行 + 独立函数定义组（S-42：定义组也按
     * depth 0 根编码，客户端深度栈自然还原成多根——定义组排在主树之后）。
     */
    public static String encode(RecipeTreeResolver.Node root, List<RecipeTreeResolver.Node> definitions,
                                Iterable<Item> blacklist, Iterable<String> machineBlacklist,
                                Map<Item, ResourceLocation> selections,
                                Map<String, ResourceLocation> materialSelections,
                                Map<String, String> machines) {
        StringBuilder sb = new StringBuilder();
        for (Item item : blacklist) {
            sb.append("#bl;").append(BuiltInRegistries.ITEM.getKey(item)).append('\n');
        }
        for (String key : machineBlacklist) {
            sb.append("#mbl;").append(key).append('\n');
        }
        for (var entry : selections.entrySet()) {
            String itemId = BuiltInRegistries.ITEM.getKey(entry.getKey()).toString();
            sb.append("#sel;").append(itemId)
                    .append(';').append(entry.getValue())
                    .append(';').append(machines.getOrDefault(itemId, "-")).append('\n');
        }
        // 材料选择（化学品 id 等字符串键）：与物品选择同一 #sel 行格式，客户端按键原样还原
        for (var entry : materialSelections.entrySet()) {
            sb.append("#sel;").append(entry.getKey())
                    .append(';').append(entry.getValue())
                    .append(';').append(machines.getOrDefault(entry.getKey(), "-")).append('\n');
        }
        appendRow(sb, root, 0);
        for (RecipeTreeResolver.Node definition : definitions) {
            appendRow(sb, definition, 0);
        }
        return sb.toString();
    }

    /**
     * 深度优先递归编码一个节点及其全部子孙（根的 depth = 0，每层 +1）。
     * 各列的空值统一写 "-"（recipeId 为空、无材料摘要、无机器等），解码端据此还原。
     */
    private static void appendRow(StringBuilder sb, RecipeTreeResolver.Node node, int depth) {
        emitRow(sb, node, depth);
        for (RecipeTreeResolver.Node child : node.children) {
            appendRow(sb, child, depth + 1);
        }
    }

    /** 只编码一个节点自身的行（森林装配需要自定义子序，见 {@link #encodeForest}） */
    private static void emitRow(StringBuilder sb, RecipeTreeResolver.Node node, int depth) {
        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.info(
                "[样板管理] emitRow d{} {}", depth,
                node.label.isEmpty() ? BuiltInRegistries.ITEM.getKey(node.output.getItem()) : node.label);
        sb.append(depth)
                .append(';')
                .append(BuiltInRegistries.ITEM.getKey(node.output.getItem()))
                .append(';')
                .append(node.branchRecipe == null ? "-" : node.branchRecipe)
                .append(';')
                .append(node.recipeId == null ? "-" : node.recipeId)
                .append(';')
                .append(node.truncated ? 1 : 0)
                .append(';')
                .append(node.cycle ? 1 : 0)
                .append(';')
                .append(node.inputsSummary.isEmpty() ? "-" : node.inputsSummary)
                .append(';')
                .append(node.blacklisted ? 1 : 0)
                .append(';')
                .append(node.amount)
                .append(';')
                .append(node.processing ? 1 : 0)
                .append(';')
                .append(node.patternCovered ? 1 : 0)
                .append(';')
                .append(node.patternCollapsed ? 1 : 0)
                .append(';')
                .append(node.label.isEmpty() ? "-" : node.label.replace(';', ',').replace('\n', ' '))
                .append(';')
                .append(node.machines.isEmpty() ? "-" : String.join(",", node.machines))
                .append(';')
                .append(node.material == null ? "-" : node.material.format())
                .append(';')
                .append(node.fn.isEmpty() ? "-" : node.fn)
                .append('\n');
        for (RecipeTreeResolver.Node child : node.children) {
            appendRow(sb, child, depth + 1);
        }
    }

    /** 客户端解码：逐行解析（坏行跳过并告警），列数不足时按旧格式容错 */
    public static Parsed parse(String data) {
        var rows = new ArrayList<Row>();
        var blacklist = new ArrayList<String>();
        var machineBlacklist = new ArrayList<String>();
        var selections = new LinkedHashMap<String, String>();
        var machines = new LinkedHashMap<String, String>();
        for (String line : data.split("\n")) {
            if (line.startsWith("#bl;")) {
                blacklist.add(line.substring(4));
                continue;
            }
            if (line.startsWith("#mbl;")) {
                machineBlacklist.add(line.substring(5));
                continue;
            }
            if (line.startsWith("#sel;")) {
                String[] seg = line.substring(5).split(";");
                if (seg.length >= 2) {
                    selections.put(seg[0], seg[1]);
                    if (seg.length >= 3 && !seg[2].equals("-")) {
                        machines.put(seg[0], seg[2]);
                    }
                }
                continue;
            }
            if (line.isBlank()) {
                continue;
            }
            String[] parts = line.split(";");
            if (parts.length < 8) {
                continue;
            }
            try {
                rows.add(parseRow(parts));
            } catch (Exception e) {
                AE2Intelligence.LOGGER.warn("树数据行解析失败: {}", line, e);
            }
        }
        return new Parsed(rows, blacklist, machineBlacklist, selections, machines);
    }

    /** 单个节点行 → Row（列数不足时按旧格式容错取默认值） */
    private static Row parseRow(String[] parts) {
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(parts[1]));
        ResourceLocation branch = parts[2].equals("-") ? null : ResourceLocation.parse(parts[2]);
        ResourceLocation own = parts[3].equals("-") ? null : ResourceLocation.parse(parts[3]);
        String inputs = parts[6].equals("-") ? "" : parts[6];
        int amount = parts.length >= 9 ? Integer.parseInt(parts[8]) : 1;
        boolean processing = parts.length >= 10 && parts[9].equals("1");
        boolean patternCovered = parts.length >= 11 && parts[10].equals("1");
        boolean patternCollapsed = parts.length >= 12 && parts[11].equals("1");
        String label = parts.length >= 13 && !parts[12].equals("-") ? parts[12] : "";
        var machines = new ArrayList<String>();
        if (parts.length >= 14 && !parts[13].equals("-")) {
            for (String ref : parts[13].split(",")) {
                if (!ref.isBlank()) {
                    machines.add(ref.trim());
                }
            }
        }
        String material = parts.length >= 15 && !parts[14].equals("-") ? parts[14] : "";
        String fn = parts.length >= 16 && !parts[15].equals("-") ? parts[15] : "";
        return new Row(Integer.parseInt(parts[0]), new ItemStack(item), branch, own,
                parts[4].equals("1"), parts[5].equals("1"), inputs, parts[7].equals("1"), amount,
                processing, patternCovered, patternCollapsed, label, machines, material, fn);
    }
}

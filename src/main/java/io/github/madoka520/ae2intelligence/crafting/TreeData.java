package io.github.madoka520.ae2intelligence.crafting;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 树数据的行编解码器：服务端（{@code PartSmartPatternEncodingTerminal.serializeTree}）编码、
 * 客户端（{@code SmartTreeScreen.onTreeData}）解码共用这一份格式定义，
 * 避免列布局知识散落两端（加列时只改这里）。
 * <p>
 * 行格式（15 列，分号分隔）：
 * {@code depth;item;branchRecipe;recipeId;truncated;cycle;bytes;inputsSummary;blacklisted;amount;processing;patternCovered;patternCollapsed;label;machines}
 * 其中 recipeId 为 "-" 表示空；label 非空 = 配方/方式节点或伪材料（「水」）；
 * machines 为 "配方id@类型uid@兜底图标id" 引用的逗号列表。
 * 头部行：{@code #bl;itemId}（黑名单）、{@code #sel;itemId;recipeId}（生效的配方选择）。
 */
public final class TreeData {

    private TreeData() {
    }

    /** 一行 = 一个节点（客户端展示用的全部字段） */
    public record Row(int depth, ItemStack stack, @Nullable ResourceLocation branchRecipe,
                      @Nullable ResourceLocation recipeId, boolean truncated, boolean cycle,
                      int bytes, String inputsSummary, boolean blacklisted, int amount,
                      boolean processing, boolean patternCovered, boolean patternCollapsed,
                      String label, List<String> machines) {
    }

    /** 整棵树的解析结果：节点行 + 黑名单清单 + 生效配方选择 */
    public record Parsed(List<Row> rows, List<String> blacklist, Map<String, String> selections) {
    }

    /** 服务端编码：黑名单/选择头行 + 根子树的全部行 */
    public static String encode(RecipeTreeResolver.Node root, int treeBytes,
                                Iterable<Item> blacklist, Map<Item, ResourceLocation> selections) {
        StringBuilder sb = new StringBuilder();
        for (Item item : blacklist) {
            sb.append("#bl;").append(BuiltInRegistries.ITEM.getKey(item)).append('\n');
        }
        for (var entry : selections.entrySet()) {
            sb.append("#sel;").append(BuiltInRegistries.ITEM.getKey(entry.getKey()))
                    .append(';').append(entry.getValue()).append('\n');
        }
        appendRow(sb, root, 0, treeBytes);
        return sb.toString();
    }

    /** 单行编码；只在根节点（depth=0）序列化总字节，子节点填 0 */
    private static void appendRow(StringBuilder sb, RecipeTreeResolver.Node node, int depth, int treeBytes) {
        int bytes = depth == 0 ? treeBytes : 0;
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
                .append(bytes)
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
                .append('\n');
        for (RecipeTreeResolver.Node child : node.children) {
            appendRow(sb, child, depth + 1, treeBytes);
        }
    }

    /** 客户端解码：逐行解析（坏行跳过并告警），列数不足时按旧格式容错 */
    public static Parsed parse(String data) {
        var rows = new ArrayList<Row>();
        var blacklist = new ArrayList<String>();
        var selections = new java.util.LinkedHashMap<String, String>();
        for (String line : data.split("\n")) {
            if (line.startsWith("#bl;")) {
                blacklist.add(line.substring(4));
                continue;
            }
            if (line.startsWith("#sel;")) {
                String[] seg = line.substring(5).split(";");
                if (seg.length >= 2) {
                    selections.put(seg[0], seg[1]);
                }
                continue;
            }
            if (line.isBlank()) {
                continue;
            }
            try {
                String[] parts = line.split(";");
                if (parts.length < 9) {
                    continue;
                }
                var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(parts[1]));
                ResourceLocation branch = parts[2].equals("-") ? null : ResourceLocation.parse(parts[2]);
                ResourceLocation own = parts[3].equals("-") ? null : ResourceLocation.parse(parts[3]);
                int bytes = Integer.parseInt(parts[6]);
                String inputs = parts[7].equals("-") ? "" : parts[7];
                int amount = parts.length >= 10 ? Integer.parseInt(parts[9]) : 1;
                boolean processing = parts.length >= 11 && parts[10].equals("1");
                boolean patternCovered = parts.length >= 12 && parts[11].equals("1");
                boolean patternCollapsed = parts.length >= 13 && parts[12].equals("1");
                String label = parts.length >= 14 && !parts[13].equals("-") ? parts[13] : "";
                var machines = new ArrayList<String>();
                if (parts.length >= 15 && !parts[14].equals("-")) {
                    for (String ref : parts[14].split(",")) {
                        if (!ref.isBlank()) {
                            machines.add(ref.trim());
                        }
                    }
                }
                rows.add(new Row(Integer.parseInt(parts[0]), new ItemStack(item), branch, own,
                        parts[4].equals("1"), parts[5].equals("1"), bytes, inputs, parts[8].equals("1"), amount,
                        processing, patternCovered, patternCollapsed, label, machines));
            } catch (Exception e) {
                AE2Intelligence.LOGGER.warn("树数据行解析失败: {}", line, e);
            }
        }
        return new Parsed(rows, blacklist, selections);
    }
}

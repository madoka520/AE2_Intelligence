package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.crafting.TreeData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 行 → 展示条目 的组装（从 SmartTreeScreen 抽出）：
 * 深度栈找父行、点选标记、配方节点的 JEI 标题/图标增强、机器槽构建（含服务端兜底图标）。
 */
final class TreeEntries {

    /** 工具类只放静态成员，禁止实例化 */
    private TreeEntries() {
    }

    /** 树行 → 展示条目：找父行（点选标记）、配方节点做 JEI 标题/图标增强、组装机器槽 */
    static List<TreeGraphComponent.Entry> build(List<TreeData.Row> rows,
                                                Map<String, String> recipeSelections) {
        var entries = new ArrayList<TreeGraphComponent.Entry>();
        // 深度栈找父行：行按 DFS 序排列，最近一条 depth-1 的行即父行
        var lastAtDepth = new ArrayList<TreeData.Row>();
        for (var row : rows) {
            while (lastAtDepth.size() > row.depth()) {
                lastAtDepth.remove(lastAtDepth.size() - 1);
            }
            var parent = row.depth() > 0 && lastAtDepth.size() == row.depth()
                    ? lastAtDepth.get(row.depth() - 1) : null;
            String itemId = BuiltInRegistries.ITEM.getKey(row.stack().getItem()).toString();
            // 父为多配方 hub（recipeId 空）时，本节点就是一条可点选的配方分支；
            // 配方节点（label 非空且带机器列表）的父物品始终可点选——点机器图标为父物品选用该机器。
            // 注意「水」这类伪材料虽然 label 非空但没有机器列表，不得给点选标记
            String pickParent = null;
            if (row.branchRecipe() != null && parent != null
                    && !parent.truncated() && !parent.cycle() && !parent.blacklisted()
                    && (parent.recipeId() == null || !row.machines().isEmpty())) {
                pickParent = BuiltInRegistries.ITEM.getKey(parent.stack().getItem()).toString();
            }
            // 配方节点：优先用 JEI 分类的标题（本地化机器名）+ 催化剂图标；
            // 查询失败时沿用服务端随树带来的静态标签
            ItemStack entryStack = row.stack();
            String entryLabel = row.label();
            if (!entryLabel.isEmpty() && row.recipeId() != null) {
                var display = JeiMethodLookup.byRecipe(row.recipeId(), "");
                if (display != null) {
                    entryLabel = display.title();
                    if (display.icon() != null && !display.icon().isEmpty()) {
                        entryStack = display.icon();
                    }
                }
            }
            entries.add(new TreeGraphComponent.Entry(row.depth(), entryStack, row.branchRecipe(), row.recipeId(),
                    row.truncated(), row.cycle(), row.blacklisted(), row.inputsSummary(), row.amount(),
                    pickParent, recipeSelections.containsKey(itemId), row.processing(),
                    row.patternCovered(), row.patternCollapsed(), entryLabel,
                    machineSlots(row, pickParent, recipeSelections)));
            lastAtDepth.add(row);
        }
        return entries;
    }

    /**
     * 机器槽：同材料组合的全部可用机器。图标/名称优先 JEI 分类（催化剂），
     * 查不到时用服务端兜底图标 + 图标物品的本地化名（AE2 无 JEI 插件全靠兜底）；选中态按选择记忆
     */
    private static List<TreeGraphComponent.MachineSlot> machineSlots(TreeData.Row row, @Nullable String pickParent,
                                                                     Map<String, String> recipeSelections) {
        var slots = new ArrayList<TreeGraphComponent.MachineSlot>();
        if (row.label().isEmpty() || row.machines().isEmpty()) {
            return slots;
        }
        String selectedRecipe = pickParent != null ? recipeSelections.get(pickParent) : null;
        // 唯一机器 = 默认选用（树本就按它展开），不需要玩家手动选择
        boolean onlyMachine = row.machines().size() == 1;
        for (String ref : row.machines()) {
            // 机器引用格式 "配方id@类型uid@兜底图标id"（见 RecipeTreeResolver.methodNode）
            String[] seg = ref.split("@", 3);
            var machineId = ResourceLocation.tryParse(seg[0]);
            if (machineId == null) {
                continue;
            }
            String typeUid = seg.length > 1 ? seg[1] : "";
            String iconId = seg.length > 2 ? seg[2] : "";
            var display = JeiMethodLookup.byRecipe(machineId, typeUid);
            ItemStack icon = display != null && display.icon() != null && !display.icon().isEmpty()
                    ? display.icon() : ItemStack.EMPTY;
            String name = display != null ? display.title() : null;
            if (icon.isEmpty()) {
                icon = fallbackIcon(iconId);
                if (name == null && !icon.isEmpty()) {
                    name = icon.getHoverName().getString();
                }
            }
            if (name == null) {
                name = machineId.getPath();
            }
            slots.add(new TreeGraphComponent.MachineSlot(machineId, icon, name,
                    onlyMachine || machineId.toString().equals(selectedRecipe)));
        }
        return slots;
    }

    /** 服务端兜底图标物品（JEI 查不到该机器的分类时用）；未注册/缺失返回 EMPTY */
    private static ItemStack fallbackIcon(String iconId) {
        var rl = ResourceLocation.tryParse(iconId);
        if (rl == null) {
            return ItemStack.EMPTY;
        }
        var item = BuiltInRegistries.ITEM.get(rl);
        return item == net.minecraft.world.item.Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }
}

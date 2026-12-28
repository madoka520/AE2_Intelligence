package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.client.gui.tree.records.MachineSlot;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.NodeKind;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 机器行悬停提示的回归测试（TREE_SPEC S-43）：未选分支的机器行盖着无色透明的遮罩，
 * 悬停具体机器要报出<b>该机器名</b>（2026-12-13 用户实锤"鼠标悬浮在机器上应该可以看到
 * 机器的名字"——首版把被遮罩盖住行的悬停目标整个掐掉，悬浮机器只给机器列表），且提示
 * NEVER 承诺无效动作：未选分支不给切换机器/拉黑，只给"选用此配方"。
 */
class NodeTooltipTest {

    private static final String ITEM = "minecraft:iron_ingot";
    private static final String SMELT = "minecraft:iron_ingot_from_smelting_raw_iron";
    private static final String BLAST = "minecraft:iron_ingot_from_blasting_raw_iron";
    private static final String USE_RECIPE = "tooltip.ae2intelligence.tree.select_recipe";

    @Test
    void 未选分支_悬停具体机器_报出该机器名与选用配方提示() {
        var furnace = slot(SMELT, "熔炉", false);
        var row = machineRow(false, furnace, slot(BLAST, "高炉", false));

        assertEquals(List.of("熔炉", USE_RECIPE), lines(row, furnace),
                "未选分支：悬停机器 = 该机器名 + 选用此配方（不给切换机器/拉黑）");
    }

    @Test
    void 未选分支_悬停行框_仍是机器列表加选用配方提示() {
        var row = machineRow(false, slot(SMELT, "熔炉", false), slot(BLAST, "高炉", false));

        assertEquals(List.of("· 熔炉", "· 高炉", USE_RECIPE), lines(row, null));
    }

    @Test
    void 已选分支_悬停具体机器_切换与拉黑提示照常() {
        var blast = slot(BLAST, "高炉", false);
        var row = machineRow(true, slot(SMELT, "熔炉", true), blast);

        assertEquals(List.of("高炉",
                        "tooltip.ae2intelligence.tree.select_machine",
                        "tooltip.ae2intelligence.tree.blacklist_machine"),
                lines(row, blast), "分支已选定：不给选用配方提示（没有配方可选）");
    }

    @Test
    void 未加载节点_状态写未加载并给加载提示_不给无配方与恢复全展开() {
        // TREE_SPEC S-58：未加载 NEVER 与"无配方"同貌——状态行写"未加载" + [左键] 加载，
        // 不给 (原料) 无配方、不给 [双击] 编辑（子树没算）；带着旧的配方选择记忆时也不给
        // "恢复全展开"（左键的实际动作是加载，提示 NEVER 承诺无效动作）。
        // 纯 JVM 建不出物品栈：标题走文字回退，这里只验状态与操作行
        var unloaded = new SmartNodeData(2, null, null, null, false, false, false, "", 1,
                null, true, false, false, false, "标题占位",
                List.of(), "", "f",
                false, 0, ITEM, NodeKind.UNLOADED, 0);

        assertEquals(List.of("标题占位",
                        "tooltip.ae2intelligence.tree.unloaded",
                        "tooltip.ae2intelligence.tree.load"),
                lines(unloaded, null));
    }

    /** 提示行 → 可比较文本：翻译组件取键，字面组件取原文 */
    private static List<String> lines(SmartNodeData row, MachineSlot hoveredMachine) {
        return NodeTooltip.build(row, hoveredMachine).stream()
                .map(c -> c.getContents() instanceof TranslatableContents t ? t.getKey() : c.getString())
                .toList();
    }

    /** 一台机器槽（图标不参与提示组装，留空） */
    private static MachineSlot slot(String recipeId, String name, boolean selected) {
        return new MachineSlot(ResourceLocation.parse(recipeId), name, null, name, selected);
    }

    /** hub（singleRecipeGroup=false）或已收拢父节点（true）下的机器行 */
    private static SmartNodeData machineRow(boolean singleRecipeGroup, MachineSlot... slots) {
        var id = ResourceLocation.parse(SMELT);
        return new SmartNodeData(1, null, id, id, false, false, false, "", 1,
                ITEM, false, true, false, false, "smelting",
                Arrays.asList(slots), "", "",
                singleRecipeGroup, 0, ITEM + "#" + SMELT, NodeKind.MACHINE, 0);
    }
}

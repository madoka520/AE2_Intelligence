package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.client.gui.tree.records.MachineSlot;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.NodeKind;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData;
import io.github.madoka520.ae2intelligence.client.ui.widget.TreeGraph;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 批量编码的客户端计划（{@link BatchEncodePlan}）：闸门与跳过规则。
 * 输入是树的展示条目（Seed 序列，DFS 序、机器行紧跟在物品行下一层）——与服务端无关，
 * 提示与发包不在被测范围内。行模型按 TreeEntries 的真实产出手工复刻。
 */
class BatchEncodePlanTest {

    private static final String IRON = "minecraft:iron_ingot";
    private static final String SMELT = "minecraft:iron_ingot_from_smelting_raw_iron";
    private static final String BLAST = "minecraft:iron_ingot_from_blasting_raw_iron";
    private static final String FURNACE = "minecraft:furnace";
    private static final String BLAST_FURNACE = "minecraft:blast_furnace";

    @Test
    void 未加载节点按展示条目数() {
        var seeds = List.of(seed(0, item(0, Items.IRON_INGOT, SMELT, NodeKind.RECIPE)),
                seed(1, item(1, Items.RAW_IRON, null, NodeKind.UNLOADED)),
                seed(2, item(2, Items.IRON_ORE, null, NodeKind.UNLOADED)));

        assertEquals(2, BatchEncodePlan.countUnloaded(seeds));
    }

    @Test
    void 单配方物品_配方取物品行_机器清单选中的排首位其余保序() {
        var seeds = List.of(seed(0, item(0, Items.IRON_INGOT, SMELT, NodeKind.RECIPE)),
                seed(1, machineRow(1, SMELT,
                        slot(SMELT, FURNACE, false), slot(SMELT, BLAST_FURNACE, true))));

        var plan = BatchEncodePlan.of(seeds);

        assertTrue(plan.unselected().isEmpty());
        assertEquals(1, plan.entries().size());
        var entry = plan.entries().get(0);
        assertEquals(IRON, entry.itemId());
        assertEquals(SMELT, entry.recipeId());
        assertEquals(List.of(BLAST_FURNACE, FURNACE), entry.machineItemIds());
    }

    @Test
    void 物品行没带配方_取机器行的配方() {
        // 多配方未选但分页后只剩一条机器行可见：阈值 >1 不受影响，照常放行
        var seeds = List.of(seed(0, item(0, Items.IRON_INGOT, null, NodeKind.HUB)),
                seed(1, machineRow(1, SMELT, slot(SMELT, FURNACE, false))));

        var plan = BatchEncodePlan.of(seeds);

        assertTrue(plan.unselected().isEmpty());
        assertEquals(SMELT, plan.entries().get(0).recipeId());
    }

    @Test
    void 多配方未选_两条机器行_记名拦截() {
        var seeds = List.of(seed(0, item(0, Items.IRON_INGOT, null, NodeKind.HUB)),
                seed(1, machineRow(1, SMELT, slot(SMELT, FURNACE, false))),
                seed(1, machineRow(1, BLAST, slot(BLAST, BLAST_FURNACE, false))));

        var plan = BatchEncodePlan.of(seeds);

        assertEquals(List.of(Items.IRON_INGOT.getDescription().getString()), plan.unselected());
        assertTrue(plan.entries().isEmpty());
    }

    @Test
    void 不可编码的条目跳过_同一物品只编一次() {
        var seeds = List.of(
                seed(0, item(0, Items.IRON_INGOT, SMELT, NodeKind.RECIPE)),    // 进计划
                seed(0, item(0, Items.IRON_INGOT, SMELT, NodeKind.FUNCTION)), // 函数引用
                seed(0, item(0, Items.IRON_INGOT, BLAST, NodeKind.RECIPE)),   // 同一物品，跳过
                seed(0, item(0, Items.RAW_IRON, null, NodeKind.RAW)));        // 无配方原料

        var plan = BatchEncodePlan.of(seeds);

        assertTrue(plan.unselected().isEmpty());
        assertEquals(1, plan.entries().size());
        assertEquals(SMELT, plan.entries().get(0).recipeId());
    }

    // ---------- 造节点 ----------

    private static TreeGraph.Seed<SmartNodeData> seed(int depth, SmartNodeData data) {
        return new TreeGraph.Seed<>(depth, data);
    }

    /** 物品节点（产物）：recipeId 为 null = 多配方未选 / 无配方原料，按 kind 区分 */
    private static SmartNodeData item(int depth, net.minecraft.world.item.Item item, String recipeId, NodeKind kind) {
        boolean reference = kind == NodeKind.FUNCTION;
        var stack = new ItemStack(item);
        return new SmartNodeData(depth, stack, null, recipeId == null ? null : ResourceLocation.parse(recipeId),
                false, false, false, "", 1, null, false, false, false, false, "",
                List.of(), "", reference ? "r" : "",
                recipeId != null, 0, BuiltInRegistries.ITEM.getKey(item).toString(), kind, 0);
    }

    /** 机器行（物品行的下一层）：整行槽位给真图标——计划按图标物品 id 组机器清单 */
    private static SmartNodeData machineRow(int depth, String recipeId, MachineSlot... slots) {
        var id = ResourceLocation.parse(recipeId);
        return new SmartNodeData(depth, ItemStack.EMPTY, id, id, false, false, false, "", 1,
                IRON, false, true, false, false, "smelting", Arrays.asList(slots), "", "",
                true, 0, IRON + "#" + recipeId, NodeKind.MACHINE, 0);
    }

    private static MachineSlot slot(String recipeId, String machineItem, boolean selected) {
        return new MachineSlot(ResourceLocation.parse(recipeId), machineItem,
                new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(machineItem))), machineItem, selected);
    }
}

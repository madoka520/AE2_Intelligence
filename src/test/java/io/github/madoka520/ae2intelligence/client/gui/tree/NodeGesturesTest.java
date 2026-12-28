package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.client.gui.tree.records.MachineSlot;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.NodeKind;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 机器级交互资格的回归测试（TREE_SPEC S-43）：未选分支的多机器行，图标左键选用 /
 * 中键拉黑一律不响应；另锁节点外框形状的资格分派（S-55：默认方形，菱形是可选外观，
 * 打开后机器行矩形、其余菱形）。
 * <p>
 * 锁住的回归（2026-12-13 用户实锤"没选择分支的时候还是可以交互"）：旧判定是
 * "任一槽 selected 即分支已选"，而 {@code TreeEntries.machineSlots} 对<b>单配方引用行</b>
 * 的槽恒标 selected（onlyMachine 默认选用）——多分支 hub 下未选分支的行照样全亮，
 * 被放进机器级：点图标 = 本地翻机器 + 服务端重发整树 → 视图错乱。
 * 槽位选中态按 TreeEntries 的真实产出手工复刻（行模型带注册表物品，纯 JVM 里引导不了）。
 */
class NodeGesturesTest {

    private static final String ITEM = "minecraft:iron_ingot";
    private static final String SMELT = "minecraft:iron_ingot_from_smelting_raw_iron";
    private static final String BLAST = "minecraft:iron_ingot_from_blasting_raw_iron";

    @Test
    void 未选分支_单配方引用行_槽位默认全亮_图标仍不可机器级交互() {
        // hub（两组分支）下的分支只有一条配方引用：熔炼配方并列 熔炉/Mek 熔炉/通电熔炉
        // ——TreeEntries 把这条行的全部槽标成 selected（onlyMachine）
        var data = machineRow(false,
                slot(SMELT, "minecraft:furnace", true),
                slot(SMELT, "mekanism:metallurgic_infuser", true),
                slot(SMELT, "ae2:inscriber", true));

        assertTrue(data.machines().stream().allMatch(MachineSlot::selected), "前提：整行槽位默认选中");
        assertTrue(NodeGestures.recipeSelectable(data), "未选分支：点击窗口可选分支");
        assertFalse(NodeGestures.machineSelectable(data), "未选分支：图标不得进入机器级（左键选用/中键拉黑）");
    }

    @Test
    void 未选分支_多配方引用行_图标不可机器级交互() {
        var data = machineRow(false, slot(SMELT, "minecraft:furnace", false), slot(BLAST, "minecraft:blast_furnace", false));

        assertTrue(NodeGestures.recipeSelectable(data));
        assertFalse(NodeGestures.machineSelectable(data));
    }

    @Test
    void 已选分支_父节点带recipeId_图标进入机器级() {
        // 分支选定后服务端收拢：父节点带 recipeId（singleRecipeGroup），其下机器行并列该组全部机器
        var data = machineRow(true, slot(SMELT, "minecraft:furnace", true), slot(BLAST, "minecraft:blast_furnace", false));

        assertTrue(NodeGestures.machineSelectable(data), "分支已选定：图标是机器级入口");
        assertFalse(NodeGestures.recipeSelectable(data), "单配方组：窗口空白无事件");
    }

    @Test
    void 遮罩_未选分支整行盖住_分支选定后撤走() {
        // 树组件按 Presenter.optionsInteractive 决定盖不盖遮罩：未选分支盖住（机器照常展开
        // 可见但图标不可交互，点遮罩任意位置=选分支），选定后撤走（图标才是机器级入口）
        var unselected = machineRow(false, slot(SMELT, "minecraft:furnace", false), slot(BLAST, "minecraft:blast_furnace", false));
        assertFalse(SmartTreePresenter.INSTANCE.optionsInteractive(unselected), "未选分支：整行盖遮罩");
        assertTrue(NodeGestures.recipeSelectable(unselected), "未选分支：点击遮罩可选分支");

        var selected = machineRow(true, slot(SMELT, "minecraft:furnace", true), slot(BLAST, "minecraft:blast_furnace", false));
        assertTrue(SmartTreePresenter.INSTANCE.optionsInteractive(selected), "分支已选定：遮罩撤走");
    }

    @Test
    void 无父可指派_图标不可交互() {
        var data = new SmartNodeData(0, null, null, null, false, false, false, "", 1,
                null, false, false, false, false, "smelting",
                List.of(slot(SMELT, "minecraft:furnace", true)), "", "",
                true, 0, ITEM + "#" + SMELT, NodeKind.MACHINE, 0);

        assertFalse(NodeGestures.machineSelectable(data));
    }

    @Test
    void 外框形状_默认方形_打开后机器行矩形其余菱形() {
        // TREE_SPEC S-55：菱形是可选外观——配置关时全部矩形（默认观感；单测环境配置
        // 未加载，经 Presenter 读到的恒为关）。打开后树只有物品节点/机器行两类——
        // 机器行（带机器列表）保持矩形，物品/流体/化学品/展开节点（无机器列表）画
        // 菱形外框，靠形状一眼区分
        var machine = machineRow(true, slot(SMELT, "minecraft:furnace", true));
        var item = squareNode("", "", NodeKind.RAW);

        assertFalse(SmartTreePresenter.INSTANCE.diamondFrame(machine), "配置关：机器行矩形");
        assertFalse(SmartTreePresenter.INSTANCE.diamondFrame(item), "配置关：物品节点也是方形（默认观感）");

        assertFalse(NodeGestures.diamondFrame(machine, true), "配置开：机器行仍矩形");
        assertTrue(NodeGestures.diamondFrame(item, true), "配置开：物品节点菱形");
        assertTrue(NodeGestures.diamondFrame(
                squareNode("水", "fluid:minecraft:water 1000", NodeKind.RAW), true), "配置开：流体叶子菱形");
        assertTrue(NodeGestures.diamondFrame(
                squareNode("…", "x", NodeKind.EXPAND), true), "配置开：展开节点菱形");
        assertFalse(NodeGestures.diamondFrame(item, false), "显式关：方形");
    }

    @Test
    void 未加载节点_左键加载且不进双击窗口_截断拉黑照常() {
        // TREE_SPEC S-58：未加载节点（子树没算）左键 = C2S ExpandNode——立即送达，不挂起等
        // 双击窗口（同函数引用）；右键截断 / Shift+左键拉黑照常可用，那正是"移除没用的分支
        // 给预算腾地方"的手段。物品与材料同构
        var item = squareNode("", "", NodeKind.UNLOADED);
        assertTrue(NodeGestures.expandable(item), "未加载物品：左键加载");
        assertFalse(NodeGestures.doubleClickCapable(item), "未加载物品：不进双击窗口");
        assertTrue(NodeGestures.truncatable(item), "未加载物品：右键截断照常");
        assertTrue(NodeGestures.blacklistable(item), "未加载物品：拉黑照常");

        var material = squareNode("enderio:fluid_liquid_darkness_still",
                "fluid:enderio:fluid_liquid_darkness_still 1000", NodeKind.UNLOADED);
        assertTrue(NodeGestures.expandable(material), "未加载材料：左键加载");
        assertFalse(NodeGestures.doubleClickCapable(material), "未加载材料：不进双击窗口");
        assertTrue(NodeGestures.truncatable(material), "未加载材料：右键截断照常");

        // 无配方原料不是未加载：左键没有加载动作（两者 NEVER 同貌）
        assertFalse(NodeGestures.expandable(squareNode("", "", NodeKind.RAW)));
    }

    /** 无机器列表的方形节点（物品/材料叶子/展开节点）：label 与 material/fn 按需给 */
    private static SmartNodeData squareNode(String label, String materialOrFn, NodeKind kind) {
        boolean expand = kind == NodeKind.EXPAND;
        return new SmartNodeData(0, null, null, null, false, false, false, "", 1,
                null, false, false, false, false, label,
                List.of(), expand ? "" : materialOrFn, expand ? materialOrFn : "",
                false, 0, ITEM, kind, 0);
    }

    /** 一台机器槽（图标不参与资格判定，留空） */
    private static MachineSlot slot(String recipeId, String key, boolean selected) {
        return new MachineSlot(ResourceLocation.parse(recipeId), key, null, key, selected);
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

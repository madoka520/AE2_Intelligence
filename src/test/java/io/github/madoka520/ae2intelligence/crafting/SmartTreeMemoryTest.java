package io.github.madoka520.ae2intelligence.crafting;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 全局记忆的纯单元测试（不触 MC 运行时——SavedData 可独立实例化）。
 * 分页记忆（branchExpands 表）已随 S-52 客户端化整删（2026-09-19）——其历史
 * 测试（首击基线/连击递增/收回下限/收敛）一并移除，分页语义现由客户端视图层持有。
 */
class SmartTreeMemoryTest {

    private static final String ITEM = "minecraft:iron_ingot";

    @Test
    void 选择记忆_空则删_合法则写() {
        SmartTreeMemory memory = new SmartTreeMemory();
        memory.setSelection(ITEM, "minecraft:smelting");
        assertEquals("minecraft:smelting", memory.selectionsView().get(ITEM));
        memory.setSelection(ITEM, "");     // 清除选择
        assertNull(memory.selectionsView().get(ITEM));
        memory.setSelection(ITEM, "非法 id");  // 非资源位格式 → 不写
        assertNull(memory.selectionsView().get(ITEM));
    }

    @Test
    void 机器选择记忆_空则删_合法则写() {
        SmartTreeMemory memory = new SmartTreeMemory();
        memory.setMachine(ITEM, "minecraft:furnace");
        assertEquals("minecraft:furnace", memory.machinesView().get(ITEM));
        memory.setMachine(ITEM, "");
        assertNull(memory.machinesView().get(ITEM));
    }
}

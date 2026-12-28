package io.github.madoka520.ae2intelligence.crafting;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 全局记忆的纯单元测试（不触 MC 运行时——SavedData 可独立实例化）。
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

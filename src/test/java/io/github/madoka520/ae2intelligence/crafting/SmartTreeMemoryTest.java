package io.github.madoka520.ae2intelligence.crafting;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 分支分页记忆的纯单元测试（不触 MC 运行时——SavedData 可独立实例化，
 * 分页方法只操作内存映射）。覆盖 2026-09-19 修复的"首击从首页基线起算"
 * （曾从 0 起算：首击 0+5=5 仍等于首页，用户实锤"要点两次才能展开"）。
 */
class SmartTreeMemoryTest {

    private static final String ITEM = "minecraft:iron_ingot";

    @Test
    void 首击展开从首页基线起算_一击即越首页() {
        SmartTreeMemory memory = new SmartTreeMemory();
        memory.expandBranches(ITEM);   // 无条目：基线 = BRANCH_PAGE(5) → 10
        assertEquals(10, memory.branchExpandsView().get(ITEM));
    }

    @Test
    void 连击递增步进() {
        SmartTreeMemory memory = new SmartTreeMemory();
        memory.expandBranches(ITEM);
        memory.expandBranches(ITEM);
        memory.expandBranches(ITEM);
        assertEquals(20, memory.branchExpandsView().get(ITEM));
    }

    @Test
    void 收起逐次减步进_回到下限删条目() {
        SmartTreeMemory memory = new SmartTreeMemory();
        for (int i = 0; i < 3; i++) {
            memory.expandBranches(ITEM);   // → 20
        }
        memory.collapseBranches(ITEM);     // 20 → 15
        assertEquals(15, memory.branchExpandsView().get(ITEM));
        memory.collapseBranches(ITEM);     // 15 → 10
        assertEquals(10, memory.branchExpandsView().get(ITEM));
        memory.collapseBranches(ITEM);     // 10 → 5 = 下限 → 删条目（无条目 = 默认首页）
        assertNull(memory.branchExpandsView().get(ITEM));
    }

    @Test
    void 首页态收起是无操作() {
        SmartTreeMemory memory = new SmartTreeMemory();
        memory.collapseBranches(ITEM);     // 无条目：无可收
        assertNull(memory.branchExpandsView().get(ITEM));
    }

    @Test
    void 残留的旧值条目照常工作() {
        // 历史数据：首击 bug 时代可能留下值恰为 5 的条目——展开照常从 max(5,5)+5 起算
        SmartTreeMemory memory = new SmartTreeMemory();
        memory.expandBranches(ITEM);       // 10
        memory.collapseBranches(ITEM);     // 10 → 5 → 删条目（回到首页 = 干净状态）
        assertNull(memory.branchExpandsView().get(ITEM));
        memory.expandBranches(ITEM);       // 再次首击 → 10
        assertEquals(10, memory.branchExpandsView().get(ITEM));
    }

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
    void 记忆收敛_超额压回实际总数() {
        SmartTreeMemory memory = new SmartTreeMemory();
        for (int i = 0; i < 8; i++) {
            memory.expandBranches(ITEM);   // 全显后继续点 → 涨到 45
        }
        memory.clampBranchExpand(ITEM, 7); // 实际总数 7 → 压回 7（右键一击即见变化）
        assertEquals(7, memory.branchExpandsView().get(ITEM));
        memory.clampBranchExpand(ITEM, 7); // 已等于总数 → 无操作
        assertEquals(7, memory.branchExpandsView().get(ITEM));
    }

    @Test
    void 记忆收敛_总数跌到首页删条目() {
        SmartTreeMemory memory = new SmartTreeMemory();
        memory.expandBranches(ITEM);        // 10
        memory.clampBranchExpand(ITEM, 4);  // 黑名单缩减到 4 ≤ 首页 → 条目无意义删除
        assertNull(memory.branchExpandsView().get(ITEM));
    }

    @Test
    void 记忆收敛_无条目无操作() {
        SmartTreeMemory memory = new SmartTreeMemory();
        memory.clampBranchExpand(ITEM, 9);
        assertNull(memory.branchExpandsView().get(ITEM));
    }

    @Test
    void 分页常量与步进约定() {
        assertEquals(5, SmartTreeMemory.BRANCH_PAGE);
        assertEquals(5, SmartTreeMemory.BRANCH_STEP);
        assertTrue(SmartTreeMemory.BRANCH_LIMIT > SmartTreeMemory.BRANCH_PAGE);
        assertFalse(SmartTreeMemory.BRANCH_PAGE < 1);
    }
}

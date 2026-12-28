package io.github.madoka520.ae2intelligence.cell;

import io.github.madoka520.ae2intelligence.core.ModDataComponents;
import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.me.helpers.BaseActionSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 智能深度存储元件引擎的入库 / 取出规则（被动路径，不带网格）。
 * 动作源是带不出网格的裸来源——AE2 自家无线终端存入时用的就是这种；引擎在这个形态下
 * 只能靠自己的账做判定，正是"元件内每种恒不达 Limit"这条不变量必须有本地兜底的原因。
 */
class MiscCellInventoryTest {

    /** 带不出网格的裸动作源（无玩家、无机器、无挂载宿主） */
    private static final IActionSource NO_NETWORK = new BaseActionSource() {
    };
    private static final AEKey DIRT = AEItemKey.of(Items.DIRT);
    private static final AEKey COBBLE = AEItemKey.of(Items.COBBLESTONE);

    private static ItemStack cellStack(int limit) {
        Item cell = BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2intelligence:smart_storage_cell_1k"));
        var stack = new ItemStack(cell);
        stack.set(ModDataComponents.MISC_CELL_THRESHOLD.get(), limit);
        return stack;
    }

    private static MiscCellInventory cell(int limit) {
        return (MiscCellInventory) MiscCellHandler.INSTANCE.getCellInventory(cellStack(limit), null);
    }

    private static long stored(MiscCellInventory cell, AEKey what) {
        return cell.getAvailableStacks().get(what);
    }

    @Test
    void 零散入库_模拟不改账() {
        var cell = cell(1000);
        assertEquals(500, cell.insert(DIRT, 500, Actionable.SIMULATE, NO_NETWORK));
        assertEquals(0, stored(cell, DIRT), "预演不动真账");
        assertEquals(500, cell.insert(DIRT, 500, Actionable.MODULATE, NO_NETWORK));
        assertEquals(500, stored(cell, DIRT));
    }

    @Test
    void 元件内每种物品的量到不了_Limit_不依赖网络读数() {
        var cell = cell(1000);
        assertEquals(999, cell.insert(DIRT, 999, Actionable.MODULATE, NO_NETWORK));
        assertEquals(0, cell.insert(DIRT, 1, Actionable.MODULATE, NO_NETWORK), "自己的账先到线：再进 1 个就到 Limit");
        assertEquals(999, stored(cell, DIRT));
        assertEquals(999, cell.insert(COBBLE, 999, Actionable.MODULATE, NO_NETWORK), "每种物品各算各的");
    }

    @Test
    void 单批入库后达到_Limit_整批拒收() {
        var cell = cell(1000);
        assertEquals(0, cell.insert(COBBLE, 1000, Actionable.MODULATE, NO_NETWORK), "大宗物品流去主存储");
        assertEquals(0, stored(cell, COBBLE));
        assertEquals(999, cell.insert(COBBLE, 999, Actionable.MODULATE, NO_NETWORK));
    }

    @Test
    void Limit_为_0_是清空模式_只出不进() {
        var stack = cellStack(1000);
        var cell = (MiscCellInventory) MiscCellHandler.INSTANCE.getCellInventory(stack, null);
        assertEquals(500, cell.insert(DIRT, 500, Actionable.MODULATE, NO_NETWORK));

        stack.set(ModDataComponents.MISC_CELL_THRESHOLD.get(), 0);   // Limit 活读组件，改了立刻生效
        assertEquals(0, cell.insert(COBBLE, 1, Actionable.MODULATE, NO_NETWORK));
        assertEquals(100, cell.extract(DIRT, 100, Actionable.MODULATE, NO_NETWORK));
        assertEquals(400, stored(cell, DIRT));
    }

    @Test
    void 类型上限等于物品位数除以_Limit_新类型到顶就不再收() {
        // 1k 元件 = 1024 字节 = 8192 物品位
        assertEquals(8, cell(1000).typeCap());
        assertEquals(8192, cell(1).typeCap());

        var cell = cell(1000);
        var eight = List.of(Items.DIRT, Items.COBBLESTONE, Items.STONE, Items.SAND, Items.GRAVEL,
                Items.OAK_LOG, Items.COAL, Items.IRON_INGOT);
        for (Item item : eight) {
            assertEquals(1, cell.insert(AEItemKey.of(item), 1, Actionable.MODULATE, NO_NETWORK), item.toString());
        }
        assertEquals(0, cell.insert(AEItemKey.of(Items.GOLD_INGOT), 1, Actionable.MODULATE, NO_NETWORK),
                "第 9 种进不来；已持有的类型加量不受限");
        assertEquals(5, cell.insert(DIRT, 5, Actionable.MODULATE, NO_NETWORK));
    }

    @Test
    void 只收物品() {
        var cell = cell(1000);
        assertEquals(0, cell.insert(AEFluidKey.of(Fluids.WATER), 1000, Actionable.MODULATE, NO_NETWORK));
    }

    @Test
    void 非空的元件不能嵌套_空元件可以() {
        var filledStack = cellStack(1000);
        var filled = (MiscCellInventory) MiscCellHandler.INSTANCE.getCellInventory(filledStack, null);
        filled.insert(DIRT, 10, Actionable.MODULATE, NO_NETWORK);
        filled.persist();   // 把账写回元件物品的组件

        var target = cell(1000);
        assertEquals(0, target.insert(AEItemKey.of(filledStack), 1, Actionable.MODULATE, NO_NETWORK), "嵌套 = 组件规模炸弹");
        assertEquals(1, target.insert(AEItemKey.of(cellStack(1000)), 1, Actionable.MODULATE, NO_NETWORK));
    }

    @Test
    void 取出_预演不改账_超出持有的量只给持有的() {
        var cell = cell(1000);
        cell.insert(DIRT, 500, Actionable.MODULATE, NO_NETWORK);

        assertEquals(100, cell.extract(DIRT, 100, Actionable.SIMULATE, NO_NETWORK));
        assertEquals(500, stored(cell, DIRT));
        assertEquals(500, cell.extract(DIRT, 600, Actionable.MODULATE, NO_NETWORK));
        assertEquals(0, stored(cell, DIRT));
    }
}

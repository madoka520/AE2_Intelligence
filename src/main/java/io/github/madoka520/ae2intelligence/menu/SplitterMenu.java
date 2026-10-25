package io.github.madoka520.ae2intelligence.menu;

import appeng.api.storage.StorageCells;
import io.github.madoka520.ae2intelligence.parts.PartDynamicStorageSplitter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

/**
 * 动态存储分流器的容器菜单：两格元件仓（普通/批量）+ 阈值/优先级设置 + 玩家背包。
 * <p>
 * 真实物品栏操作（光标拿放/Shift 快移/拖拽分组）为原版行为；元件放入/取出经
 * {@link appeng.blockentity.inventory.AppEngCellInventory} 的 persist-on-access
 * 语义——旧元件内容写回元件物品后才允许物品离开格子，元件数据随身携带零丢失。
 * 阈值/优先级经 DataSlot 展示、{@link io.github.madoka520.ae2intelligence.network.records.SetSplitterConfig}
 * C2S 应用（服务端钳幅后回推）。有效性 = 部件仍在该位置（箱子语义，无距离限制）。
 */
public class SplitterMenu extends AbstractContainerMenu {

    /** 元件仓格数（普通 + 批量） */
    public static final int CELL_SLOTS = PartDynamicStorageSplitter.CELL_SLOTS;
    /** 玩家背包格数 */
    private static final int PLAYER_SIZE = 36;
    /** 面板坐标：普通/批量元件槽 */
    public static final int[] CELL_SLOT_X = {8, 98};
    public static final int CELL_SLOT_Y = 30;
    /** 玩家背包首行 Y（面板坐标） */
    public static final int PLAYER_INV_Y = 155;
    /** 玩家快捷栏 Y */
    public static final int PLAYER_HOTBAR_Y = 213;

    private final BlockPos pos;
    private final Direction side;
    private final boolean clientSide;
    /** 服务端解析到的部件（部件不在场时菜单随 stillValid 关闭；客户端为 null） */
    private final PartDynamicStorageSplitter part;

    /** 元件仓槽位的物品处理器（服务端=部件元件仓适配；客户端=容器同步占位） */
    private final IItemHandlerModifiable cellHandler;

    private final DataSlot thresholdData;
    private final DataSlot priorityData;
    private final DataSlot[] statusData = new DataSlot[CELL_SLOTS];
    /** 客户端后备值（DataSlot.set 落点；服务端直读部件活值） */
    private int clientThreshold;
    private int clientPriority;
    private final int[] clientStatus = new int[CELL_SLOTS];

    /** 客户端工厂/服务端共用全参构造（客户端经打开包的 pos/side 定位） */
    public SplitterMenu(int containerId, Inventory playerInv, BlockPos pos, Direction side) {
        super(io.github.madoka520.ae2intelligence.AE2Intelligence.SPLITTER_MENU.get(), containerId);
        this.pos = pos;
        this.side = side;
        this.clientSide = playerInv.player.level().isClientSide();
        PartDynamicStorageSplitter resolved = null;
        if (!this.clientSide && playerInv.player.level().getBlockEntity(pos)
                instanceof appeng.blockentity.networking.CableBusBlockEntity bus
                && bus.getPart(side) instanceof PartDynamicStorageSplitter splitter) {
            resolved = splitter;
        }
        this.part = resolved;
        this.cellHandler = this.part != null
                ? (IItemHandlerModifiable) this.part.cells().toItemHandler()
                : new ItemStackHandler(CELL_SLOTS);
        for (int slotIdx = 0; slotIdx < CELL_SLOTS; slotIdx++) {
            final int i = slotIdx;
            this.addSlot(new CellSlot(this.cellHandler, i, CELL_SLOT_X[i], CELL_SLOT_Y));
            this.statusData[i] = this.addDataSlot(new DataSlot() {
                @Override
                public int get() {
                    return SplitterMenu.this.part == null ? SplitterMenu.this.clientStatus[i]
                            : SplitterMenu.this.part.cellStatus(i).ordinal();
                }

                @Override
                public void set(int value) {
                    SplitterMenu.this.clientStatus[i] = value;
                }
            });
        }
        this.thresholdData = this.addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return SplitterMenu.this.part == null ? SplitterMenu.this.clientThreshold
                        : (int) Math.min(SplitterMenu.this.part.threshold(), Integer.MAX_VALUE);
            }

            @Override
            public void set(int value) {
                SplitterMenu.this.clientThreshold = value;
            }
        });
        this.priorityData = this.addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return SplitterMenu.this.part == null ? SplitterMenu.this.clientPriority
                        : SplitterMenu.this.part.getPriority();
            }

            @Override
            public void set(int value) {
                SplitterMenu.this.clientPriority = value;
            }
        });
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, 8 + col * 18,
                        PLAYER_INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInv, col, 8 + col * 18, PLAYER_HOTBAR_Y));
        }
    }

    /** 部件位置（界面定位/诊断用） */
    public BlockPos pos() {
        return this.pos;
    }

    /** 部件朝向（同上） */
    public Direction side() {
        return this.side;
    }

    /** 当前分流阈值（DataSlot 同步；服务端读部件活值） */
    public long threshold() {
        return Integer.toUnsignedLong(this.thresholdData.get());
    }

    /** 当前挂载优先级 */
    public int priority() {
        return this.priorityData.get();
    }

    /** 指定元件仓状态（状态灯；未同步/未装元件 = ABSENT） */
    public appeng.api.storage.cells.CellState cellStatus(int slot) {
        int ordinal = this.statusData[slot].get();
        var values = appeng.api.storage.cells.CellState.values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal]
                : appeng.api.storage.cells.CellState.ABSENT;
    }

    /** C2S 设置阈值/优先级：服务端钳幅后应用（阈值 1..10 亿；优先级 ±9999），
     *  DataSlot 变化随容器广播自动回推客户端 */
    public void serverSetConfig(long threshold, int priority) {
        if (this.part != null) {
            this.part.setThreshold(threshold);
            this.part.setPriority(Math.max(-9999, Math.min(9999, priority)));
        }
    }

    /** 客户端乐观更新（按钮即点即显）：直写本地 DataSlot，下一次服务端同步覆盖为权威值 */
    public void clientSetConfig(long threshold, int priority) {
        this.thresholdData.set((int) Math.min(threshold, Integer.MAX_VALUE));
        this.priorityData.set(priority);
    }

    /** 元件仓 ↔ 玩家背包 双向快速移动（进元件仓只收存储元件，mayPlace 同口径） */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack source = slot.getItem();
        ItemStack copy = source.copy();
        if (index < CELL_SLOTS) {
            if (!this.moveItemStackTo(source, CELL_SLOTS, CELL_SLOTS + PLAYER_SIZE, true)) {
                return ItemStack.EMPTY;
            }
        } else if (!this.moveItemStackTo(source, 0, CELL_SLOTS, false)) {
            return ItemStack.EMPTY;
        }
        if (source.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    /** 有效性 = 部件仍在该位置（客户端在方块未同步时防御性放行，交服务端裁决） */
    @Override
    public boolean stillValid(Player player) {
        return player.level().getBlockEntity(this.pos)
                instanceof appeng.blockentity.networking.CableBusBlockEntity bus
                && bus.getPart(this.side) instanceof PartDynamicStorageSplitter
                || player.level().isClientSide();
    }

    /** 元件仓槽位：只收 AE2 注册过的存储元件（与部件侧库存过滤同口径） */
    private static class CellSlot extends SlotItemHandler {
        CellSlot(IItemHandlerModifiable handler, int index, int x, int y) {
            super(handler, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return StorageCells.isCellHandled(stack);
        }
    }
}

package io.github.madoka520.ae2intelligence.menu;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.crafting.PatternCacheData;
import io.github.madoka520.ae2intelligence.network.records.SetCacheScroll;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * 样板缓存空间的容器菜单：<b>样板缓存器方块</b>的"暂时没在用的已编码样板"存放
 * （2026-10-13 用户定稿缓存实体化——数据在缓存器方块的自身库存里，随 NBT 落盘；
 * 打开入口=右键缓存器，或管理终端的缓存按钮远程代开）。固定 6 行 × 9 列 = 54 个
 * <b>可视格</b>，满页自动扩页（隐藏行经滚动可见）；真实物品栏操作（光标拿放/Shift
 * 快移/拖拽分组）全部是原版行为。
 * <p>
 * 双锚点：{@code pos/side} = 发起的管理终端部件（返回总览按钮的 C2S 载荷用；
 * 直开缓存器时为占位值且 {@code fromTerminal=false}——返回按钮不显示）；
 * {@code cachePos} = 缓存器方块（库存与 stillValid 锚定它）。滚动状态在菜单层：
 * {@link CacheView} 把 54 个可视格按"滚动行 × 9"偏移映射底层库存——偏移双端一致
 * （客户端 {@code clientScrollTo} 即时生效 + C2S {@link SetCacheScroll} 同步，
 * 服务端 {@code serverScrollTo} 对齐后推送可见内容），点击索引才对得上。
 * 有效性 = 缓存器方块仍在世界且有电有频道（距离/维度不设限——无线远程可用）。
 */
public class PatternCacheMenu extends AbstractContainerMenu {

    /** 可视格数（6 行 × 9 列） */
    public static final int VISIBLE_SLOTS = PatternCacheData.PAGE_SIZE;
    /** 玩家背包格数（3 行 + 快捷栏） */
    private static final int PLAYER_SIZE = 36;
    /** 玩家背包首行 Y（面板坐标：缓存 6 行于 18..126 结束，标签 128，首行 139） */
    private static final int PLAYER_INV_Y = 139;
    /** 玩家快捷栏 Y */
    private static final int PLAYER_HOTBAR_Y = 197;

    /** 发起的管理终端部件位置（返回总览按钮用；直开时为占位值） */
    private final BlockPos pos;
    /** 发起的管理终端部件朝向（同上） */
    private final Direction side;
    /** 缓存器方块位置（库存与 stillValid 的锚定对象） */
    private final BlockPos cachePos;
    /** 经管理终端打开 = 显示返回总览按钮；直开缓存器 = false */
    private final boolean fromTerminal;
    private final ResourceKey<Level> dimension;
    private final boolean clientSide;
    private final Level level;

    /** 底层库存（服务端=缓存器方块库存；客户端=本地占位，内容经容器同步推送） */
    private final IItemHandlerModifiable underlying;
    /** 滚动视图：54 可视格 → 底层库存 */
    private final CacheView view = new CacheView();
    /** 当前滚动行（双端一致；客户端先行 + C2S 同步） */
    private int scrollRows;
    /** 总格数经 DataSlot 自动同步（客户端滚动条比例用） */
    private final DataSlot totalData;

    /** 服务端直接构造（缓存器右键直开——玩家与方块同维度；终端远程代开用全参构造传方块维度） */
    public PatternCacheMenu(int containerId, Inventory playerInv, BlockPos anchorPos, Direction anchorSide,
                            BlockPos cachePos, boolean fromTerminal) {
        this(containerId, playerInv, anchorPos, anchorSide, cachePos, fromTerminal,
                playerInv.player.level().dimension());
    }

    /** 全参构造（客户端工厂从打开包读 dimension；服务端终端代开时传缓存器所在维度） */
    public PatternCacheMenu(int containerId, Inventory playerInv, BlockPos anchorPos, Direction anchorSide,
                            BlockPos cachePos, boolean fromTerminal, ResourceKey<Level> dimension) {
        super(AE2Intelligence.PATTERN_CACHE_MENU.get(), containerId);
        this.pos = anchorPos;
        this.side = anchorSide;
        this.cachePos = cachePos;
        this.fromTerminal = fromTerminal;
        this.clientSide = playerInv.player.level().isClientSide();
        this.dimension = dimension;
        this.level = playerInv.player.level();
        // 服务端：解析缓存器方块（含旧分份缓存的一次性迁移；方块不在场退空占位防 NPE）
        if (this.clientSide) {
            this.underlying = new ItemStackHandler(PatternCacheData.PAGE_SIZE);
        } else {
            var be = resolveUnderlying();
            this.underlying = be != null ? be.handler() : new ItemStackHandler(PatternCacheData.PAGE_SIZE);
        }
        this.totalData = this.addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return PatternCacheMenu.this.underlying.getSlots();
            }

            @Override
            public void set(int value) {
                // 客户端：跟随总格数扩占位（setSize 清空无妨，容器同步会重推全部内容）
                if (PatternCacheMenu.this.clientSide
                        && PatternCacheMenu.this.underlying instanceof ItemStackHandler handler
                        && value > handler.getSlots()) {
                    handler.setSize(value);
                }
            }
        });
        for (int i = 0; i < VISIBLE_SLOTS; i++) {
            this.addSlot(new CacheSlot(this.view, i, 8 + (i % 9) * 18, 18 + (i / 9) * 18, this.level));
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, 8 + col * 18, PLAYER_INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInv, col, 8 + col * 18, PLAYER_HOTBAR_Y));
        }
    }

    /** 锚点部件位置/朝向（返回按钮等 C2S 载荷用） */
    public BlockPos pos() {
        return this.pos;
    }

    /** 锚点部件朝向（C2S 返回/操作定位用） */
    public Direction side() {
        return this.side;
    }

    /** 经管理终端打开（=显示返回总览按钮）；直开缓存器为 false */
    public boolean fromTerminal() {
        return this.fromTerminal;
    }

    // ---------- 滚动（双端一致的视图偏移） ----------

    /** 总格数（客户端经 DataSlot 同步；滚动条比例用） */
    public int totalSlots() {
        return this.totalData.get();
    }

    /** 当前滚动行 */
    public int scrollRows() {
        return this.scrollRows;
    }

    /** 最大可滚行数 = 总行数 − 可视行数（下限 0） */
    public int maxScroll() {
        int totalRows = (this.totalSlots() + 8) / 9;
        return Math.max(0, totalRows - VISIBLE_SLOTS / 9);
    }

    /** 客户端滚动：本地即时生效 + C2S 同步（服务端视图偏移必须一致，点击索引才对得上） */
    public void clientScrollTo(int rows) {
        int next = Math.max(0, Math.min(rows, this.maxScroll()));
        if (next == this.scrollRows) {
            return;
        }
        this.scrollRows = next;
        PacketDistributor.sendToServer(new SetCacheScroll(this.pos, this.side, next));
    }

    /** 服务端收到滚动同步：改偏移并立刻推送可见内容 */
    public void serverScrollTo(int rows) {
        this.scrollRows = Math.max(0, Math.min(rows, this.maxScroll()));
        this.broadcastChanges();
    }

    // ---------- 快速移动 ----------

    /** 可视缓存格 ↔ 玩家背包 双向快速移动（进缓存受 mayPlace 限制：非样板原地不动） */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack source = slot.getItem();
        ItemStack copy = source.copy();
        if (index < VISIBLE_SLOTS) {
            if (!this.moveItemStackTo(source, VISIBLE_SLOTS, VISIBLE_SLOTS + PLAYER_SIZE, true)) {
                return ItemStack.EMPTY;
            }
        } else if (!this.moveItemStackTo(source, 0, VISIBLE_SLOTS, false)) {
            // 可视窗口放不下≠缓存满（滚动窗口外/扩容后的隐藏行可能还有空位）：
            // 兜底直插底层空位（样板不可堆叠，一格一条）——落进隐藏行时滚动即可见
            if (!this.insertBeyondView(source)) {
                return ItemStack.EMPTY;
            }
        }
        if (source.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    /** 玩家→缓存兜底：越过可视窗口直插底层空位（仅服务端；只收可解码样板，与 CacheSlot.mayPlace 同口径） */
    private boolean insertBeyondView(ItemStack source) {
        if (this.clientSide) {
            return false;
        }
        for (int i = 0; i < this.underlying.getSlots(); i++) {
            if (!this.underlying.getStackInSlot(i).isEmpty()
                    || PatternDetailsHelper.decodePattern(source, this.level) == null) {
                continue;
            }
            this.underlying.setStackInSlot(i, source.copy());
            source.setCount(0);
            return true;
        }
        return false;
    }

    /** 有效性 = 缓存器方块仍在世界且<b>有电有频道</b>（isActive；频道丢失瞬间
     *  stillValid 翻假 vanilla 自动关屏——沿用部件时代的门禁语义，2026-09-19 定稿）：
     *  <b>距离与维度不设限</b>（无线远程可用；跨维度时服务端按缓存器维度反查，
     *  客户端不持有其它维度的方块同步、返回 true 交服务端裁决——stillValid 实际
     *  只有服务端每 tick 调用，客户端分支仅为防御）。缓存器被拆/失去频道关闭界面 */
    @Override
    public boolean stillValid(Player player) {
        Level level = player.level();
        if (level.dimension() != this.dimension) {
            if (level.isClientSide()) {
                return true;
            }
            level = player.getServer().getLevel(this.dimension);
            if (level == null) {
                return false;
            }
        }
        if (level.getBlockEntity(this.cachePos)
                instanceof io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity be) {
            return level.isClientSide() || be.getMainNode().isActive();
        }
        return false;
    }

    /** 服务端解析缓存器方块（含旧分份缓存的一次性迁移）；方块不在场退空库存防 NPE
     *  （vanilla 会随即 stillValid 关闭） */
    private io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity resolveUnderlying() {
        if (this.level.getBlockEntity(this.cachePos)
                instanceof io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity be) {
            be.ensureMigrated();
            return be;
        }
        return null;
    }

    /**
     * 滚动视图：54 个可视格 → 底层库存（偏移 = 滚动行 × 9）。末页不足一页时
     * 越界的可视格表现为只读空格（不可插不可取）
     */
    private class CacheView implements IItemHandlerModifiable {

        private int underlyingIndex(int viewSlot) {
            return PatternCacheMenu.this.scrollRows * 9 + viewSlot;
        }

        private boolean inRange(int viewSlot) {
            return this.underlyingIndex(viewSlot) < PatternCacheMenu.this.underlying.getSlots();
        }

        @Override
        public int getSlots() {
            return VISIBLE_SLOTS;
        }

        @Override
        public ItemStack getStackInSlot(int viewSlot) {
            return this.inRange(viewSlot)
                    ? PatternCacheMenu.this.underlying.getStackInSlot(this.underlyingIndex(viewSlot))
                    : ItemStack.EMPTY;
        }

        @Override
        public ItemStack insertItem(int viewSlot, ItemStack stack, boolean simulate) {
            return this.inRange(viewSlot)
                    ? PatternCacheMenu.this.underlying.insertItem(this.underlyingIndex(viewSlot), stack, simulate)
                    : stack;
        }

        @Override
        public ItemStack extractItem(int viewSlot, int amount, boolean simulate) {
            return this.inRange(viewSlot)
                    ? PatternCacheMenu.this.underlying.extractItem(this.underlyingIndex(viewSlot), amount, simulate)
                    : ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int viewSlot) {
            return this.inRange(viewSlot)
                    ? PatternCacheMenu.this.underlying.getSlotLimit(this.underlyingIndex(viewSlot)) : 0;
        }

        @Override
        public boolean isItemValid(int viewSlot, ItemStack stack) {
            return this.inRange(viewSlot)
                    && PatternCacheMenu.this.underlying.isItemValid(this.underlyingIndex(viewSlot), stack);
        }

        @Override
        public void setStackInSlot(int viewSlot, ItemStack stack) {
            if (this.inRange(viewSlot)) {
                PatternCacheMenu.this.underlying.setStackInSlot(this.underlyingIndex(viewSlot), stack);
            }
        }
    }

    /**
     * 可视缓存格：只收"能解码出配方详情"的样板（合成/处理/附属扩展样板），空白样板与普通物品拒绝；
     * 显示替身 = 样板<b>产物</b>物品堆（{@link #getDisplayStack()}——AE2 PatternAccessTerm 的
     * PatternSlot.getDisplayStack 同款语义：渲染走替身、悬停 tooltip/交互走真实样板堆。
     * 替身只在客户端算；按栈实例缓存解码结果，防每帧重复解析样板 NBT）
     */
    public static final class CacheSlot extends SlotItemHandler {

        private final Level level;
        @Nullable
        private ItemStack displayCache;
        @Nullable
        private ItemStack cachedSource;

        CacheSlot(IItemHandlerModifiable view, int index, int x, int y, Level level) {
            super(view, index, x, y);
            this.level = level;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return PatternDetailsHelper.decodePattern(stack, this.level) != null;
        }

        /** 显示替身：样板 → 产物物品堆；null = 无替身（按原样渲染样板纸）。
         *  按栈实例缓存解码结果——同一格每帧重渲染不重复解析样板 NBT */
        @Nullable
        public ItemStack getDisplayStack() {
            this.refreshDisplay();
            return this.displayCache;
        }

        /** 非物品产物键缓存（化学品/流体样板输出）：原样 AEKey 交给 AE2 的
         *  键渲染注册表（AEKeyRendering，AM 给化学品注册的渲染器就是 AE2 自家
         *  终端显示化学品用的那条路，2026-09-19 用户点破"按 shift 能看到为什么不
         *  直接调用"——不再经查看器索引绕路）；与物品替身共用实例失效 */
        @Nullable
        private appeng.api.stacks.AEKey displayKey;

        /** 栈实例变化时重算两种替身（物品/材料共用一个失效点，getter 各自取所需） */
        private void refreshDisplay() {
            ItemStack source = this.getItem();
            if (this.cachedSource == source) {
                return;
            }
            this.cachedSource = source;
            this.displayCache = null;
            this.displayKey = null;
            if (source.isEmpty()) {
                return;
            }
            var details = PatternDetailsHelper.decodePattern(source, this.level);
            var output = details == null ? null : details.getPrimaryOutput();
            if (output == null || output.amount() <= 0) {
                return;
            }
            if (output.what() instanceof AEItemKey key) {
                this.displayCache = key.toStack((int) Math.min(output.amount(), Integer.MAX_VALUE));
            } else {
                this.displayKey = output.what();
            }
        }

        /**
         * 显示替身的<b>原始键</b>形态：样板产物是非物品键（化学品/流体）时给出原样
         * AEKey，屏幕经 AE2 的键渲染注册表（{@code AEKeyRendering.drawInGui}）绘制
         * ——AM 注册的化学品渲染器即 AE2 终端同款，任何已注册键空间天然可用。
         * 物品产物/非样板返回 null（调用方走 {@link #getDisplayStack()}）。
         */
        @Nullable
        public appeng.api.stacks.AEKey getDisplayKey() {
            this.refreshDisplay();
            return this.displayKey;
        }
    }
}

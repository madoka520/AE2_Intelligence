package io.github.madoka520.ae2intelligence.parts;

import appeng.api.networking.GridFlags;
import appeng.api.networking.IGridNodeListener;
import appeng.api.parts.IPartCollisionHelper;
import appeng.api.parts.IPartItem;
import appeng.api.parts.IPartModel;
import appeng.api.storage.IStorageMounts;
import appeng.api.storage.IStorageProvider;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageCells;
import appeng.api.storage.cells.StorageCell;
import appeng.api.util.AECableType;
import appeng.blockentity.inventory.AppEngCellInventory;
import appeng.helpers.IPriorityHost;
import appeng.items.parts.PartModels;
import appeng.parts.AEBasePart;
import appeng.parts.PartModel;
import appeng.util.inv.AppEngInternalInventory;
import appeng.util.inv.filter.IAEItemFilter;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.SmartTreeConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 动态存储分流器（可放置到 AE2 线缆上的部件）：按每种物品在 ME 网络中的<b>当前总量</b>
 * 自动把新进入网络的物品分流到两个存储目标——总量 &lt; 阈值进普通仓，≥ 阈值进批量仓，
 * 目的在于减少低数量物品占用批量存储元件的物品类型名额。全部物品自动适用，无需逐种配置。
 * <p>
 * <b>存储代理方案</b>（AE2 API 没有决定"某次插入落到哪台第三方存储"的钩子——
 * NetworkStorage 按全局优先级遍历，故元件必须放在本部件里）：部件持有两格存储元件
 * （{@link #SLOT_NORMAL} 普通仓 / {@link #SLOT_BULK} 批量仓，任意注册过的元件物品均可），
 * 以 {@link IStorageProvider} 身份挂载<b>单个</b>稳定包装器 {@link SplitterStorage}
 * （插入路由/提取/汇总全在里面），挂载优先级可在界面调整——要拦在网络驱动器之前
 * 就把优先级调得比驱动器高。
 * <p>
 * 行为约束：只决定新入库物品去向，不搬迁已有物品；提取两仓均开放；任一仓装不下时
 * 溢出部分转另一仓、仍未接收的量退还给网络（绝不吞物品）；元件数据仍是 AE2 原生格式
 * （内容存在元件物品上，拆下元件物品随身携带）。
 */
public class PartDynamicStorageSplitter extends AEBasePart
        implements IStorageProvider, IPriorityHost, appeng.util.inv.InternalInventoryHost {

    /** 元件仓位数（普通 + 批量） */
    public static final int CELL_SLOTS = 2;
    /** 普通存储元件槽（总量低于阈值的新物品进这里） */
    public static final int SLOT_NORMAL = 0;
    /** 批量存储元件槽（总量达到阈值的新物品进这里） */
    public static final int SLOT_BULK = 1;

    private static final String TAG_THRESHOLD = "splitter_threshold";
    private static final String TAG_PRIORITY = "priority";
    private static final String TAG_CELLS = "splitter_cells";

    // 在世界里的部件外观（模型 JSON 在 assets/ae2intelligence/models/part/，
    // 注册见 AE2Intelligence 构造器——@PartModels 注解只有 AE2 自家注册管线会扫）
    public static final net.minecraft.resources.ResourceLocation MODEL_BASE =
            AE2Intelligence.id("part/storage_splitter_base");
    public static final net.minecraft.resources.ResourceLocation MODELS_OFF_ID =
            AE2Intelligence.id("part/storage_splitter_off");
    public static final net.minecraft.resources.ResourceLocation MODELS_ON_ID =
            AE2Intelligence.id("part/storage_splitter_on");
    public static final net.minecraft.resources.ResourceLocation MODELS_CHANNEL_ID =
            AE2Intelligence.id("part/storage_splitter_has_channel");

    @PartModels
    public static final IPartModel MODELS_OFF = new PartModel(MODEL_BASE, MODELS_OFF_ID);
    @PartModels
    public static final IPartModel MODELS_ON = new PartModel(MODEL_BASE, MODELS_ON_ID);
    @PartModels
    public static final IPartModel MODELS_HAS_CHANNEL = new PartModel(MODEL_BASE, MODELS_CHANNEL_ID);

    /** 分流阈值（总量 &lt; 阈值 → 普通仓；≥ 阈值 → 批量仓）。初值取全局配置默认，界面可改 */
    private long threshold;
    /** 挂载优先级（同存储总线语义：数值大先接收；要拦在驱动器之前需调高） */
    private int priority;

    /** 两格元件仓（persist-on-access 语义：元件内容写回元件物品由它保证） */
    private final AppEngCellInventory cells;
    /** 当前两仓的元件库存句柄（未装元件 = null；与 cells 的 setHandler 同步维护） */
    private final StorageCell[] handlers = new StorageCell[CELL_SLOTS];
    /** 挂到网络上的稳定路由存储（生命周期与部件相同，换元件不换实例） */
    private final SplitterStorage storage = new SplitterStorage(this);

    private boolean wasOnline = false;

    public PartDynamicStorageSplitter(IPartItem<?> partItem) {
        super(partItem);
        this.threshold = SmartTreeConfig.SPLITTER_DEFAULT_THRESHOLD.get().longValue();
        this.cells = new AppEngCellInventory(this, CELL_SLOTS);
        this.cells.setFilter(new CellSlotFilter());
        getMainNode()
                .addService(IStorageProvider.class, this)
                .setFlags(GridFlags.REQUIRE_CHANNEL)
                .setIdlePowerUsage(1.0);
    }

    // ---------- IStorageProvider：挂载与重挂载 ----------

    /** 挂在任一仓有元件时才向网络提供存储（空部件不参与插入遍历）；优先级同存储总线 */
    @Override
    public void mountInventories(IStorageMounts mounts) {
        if (this.getMainNode().isOnline() && this.hasAnyCell()) {
            mounts.mount(this.storage, this.priority);
        }
    }

    private boolean hasAnyCell() {
        return this.handlers[SLOT_NORMAL] != null || this.handlers[SLOT_BULK] != null;
    }

    @Override
    protected void onMainNodeStateChanged(IGridNodeListener.State reason) {
        super.onMainNodeStateChanged(reason);
        var online = this.getMainNode().isOnline();
        if (online != this.wasOnline) {
            this.wasOnline = online;
            IStorageProvider.requestUpdate(this.getMainNode());
        }
    }

    // ---------- 元件仓生命周期 ----------

    @Override
    public void addToWorld() {
        super.addToWorld();
        if (!this.isClientSide()) {
            this.rebuildHandler(SLOT_NORMAL);
            this.rebuildHandler(SLOT_BULK);
        }
    }

    /** InternalInventoryHost：槽位内容变化（玩家放入/取出元件等）→ 重建该槽元件句柄并重挂载 */
    @Override
    public void onChangeInventory(AppEngInternalInventory inv, int slot) {
        if (slot >= 0 && slot < CELL_SLOTS) {
            this.rebuildHandler(slot);
        }
        // 有无元件影响是否挂载（0↔1 仓边界），统一重挂载（同 DriveBlockEntity）
        IStorageProvider.requestUpdate(this.getMainNode());
    }

    /** InternalInventoryHost：库存变化落盘 */
    @Override
    public void saveChangedInventory(AppEngInternalInventory inv) {
        if (this.getHost() != null) {
            this.getHost().markForSave();
        }
    }

    /** 重建指定槽的元件库存句柄：旧句柄作废（其内容已由 AppEngCellInventory 在
     *  访问前 persist 写回元件物品）、新元件建新句柄、本地总量镜像重算 */
    private void rebuildHandler(int slot) {
        this.handlers[slot] = null;
        this.cells.setHandler(slot, null);
        if (!this.isClientSide()) {
            var stack = this.cells.getStackInSlot(slot);
            if (!stack.isEmpty()) {
                var cell = StorageCells.getCellInventory(stack, this::onCellContentChanged);
                if (cell != null) {
                    this.handlers[slot] = cell;
                    this.cells.setHandler(slot, cell);
                }
            }
        }
        this.storage.rebuildBayTotals(slot);
        this.updateIdlePower();
    }

    /** 元件内容变化（ISaveProvider 回调）：标记宿主落盘（元件内容延后随宿主 NBT 序列化） */
    private void onCellContentChanged() {
        if (this.getHost() != null) {
            this.getHost().markForSave();
        }
    }

    /** 待机功耗 = 部件基线 + 两块元件的空闲功耗（同驱动器口径） */
    private void updateIdlePower() {
        if (this.isClientSide()) {
            return;
        }
        double power = 1.0;
        for (var handler : this.handlers) {
            if (handler != null) {
                power += handler.getIdleDrain();
            }
        }
        this.getMainNode().setIdlePowerUsage(power);
    }

    /** 当前仓位的元件库存句柄（路由存储转发用；未装元件 = null） */
    @Nullable
    public MEStorage cellHandler(int slot) {
        return this.handlers[slot];
    }

    /** 元件仓（界面槽位挂载用；菜单经 toItemHandler 适配器驱动 persist-on-access） */
    public AppEngCellInventory cells() {
        return this.cells;
    }

    /** 指定仓的元件状态（界面状态灯；未装元件 = ABSENT） */
    public appeng.api.storage.cells.CellState cellStatus(int slot) {
        var handler = this.handlers[slot];
        return handler == null ? appeng.api.storage.cells.CellState.ABSENT : handler.getStatus();
    }

    // ---------- 配置（阈值/优先级） ----------

    /** 分流阈值（判定口径：整个 ME 网络该物品总量） */
    public long threshold() {
        return this.threshold;
    }

    /** 设置分流阈值（界面 C2S，服务端钳幅 1..10 亿）；路由读活值，无需重挂载 */
    public void setThreshold(long value) {
        this.threshold = Math.max(1, Math.min(value, 1_000_000_000L));
        if (this.getHost() != null) {
            this.getHost().markForSave();
        }
    }

    @Override
    public int getPriority() {
        return this.priority;
    }

    /** 设置挂载优先级（同存储总线：改了要重挂载，网络里的插入顺序才会变） */
    @Override
    public void setPriority(int newValue) {
        this.priority = newValue;
        if (this.getHost() != null) {
            this.getHost().markForSave();
        }
        IStorageProvider.requestUpdate(this.getMainNode());
    }

    // ---------- 交互与持久化 ----------

    /** 空手右键 → 打开分流器界面（箱子语义：无频道也能开，存储挂载才看在线状态） */
    @Override
    public boolean onUseWithoutItem(Player player, Vec3 pos) {
        if (player instanceof ServerPlayer serverPlayer) {
            var tile = this.getHost().getBlockEntity();
            BlockPos partPos = tile.getBlockPos();
            Direction side = this.getSide();
            serverPlayer.openMenu(new SimpleMenuProvider(
                    (id, inv, p) -> new io.github.madoka520.ae2intelligence.menu.SplitterMenu(
                            id, inv, partPos, side),
                    Component.translatable("gui.ae2intelligence.storage_splitter")),
                    buf -> {
                        buf.writeBlockPos(partPos);
                        buf.writeEnum(side);
                    });
        }
        return true;
    }

    @Override
    public void readFromNBT(CompoundTag data, HolderLookup.Provider registries) {
        super.readFromNBT(data, registries);
        this.priority = data.getInt(TAG_PRIORITY);
        this.threshold = data.contains(TAG_THRESHOLD)
                ? Math.max(1, data.getLong(TAG_THRESHOLD))
                : SmartTreeConfig.SPLITTER_DEFAULT_THRESHOLD.get().longValue();
        // NBT 载入期部件未挂宿主（isClientSide=true 事件被抑制），元件句柄在 addToWorld 重建；
        // 元件仓 NBT 自存（AppEngCellInventory 不带 NBT 方法），空槽不落 tag
        var list = data.getList(TAG_CELLS, net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < CELL_SLOTS; i++) {
            var stack = i < list.size()
                    ? ItemStack.parse(registries, list.getCompound(i)).orElse(ItemStack.EMPTY)
                    : ItemStack.EMPTY;
            this.cells.setItemDirect(i, stack);
        }
    }

    @Override
    public void writeToNBT(CompoundTag data, HolderLookup.Provider registries) {
        super.writeToNBT(data, registries);
        data.putLong(TAG_THRESHOLD, this.threshold);
        data.putInt(TAG_PRIORITY, this.priority);
        // 读栈先 persist：元件内存态内容写回元件物品后再序列化（同 AppEngCellInventory 语义）
        var list = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < CELL_SLOTS; i++) {
            var stack = this.cells.getStackInSlot(i);
            if (!stack.isEmpty()) {
                list.add(stack.save(registries));
            }
        }
        data.put(TAG_CELLS, list);
    }

    // ---------- 部件外观 ----------

    @Override
    public void getBoxes(IPartCollisionHelper bch) {
        bch.addBox(3, 3, 15, 13, 13, 16);
        bch.addBox(2, 2, 14, 14, 14, 15);
        bch.addBox(5, 5, 12, 11, 11, 14);
    }

    @Override
    public float getCableConnectionLength(AECableType cable) {
        return 4;
    }

    @Override
    public IPartModel getStaticModels() {
        if (this.isActive() && this.isPowered()) {
            return MODELS_HAS_CHANNEL;
        } else if (this.isPowered()) {
            return MODELS_ON;
        }
        return MODELS_OFF;
    }

    /** 元件槽过滤：只收 AE2 注册过的存储元件物品（同驱动器口径） */
    private static class CellSlotFilter implements IAEItemFilter {
        @Override
        public boolean allowExtract(appeng.api.inventories.InternalInventory inv, int slot, int amount) {
            return true;
        }

        @Override
        public boolean allowInsert(appeng.api.inventories.InternalInventory inv, int slot, ItemStack stack) {
            return !stack.isEmpty() && StorageCells.isCellHandled(stack);
        }
    }

    // ---------- ISubMenuHost（IPart 继承契约；本部件不嵌入 AE2 子菜单体系，返回主菜单=空操作） ----------

    @Override
    public void returnToMainMenu(Player player, appeng.menu.ISubMenu subMenu) {
    }

    @Override
    public ItemStack getMainMenuIcon() {
        return new ItemStack(this.getPartItem());
    }
}

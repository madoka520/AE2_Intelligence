package io.github.madoka520.ae2intelligence.cell;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.api.storage.cells.CellState;
import appeng.api.storage.cells.ISaveProvider;
import appeng.api.storage.cells.StorageCell;
import appeng.blockentity.storage.IOPortBlockEntity;
import appeng.core.definitions.AEItems;
import appeng.me.cells.BasicCellHandler;
import appeng.me.cells.BasicCellInventory;
import appeng.util.ReadableNumberConverter;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

/**
 * ME 智能存储元件的<b>合并库存</b>（分档家族 16k→256m）：每档是若干 16k 原生元件页
 * （{@link BasicCellInventory}，每页 16384 字节/63 类型/每类型 128 字节）的合并体，
 * 页数随物品档位。页数据以 16k 元件物品堆形态存进本物品的 {@code misc_cell_pages}
 * 组件，AE2 原生 STORAGE_CELL_INV 格式逐页保存，拆下随身携带零丢失；升级走 AE2
 * 原生 {@code ae2:storage_cell_upgrade}（transmuteCopy 保留全部数据组件，页数据
 * 与 Limit 免费搬运）。
 * <p>
 * <b>页懒加载（256m=16384 页的规模前提）</b>：构造期只读组件数据建键→数量镜像
 * （{@code amounts} 全局 + {@code pageAmounts} 逐页，均按需分配），页库存句柄与
 * 页堆首次触碰才创建——空元件近零开销；存储缓存每刻重建的 getAvailableStacks 直接
 * 遍历镜像零构造；persist 对未构造页原样回写存档条目（或共享空模板，序列化按值读）。
 * <p>
 * <b>杂物规则</b>（Limit = 物品网络总量判定线，手持右键可调）：
 * <ul>
 * <li><b>被动入库</b>（普通网络插入）：网络其它存储已有该物品 → 不收；新类型 → 收，
 * 每类型至多 Limit 数量（超出部分流回网络其它存储）。要拦在主存储之前请把所在驱动器
 * 优先级调高。</li>
 * <li><b>IO 端口搬入</b>（元件在端口里、方向=从网络取）：网络总量（含本元件持有）
 * &lt; Limit 的物品才收——把散在主存储里的少量杂物吸进元件。</li>
 * <li><b>IO 端口搬出</b>（方向=清空到网络）：网络总量 ≥ Limit 的物品才放行——杂物
 * 长成主流物品后经端口"毕业"回主存储。</li>
 * </ul>
 * IO 端口方向识别 = 动作源是 IO 端口本机 + 本库存无宿主（端口取元件不传宿主，
 * 挂在驱动器里的元件永远不是端口的直接对象——被网络提取间接触达时不套搬出条件）。
 * <p>
 * <b>网格获取</b>（判定"网络总量"必需——元件库存本身拿不到网格）：从动作源反查——
 * 机器动作者是同网格机器（AEBaseMenu 证实终端玩家动作者也带终端宿主）。解析不到
 * （其它模组裸 PlayerSource 等）→ 开闸兜底：按"网络不存在该物品"处理，物品绝不
 * 因此丢失，只是该次过滤失效。缓存读数被 NetworkStorage 插入循环的递归守卫挡成
 * 空表时（读数 &lt; 本元件自身持有，物理不可能）同样开闸兜底。
 * <p>
 * <b>IO 搬出返回备忘</b>：端口清空方向里网络塞不下的部分会经
 * {@code src.insert} 无返回值检查地塞回本元件——若此时再套搬入条件会吞物品。
 * 以"同刻提取备忘"放行：本刻刚被端口取走的量无条件接回。
 */
public class MiscCellInventory implements StorageCell {

    private final ItemStack stack;
    @Nullable
    private ISaveProvider saveProvider;
    /** 物品实例（页规格来源；非本族物品的防御场景为 null） */
    @Nullable
    private final io.github.madoka520.ae2intelligence.item.SmartStorageCellItem cellItem;
    /** 该档合并页数与类型上限（从物品实例读；页级硬件槽富余供跨页溢出，路由层逻辑封顶） */
    private final int pageCount;
    private final int totalTypes;
    /** 待机功耗随档位阶梯（原生阶梯 256k=2.5 之上外推；页功耗是内部虚构不是页数之和） */
    private final double idleDrain;

    /** 懒加载页库存句柄（null=未触碰；页堆 {@link #pageStacks} 与之同步懒创建） */
    private final BasicCellInventory[] pages;
    private final ItemStack[] pageStacks;
    /** 存档里未动过的原始页条目（未构造页 persist 时原样回写） */
    private final java.util.List<ItemStack> storedPages;
    /** 共享空页模板（未构造且无存档数据的页 persist 时的占位；序列化按值读，共享实例安全） */
    private ItemStack freshTemplate;

    /** 逐页持有镜像（null=该页从未有数据；O(1) 查"哪页持有该键"） */
    private final Object2LongOpenHashMap<AEKey>[] pageAmounts;
    /** 全元件持有镜像（各页合计）——Limit 判定用 */
    private final Object2LongOpenHashMap<AEKey> amounts = new Object2LongOpenHashMap<>();
    private boolean persisted = true;

    // IO 搬出返回备忘（同一服务器刻内：刚被端口提取的量无条件接回，防吞物品）
    @Nullable
    private AEKey memoKey;
    private long memoAmount;
    private int memoTick = -1;

    @SuppressWarnings("unchecked")
    MiscCellInventory(ItemStack stack, @Nullable ISaveProvider saveProvider) {
        this.stack = stack;
        this.saveProvider = saveProvider;
        this.cellItem = stack.getItem() instanceof io.github.madoka520.ae2intelligence.item.SmartStorageCellItem smart
                ? smart
                : null;
        var cellItem = this.cellItem;
        this.pageCount = cellItem != null ? cellItem.pageCount() : 261;
        this.totalTypes = cellItem != null ? cellItem.totalTypes() : 16384;
        this.idleDrain = this.pageCount <= 64 ? 2.5
                : this.pageCount <= 261 ? 3.0
                : this.pageCount <= 1024 ? 3.5
                : this.pageCount <= 4096 ? 4.0 : 4.5;
        this.pages = new BasicCellInventory[this.pageCount];
        this.pageStacks = new ItemStack[this.pageCount];
        this.pageAmounts = new Object2LongOpenHashMap[this.pageCount];
        this.storedPages = stack.getOrDefault(AE2Intelligence.MISC_CELL_PAGES.get(),
                java.util.List.<ItemStack>of());
        // 镜像直接从组件数据建（零页库存构造）：逐页登记、全局合计——只触碰有数据的页
        for (int i = 0; i < this.pageCount && i < this.storedPages.size(); i++) {
            var pageStack = this.storedPages.get(i);
            if (pageStack.isEmpty()) {
                continue;
            }
            var data = pageStack.get(appeng.api.ids.AEComponents.STORAGE_CELL_INV);
            if (data == null || data.isEmpty()) {
                continue;
            }
            var pageMap = this.amountsOf(i);
            for (var genericStack : data) {
                if (genericStack.amount() > 0) {
                    pageMap.put(genericStack.what(), genericStack.amount());
                    this.amounts.mergeLong(genericStack.what(), genericStack.amount(), Long::sum);
                }
            }
        }
    }

    /** 页库存句柄（首次触碰才创建：存档页数据原样搬进全新 16k 页堆——STORAGE_CELL_INV
     *  跨档通用，历史 1k 页无损升级；无存档则全新 16k 元件堆） */
    private BasicCellInventory page(int i) {
        var page = this.pages[i];
        if (page == null) {
            ItemStack pageStack = i < this.storedPages.size() && !this.storedPages.get(i).isEmpty()
                    ? this.storedPages.get(i).copy()
                    : this.freshTemplate().copy();
            this.pageStacks[i] = pageStack;
            page = BasicCellHandler.INSTANCE.getCellInventory(pageStack, this::onPageChanged);
            this.pages[i] = page;
        }
        return page;
    }

    /** 共享空页模板（按需创建一次；页堆各自 copy，模板本身不进库存）——
     *  页元件规格随档位（1k/4k 档用自家规格页，16k 起用 16k 页） */
    private ItemStack freshTemplate() {
        if (this.freshTemplate == null) {
            this.freshTemplate = this.cellItem != null
                    ? new ItemStack(this.cellItem.pageItem())
                    : AEItems.ITEM_CELL_16K.stack();
        }
        return this.freshTemplate;
    }

    /** 逐页镜像（按需分配；空页不占内存——256m 档 16384 页的规模前提） */
    private Object2LongOpenHashMap<AEKey> amountsOf(int i) {
        var map = this.pageAmounts[i];
        if (map == null) {
            map = new Object2LongOpenHashMap<>();
            this.pageAmounts[i] = map;
        }
        return map;
    }

    /** 处理器缓存命中时更新宿主：null 也生效——IO 端口（真持有者，取元件不传宿主）需要
     *  清掉从驱动器带来的旧宿主，否则 ioDirect 判定失效；嵌套元件检查的 null 调用只
     *  作用于"正在被插入"的堆，不可能命中挂载中的堆，洗掉也无碍 */
    void attach(@Nullable ISaveProvider saveProvider) {
        this.saveProvider = saveProvider;
    }

    /** 当前 Limit（活读组件——右键改 Limit 立即生效，无需重建库存；单一实现在物品侧） */
    long threshold() {
        return io.github.madoka520.ae2intelligence.item.SmartStorageCellItem.thresholdOf(this.stack);
    }

    // ---------- StorageCell 合并视图 ----------

    @Override
    public void persist() {
        if (this.persisted) {
            return;
        }
        var list = new java.util.ArrayList<ItemStack>(this.pageCount);
        for (int i = 0; i < this.pageCount; i++) {
            if (this.pages[i] != null) {
                this.pages[i].persist();   // 页内写回页堆（原生 STORAGE_CELL_INV 组件）
                list.add(this.pageStacks[i]);
            } else if (i < this.storedPages.size() && !this.storedPages.get(i).isEmpty()) {
                list.add(this.storedPages.get(i));   // 未动过的页：存档条目原样保留
            } else {
                list.add(this.freshTemplate());      // 空页占位（共享模板，序列化按值读）
            }
        }
        if (this.amounts.isEmpty()) {
            this.stack.remove(AE2Intelligence.MISC_CELL_PAGES.get());
        } else {
            this.stack.set(AE2Intelligence.MISC_CELL_PAGES.get(), list);
        }
        this.persisted = true;
    }

    /** 页内容变化回调（页的 ISaveProvider）：标记整体脏并沿宿主链落盘；
     *  无宿主（IO端口内/预览）→ 立即落盘（同 BasicCellInventory 的 null 宿主语义） */
    private void onPageChanged() {
        this.persisted = false;
        if (this.saveProvider != null) {
            this.saveProvider.saveChanges();
        } else {
            this.persist();
        }
    }

    /** 合并上报：直接遍历镜像——零页库存构造（存储缓存每刻重建走这里，
     *  16k 页规模下不构造任何页） */
    @Override
    public void getAvailableStacks(KeyCounter out) {
        for (int i = 0; i < this.pageCount; i++) {
            var map = this.pageAmounts[i];
            if (map == null) {
                continue;
            }
            for (var entry : map.object2LongEntrySet()) {
                if (entry.getLongValue() > 0) {
                    out.add(entry.getKey(), entry.getLongValue());
                }
            }
        }
    }

    @Override
    public double getIdleDrain() {
        return this.idleDrain;
    }

    @Override
    public CellState getStatus() {
        if (this.amounts.isEmpty()) {
            return CellState.EMPTY;
        }
        // 整元件类型满时按"类型满"口径；未构造页恒可收新类型（空页），不必构造
        if (this.amounts.size() < this.totalTypes) {
            for (int i = 0; i < this.pageCount; i++) {
                if (this.pages[i] == null || this.pages[i].canHoldNewItem()) {
                    return CellState.NOT_EMPTY;
                }
            }
        }
        for (int i = 0; i < this.pageCount; i++) {
            if (this.pages[i] != null && this.pages[i].getRemainingItemCount() > 0) {
                return CellState.TYPES_FULL;
            }
        }
        return CellState.FULL;
    }

    @Override
    public boolean canFitInsideCell() {
        // 非空元件不可嵌套进其它元件（原生元件同语义）
        return this.amounts.isEmpty();
    }

    @Override
    public Component getDescription() {
        return this.stack.getHoverName();
    }

    // ---------- 分流插入 / 条件提取 ----------

    @Override
    public long insert(AEKey what, long amount, Actionable mode, IActionSource source) {
        MEStorage.checkPreconditions(what, amount, mode, source);
        if (amount <= 0) {
            return 0;
        }
        long mine = this.amounts.getLong(what);
        if (this.isIoPortDirect(source)) {
            // 同刻返回备忘：端口搬出时网络塞不下退回的部分无条件接住（返回链不查返回值，拒收=吞物品）
            long returnable = mode == Actionable.MODULATE ? this.consumeMemo(what, amount)
                    : this.peekMemo(what);
            long accepted = 0;
            if (returnable > 0) {
                accepted = this.routeIntoPages(what, returnable, mode, source);
            }
            long remaining = amount - returnable;
            if (remaining > 0) {
                // 主动搬入：网络总量（不含本元件，端口元件不挂载）+ 本元件持有 < Limit 才收；
                // 整元件新类型另受类型上限（已持有的类型加量不受限）
                long total = this.networkTotal(what, source) + mine;
                if (total < this.threshold() && this.canAcceptType(what)) {
                    accepted += this.routeIntoPages(what, remaining, mode, source);
                }
            }
            return accepted;
        }
        // 被动入库：网络其它存储已有该物品 → 不收（判定见 existsElsewhere 的兜底语义）
        if (this.existsElsewhere(what, source, mine)) {
            return 0;
        }
        // 新类型 → 收，每类型至多 Limit 数量（超出部分如实返回，流回网络其它存储）；
        // 整元件新类型另受类型上限（已持有的类型加量不受限）
        long room = this.threshold() - mine;
        if (room <= 0 || !this.canAcceptType(what)) {
            return 0;
        }
        return this.routeIntoPages(what, Math.min(amount, room), mode, source);
    }

    /** 整元件类型上限闸门：该类型已在元件中（加量），或类型数未满（新类型） */
    private boolean canAcceptType(AEKey what) {
        return this.amounts.getLong(what) > 0 || this.amounts.size() < this.totalTypes;
    }

    @Override
    public long extract(AEKey what, long amount, Actionable mode, IActionSource source) {
        MEStorage.checkPreconditions(what, amount, mode, source);
        boolean ioDirect = this.isIoPortDirect(source);
        if (ioDirect) {
            // 主动搬出：网络总量（含本元件持有）≥ Limit 的物品才放行——未达 Limit 的杂物留在元件里
            long total = this.networkTotal(what, source) + this.amounts.getLong(what);
            if (total < this.threshold()) {
                return 0;
            }
        }
        long extracted = 0;
        for (int i = 0; i < this.pageCount && extracted < amount; i++) {
            var map = this.pageAmounts[i];
            if (map == null || map.getLong(what) <= 0) {
                continue;
            }
            long got = this.page(i).extract(what, amount - extracted, mode, source);
            if (got > 0) {
                extracted += got;
                if (mode == Actionable.MODULATE) {
                    this.adjust(i, what, -got);
                }
            }
        }
        if (extracted > 0 && mode == Actionable.MODULATE && ioDirect) {
            this.recordMemo(what, extracted);
        }
        return extracted;
    }

    /** 路由进页：已持有该类型的页优先（类型不分裂），再找有空余的页 */
    private long routeIntoPages(AEKey what, long amount, Actionable mode, IActionSource source) {
        long remaining = amount;
        for (int i = 0; i < this.pageCount && remaining > 0; i++) {
            var map = this.pageAmounts[i];
            if (map == null || map.getLong(what) <= 0) {
                continue;
            }
            long inserted = this.page(i).insert(what, remaining, mode, source);
            if (inserted > 0) {
                remaining -= inserted;
                if (mode == Actionable.MODULATE) {
                    this.adjust(i, what, inserted);
                }
            }
        }
        for (int i = 0; i < this.pageCount && remaining > 0; i++) {
            long inserted = this.page(i).insert(what, remaining, mode, source);
            if (inserted > 0) {
                remaining -= inserted;
                if (mode == Actionable.MODULATE) {
                    this.adjust(i, what, inserted);
                }
            }
        }
        return amount - remaining;
    }

    /** 维护页/全局镜像（MODULATE 后调用；归零移除防无限增长） */
    private void adjust(int page, AEKey what, long delta) {
        var pageMap = this.amountsOf(page);
        pageMap.put(what, pageMap.getLong(what) + delta);
        if (pageMap.getLong(what) <= 0) {
            pageMap.removeLong(what);
        }
        this.amounts.put(what, this.amounts.getLong(what) + delta);
        if (this.amounts.getLong(what) <= 0) {
            this.amounts.removeLong(what);
        }
    }

    // ---------- 条件判定的支撑 ----------

    /** 是否为"IO 端口对端口内本元件"的直接操作：动作者=IO 端口本机 且 本库存无宿主
     *  （驱动器/箱子挂载的元件传宿主——被网络间接触达时不套端口条件） */
    private boolean isIoPortDirect(IActionSource source) {
        if (this.saveProvider != null) {
            return false;
        }
        return source.machine().filter(m -> m instanceof IOPortBlockEntity).isPresent();
    }

    /** 网络其它存储是否已持有该物品（被动入库判定）。解析不到网格 → 开闸兜底
     *  （false=当作不存在：物品不会因判定失败而无处可去）；缓存读数小于本元件自身
     *  持有（挂载中缓存必然包含本元件贡献，小于=被插入循环递归守卫挡成空表）→ 同样开闸 */
    private boolean existsElsewhere(AEKey what, IActionSource source, long mine) {
        long cached = this.networkTotal(what, source);
        if (cached <= 0) {
            return false;   // 含解析不到网格（-1）与被守卫挡成空表（0 < mine 视同未知）
        }
        return cached > mine;
    }

    /** 网络缓存读数（本元件挂载时含本元件持有；解析不到网格返回 -1） */
    private long networkTotal(AEKey what, IActionSource source) {
        var grid = this.gridOf(source);
        if (grid == null) {
            return -1;
        }
        return grid.getStorageService().getCachedInventory().get(what);
    }

    /** 从动作源反查网格：机器动作者（含终端菜单宿主——AEBaseMenu 的 PlayerSource 带 via） */
    @Nullable
    private IGrid gridOf(IActionSource source) {
        return source.machine()
                .map(IActionHost::getActionableNode)
                .map(IGridNode::getGrid)
                .orElse(null);
    }

    // ---------- IO 搬出返回备忘 ----------

    private static int serverTick() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server != null ? server.getTickCount() : -1;
    }

    /** 端口提取发生 → 记录同刻备忘（多次提取累计） */
    private void recordMemo(AEKey what, long amount) {
        int tick = serverTick();
        if (tick < 0) {
            return;
        }
        if (this.memoKey == what && this.memoTick == tick) {
            this.memoAmount += amount;
        } else {
            this.memoKey = what;
            this.memoAmount = amount;
            this.memoTick = tick;
        }
    }

    /** 消耗备忘（MODULATE 实插）：返回可无条件接回的量 */
    private long consumeMemo(AEKey what, long amount) {
        long peeked = this.peekMemo(what);
        if (peeked <= 0) {
            return 0;
        }
        long take = Math.min(amount, peeked);
        this.memoAmount -= take;
        if (this.memoAmount <= 0) {
            this.memoKey = null;
        }
        return take;
    }

    /** 只读备忘（SIMULATE 预演）：同刻同物品才有 */
    private long peekMemo(AEKey what) {
        return this.memoKey == what && this.memoTick == serverTick() ? this.memoAmount : 0;
    }

    /** 数量缩写显示（AE2 终端同款；tooltip/界面共用） */
    public static String formatAmount(long value) {
        return ReadableNumberConverter.format(value, 4);
    }
}

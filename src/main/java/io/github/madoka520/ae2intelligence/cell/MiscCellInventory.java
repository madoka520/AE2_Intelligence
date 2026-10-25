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
import io.github.madoka520.ae2intelligence.SmartTreeConfig;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

/**
 * 杂物存储元件的<b>合并库存</b>：261 个 16k 原生元件（{@link BasicCellInventory}，
 * 每页 16384 字节/63 类型/每类型 128 字节）合并成 4,276,224 字节的单一元件，
 * 整元件类型上限<b>精确 16384</b>（逻辑值，路由层闸门；页级硬件槽 16443 富余供
 * 跨页溢出——AE2 每元件硬钳 63 类型且 63 不整除 16384，任何页数都凑不出恰好
 * 16384，故硬件取 261 页再在路由封顶）。页数据以 16k 元件物品堆形态存进本物品的
 * {@code misc_cell_pages} 组件，AE2 原生 STORAGE_CELL_INV 格式逐页保存，拆下随身
 * 携带零丢失。取 16k 页是用户定稿（2026-10-25"把 1k 原生元件改成 16k 的原生元件
 * 合并"——1k 页单类型只装 8128 个太小）；16k 页单类型 ~13 万个，且阈值 1000 时
 * 16384 槽全部可满额（16384×(128+1000/8)≈4.15M ≤ 4.28M）。
 * <p>
 * <b>杂物规则</b>（阈值 = 物品网络总量判定线，手持右键可调）：
 * <ul>
 * <li><b>被动入库</b>（普通网络插入）：网络其它存储已有该物品 → 不收；新类型 → 收，
 * 每类型至多阈值数量（超出部分流回网络其它存储）。要拦在主存储之前请把所在驱动器
 * 优先级调高。</li>
 * <li><b>IO 端口搬入</b>（元件在端口里、方向=从网络取）：网络总量（含本元件持有）
 * &lt; 阈值的物品才收——把散在主存储里的少量杂物吸进元件。</li>
 * <li><b>IO 端口搬出</b>（方向=清空到网络）：网络总量 ≥ 阈值的物品才放行——杂物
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

    /**
     * 合并页数：261 × 16k 页 = 4,276,224 字节。**类型总上限是逻辑值 16384**——AE2 每个
     * 真元件硬钳 63 类型（BasicCellInventory.MAX_ITEM_TYPES），16384 不能被 63 整除
     * （256 页=16128 差 256 / 260 页=16380 差 4），故取 261 页硬件（16443 个页槽 ≥ 16384）
     * + 路由层整元件类型上限精确 16384（2026-10-25 用户定稿"为什么类型不是16384"）
     */
    static final int PAGE_COUNT = 261;
    /** 类型总上限（逻辑值：插入路由对新类型封顶；页级硬件槽 261×63=16443 略有富余供跨页溢出） */
    public static final int TOTAL_TYPES = 16384;
    /** 字节总预算（261 × 16384） */
    public static final long TOTAL_BYTES = PAGE_COUNT * 16384L;
    /** 整体待机功耗（4M 档位在 AE2 原生阶梯 256k=2.5 之上外推一档，不是 256 页之和——页功耗是内部虚构） */
    private static final double IDLE_DRAIN = 3.0;

    private final ItemStack stack;
    @Nullable
    private ISaveProvider saveProvider;
    private final ItemStack[] pageStacks = new ItemStack[PAGE_COUNT];
    private final BasicCellInventory[] pages = new BasicCellInventory[PAGE_COUNT];
    /** 各页当前持有镜像（AEKey → 数量）——路由"已持有页优先"用，O(1) 查页 */
    private final Object2LongOpenHashMap<AEKey>[] pageAmounts;
    /** 全元件持有镜像（各页合计）——阈值判定用 */
    private final Object2LongOpenHashMap<AEKey> amounts = new Object2LongOpenHashMap<>();
    private boolean persisted = true;

    // IO 搬出返回备忘（同一服务器刻内：刚被端口提取的量无条件接回，防吞物品）
    @Nullable
    private AEKey memoKey;
    private long memoAmount;
    private int memoTick = -1;
    /** IO 端口操作区段标志：期间页变更不通知宿主（宿主可能已过期——元件刚从驱动器
     *  移入端口；对已卸载区块的 BE 触发 blockEntityChanged 有加载区块/崩溃风险），
     *  落盘由端口路径的显式 persist 负责 */
    private boolean ioOperation;

    @SuppressWarnings("unchecked")
    MiscCellInventory(ItemStack stack, @Nullable ISaveProvider saveProvider) {
        this.stack = stack;
        this.saveProvider = saveProvider;
        this.pageAmounts = new Object2LongOpenHashMap[PAGE_COUNT];
        var storedPages = stack.getOrDefault(AE2Intelligence.MISC_CELL_PAGES.get(), java.util.List.<ItemStack>of());
        for (int i = 0; i < PAGE_COUNT; i++) {
            // 页堆统一为全新 16k 元件堆；存档页数据原样搬入（STORAGE_CELL_INV 格式跨档通用——
            // 历史版本的 1k 页无损升级为 16k 页，数据预算只大不小）
            ItemStack pageStack = AEItems.ITEM_CELL_16K.stack();
            if (i < storedPages.size() && !storedPages.get(i).isEmpty()) {
                var data = storedPages.get(i).get(appeng.api.ids.AEComponents.STORAGE_CELL_INV);
                if (data != null && !data.isEmpty()) {
                    pageStack.set(appeng.api.ids.AEComponents.STORAGE_CELL_INV, data);
                }
            }
            this.pageStacks[i] = pageStack;
            this.pageAmounts[i] = new Object2LongOpenHashMap<>();
            this.pages[i] = BasicCellHandler.INSTANCE.getCellInventory(pageStack, this::onPageChanged);
        }
        // 建立镜像（单遍：逐页收集，页镜像 + 全局合计；构造期一次性 O(全部类型)，之后增量维护）
        for (int i = 0; i < PAGE_COUNT; i++) {
            var pageCounter = new KeyCounter();
            this.pages[i].getAvailableStacks(pageCounter);
            for (var entry : pageCounter) {
                if (entry.getLongValue() > 0) {
                    this.pageAmounts[i].put(entry.getKey(), entry.getLongValue());
                    this.amounts.put(entry.getKey(), this.amounts.getLong(entry.getKey()) + entry.getLongValue());
                }
            }
        }
    }

    /** 处理器缓存命中时更新宿主：null 不覆盖——嵌套元件检查/tooltip 也会以 null
     *  取库存（BasicCellInventory.innerInsert 的嵌套防护、客户端 tooltip），把已挂载
     *  元件的宿主洗掉会让驱动器失去落盘回调。IO 端口（真 null 宿主）不依赖宿主链：
     *  端口路径的变更走显式立即落盘。 */
    void attach(@Nullable ISaveProvider saveProvider) {
        if (saveProvider != null) {
            this.saveProvider = saveProvider;
        }
    }

    /** 当前阈值（活读组件——右键改阈值立即生效，无需重建库存） */
    long threshold() {
        Integer value = this.stack.get(AE2Intelligence.MISC_CELL_THRESHOLD.get());
        return value != null ? value : SmartTreeConfig.MISC_CELL_DEFAULT_THRESHOLD.get().longValue();
    }

    // ---------- StorageCell 合并视图 ----------

    @Override
    public void persist() {
        if (this.persisted) {
            return;
        }
        var list = new java.util.ArrayList<ItemStack>(PAGE_COUNT);
        for (int i = 0; i < PAGE_COUNT; i++) {
            this.pages[i].persist();   // 页内写回页堆（原生 STORAGE_CELL_INV 组件）
            list.add(this.pageStacks[i]);
        }
        if (this.amounts.isEmpty()) {
            this.stack.remove(AE2Intelligence.MISC_CELL_PAGES.get());
        } else {
            this.stack.set(AE2Intelligence.MISC_CELL_PAGES.get(), list);
        }
        this.persisted = true;
    }

    /** 页内容变化回调（页的 ISaveProvider）：标记整体脏并沿宿主链落盘；
     *  无宿主（IO端口内/预览）或处于 IO 操作区段 → 立即落盘（端口路径自管落盘） */
    private void onPageChanged() {
        this.persisted = false;
        if (this.saveProvider != null && !this.ioOperation) {
            this.saveProvider.saveChanges();
        } else {
            this.persist();
        }
    }

    @Override
    public void getAvailableStacks(KeyCounter out) {
        for (var page : this.pages) {
            page.getAvailableStacks(out);
        }
    }

    @Override
    public double getIdleDrain() {
        return IDLE_DRAIN;
    }

    @Override
    public CellState getStatus() {
        if (this.amounts.isEmpty()) {
            return CellState.EMPTY;
        }
        // 整元件类型满 16384 时按"类型满"口径（页级 canHoldNewItem 可能仍真——硬件槽 16443 富余）
        if (this.amounts.size() < TOTAL_TYPES) {
            for (var page : this.pages) {
                if (page.canHoldNewItem()) {
                    return CellState.NOT_EMPTY;
                }
            }
        }
        boolean canHoldMoreItems = false;
        for (var page : this.pages) {
            if (page.getRemainingItemCount() > 0) {
                canHoldMoreItems = true;
                break;
            }
        }
        return canHoldMoreItems ? CellState.TYPES_FULL : CellState.FULL;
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
            this.ioOperation = true;
            long accepted = 0;
            try {
                // 同刻返回备忘：端口搬出时网络塞不下退回的部分无条件接住（返回链不查返回值，拒收=吞物品）
                long returnable = mode == Actionable.MODULATE ? this.consumeMemo(what, amount)
                        : this.peekMemo(what);
                if (returnable > 0) {
                    accepted = this.routeIntoPages(what, returnable, mode, source);
                }
                long remaining = amount - returnable;
                if (remaining > 0) {
                    // 主动搬入：网络总量（不含本元件，端口元件不挂载）+ 本元件持有 < 阈值才收；
                    // 整元件新类型另受 16384 逻辑上限（已持有的类型加量不受限）
                    long total = this.networkTotal(what, source) + mine;
                    if (total < this.threshold() && this.canAcceptType(what)) {
                        accepted += this.routeIntoPages(what, remaining, mode, source);
                    }
                }
            } finally {
                this.ioOperation = false;
                if (mode == Actionable.MODULATE && accepted > 0) {
                    this.persist();   // 端口内元件不依赖宿主链——立即落盘保组件新鲜
                }
            }
            return accepted;
        }
        // 被动入库：网络其它存储已有该物品 → 不收（判定见 existsElsewhere 的兜底语义）
        if (this.existsElsewhere(what, source, mine)) {
            return 0;
        }
        // 新类型 → 收，每类型至多阈值数量（超出部分如实返回，流回网络其它存储）；
        // 整元件新类型另受 16384 逻辑上限（已持有的类型加量不受限）
        long room = this.threshold() - mine;
        if (room <= 0 || !this.canAcceptType(what)) {
            return 0;
        }
        return this.routeIntoPages(what, Math.min(amount, room), mode, source);
    }

    /** 整元件类型上限闸门：该类型已在元件中（加量），或类型数未满 16384（新类型） */
    private boolean canAcceptType(AEKey what) {
        return this.amounts.getLong(what) > 0 || this.amounts.size() < TOTAL_TYPES;
    }

    @Override
    public long extract(AEKey what, long amount, Actionable mode, IActionSource source) {
        MEStorage.checkPreconditions(what, amount, mode, source);
        boolean ioDirect = this.isIoPortDirect(source);
        if (ioDirect) {
            // 主动搬出：网络总量（含本元件持有）≥ 阈值的物品才放行——未达阈值的杂物留在元件里
            long total = this.networkTotal(what, source) + this.amounts.getLong(what);
            if (total < this.threshold()) {
                return 0;
            }
        }
        this.ioOperation = ioDirect;
        long extracted = 0;
        try {
            for (int i = 0; i < PAGE_COUNT && extracted < amount; i++) {
                if (this.pageAmounts[i].getLong(what) <= 0) {
                    continue;
                }
                long got = this.pages[i].extract(what, amount - extracted, mode, source);
                if (got > 0) {
                    extracted += got;
                    if (mode == Actionable.MODULATE) {
                        this.adjust(i, what, -got);
                    }
                }
            }
        } finally {
            this.ioOperation = false;
            if (extracted > 0 && mode == Actionable.MODULATE && ioDirect) {
                this.recordMemo(what, extracted);
                this.persist();   // 端口内元件不依赖宿主链——立即落盘保组件新鲜
            }
        }
        return extracted;
    }

    /** 路由进页：已持有该类型的页优先（类型不分裂），再找有空余的页 */
    private long routeIntoPages(AEKey what, long amount, Actionable mode, IActionSource source) {
        long remaining = amount;
        for (int i = 0; i < PAGE_COUNT && remaining > 0; i++) {
            if (this.pageAmounts[i].getLong(what) <= 0) {
                continue;
            }
            long inserted = this.pages[i].insert(what, remaining, mode, source);
            if (inserted > 0) {
                remaining -= inserted;
                if (mode == Actionable.MODULATE) {
                    this.adjust(i, what, inserted);
                }
            }
        }
        for (int i = 0; i < PAGE_COUNT && remaining > 0; i++) {
            long inserted = this.pages[i].insert(what, remaining, mode, source);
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
        var pageMap = this.pageAmounts[page];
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

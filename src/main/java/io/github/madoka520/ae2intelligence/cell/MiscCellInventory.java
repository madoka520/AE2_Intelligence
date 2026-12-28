package io.github.madoka520.ae2intelligence.cell;

import io.github.madoka520.ae2intelligence.core.ModDataComponents;
import appeng.api.config.Actionable;
import com.google.common.collect.MapMaker;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageCells;
import appeng.api.storage.cells.CellState;
import appeng.api.storage.cells.ISaveProvider;
import appeng.api.storage.cells.StorageCell;
import appeng.util.ReadableNumberConverter;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

/**
 * ME 智能存储元件的<b>扁平存储引擎</b>（2026-10-25 用户四轮定稿：弃页合并 → Limit 驱动
 * → 定死 → <b>动态 + 空置锁定</b>——定死版在低 Limit 下浪费物品位（64k 档 Limit 64 时
 * 4096×64=262K 只用掉一半），最终模型把两者合一）：
 * <b>物品位 = 字节 × 8（类型不占字节）；类型上限 = 物品位 ÷ Limit（至少 1，封顶 16,384）；
 * 每种 ≤ Limit；Limit 上调受动态钳幅 maxLimitOf=物品位÷已存类型数（类型上限不得低于
 * 已存类型数，存量永不被设置失效），下调与设 0（清空模式=只出不进）恒可随时改</b>——
 * 空置门禁已被此精确约束取代（误设清空模式直接改回原值即可，无需先清空）。
 * <p>
 * 数据直接用 AE2 原生 {@code STORAGE_CELL_INV} 组件（GenericStack 扁平列表）存在
 * 物品上；旧页合并数据（{@code misc_cell_pages}）读入时自动摊平迁移，persist 时
 * 写扁平并清掉旧组件。容量/类型上限从物品实例读。
 * <p>
 * <b>杂物规则</b>（Limit = 零散/大宗判定线，手持右键可调）：
 * <ul>
 * <li><b>合成链原料一律不收</b>（2026-12-01 定稿）：网络里任何已编码样板的输入物品
 * （含 fuzzy 替代输入）不进本元件——中间产物（如铁精华）直接落主存储，合成链直取，
 * 不在元件与网络间拉锯（键集缓存见 {@link PatternInputs}，被动/IO 搬入两口径同判）。</li>
 * <li><b>被动入库</b>（普通网络插入，单批 = 一次 insert 调用的完整数量）：网络其它存储
 * 已有该物品 → 不收；本批入库后总量（判定基线 = 缓存读数与本元件自身持有取大，+ 本批）
 * &lt; Limit = 零散
 * → 整批收下；一达线 = 大宗 → 整批拒收流去主存储（2026-12-01 用户定稿）。要拦在主存储
 * 之前请把所在驱动器优先级调高。只收物品键（AEItemKey）。</li>
 * <li><b>IO 端口搬入</b>（元件在端口里、方向=从网络取）：网络总量（含本元件持有）
 * &lt; Limit 的物品才收——把散在主存储里的少量杂物吸进元件。</li>
 * <li><b>IO 端口搬出</b>（方向=清空到网络）：网络总量 ≥ Limit 的物品才放行——杂物
 * 长成主流物品后经端口"毕业"回主存储。</li>
 * </ul>
 * IO 端口方向识别 = 动作源是 IO 端口本机 + 本库存无宿主（端口取元件不传宿主，
 * 挂在驱动器里的元件永远不是端口的直接对象——被网络提取间接触达时不套搬出条件）。
 * <p>
 * <b>网格获取</b>（判定"网络总量"必需——元件库存本身拿不到网格）：从动作源反查——
 * 机器动作者是同网格机器（AEBaseMenu 证实终端玩家动作者也带终端宿主）；动作源带不出
 * 网格时退回<b>本元件挂载所在的网络</b>。两边都解析不到 → 开闸兜底：按"网络不存在
 * 该物品"处理，物品绝不因此丢失，只是该次过滤失效。缓存读数被 NetworkStorage 插入
 * 循环的递归守卫挡成空表时只影响"其它存储是否已有"的判定——单批判定的基线另与
 * 本元件自身持有取大（见 insert），元件内每种恒不达 Limit。
 * <p>
 * <b>IO 搬出返回备忘</b>：端口清空方向里网络塞不下的部分会经
 * {@code src.insert} 无返回值检查地塞回本元件——若此时再套搬入条件会吞物品。
 * 以"同刻提取备忘"放行：本刻刚被端口取走的量无条件接回。
 * <p>
 * <b>IO 搬入新类型每刻限流</b>（2026-11-30 服务器看门狗冻结实锤）：端口搬运循环
 * 每搬动一种物品就重扫列表、并对源库存做一次<b>全槽位扫描</b>（存储总线的
 * extractExternal 对每个候选槽 getStackInSlot+copy）。本元件的杂物语义恰好在
 * "每种小数量物品各搬一次"——空元件放进 FILL 端口时，一 tick 内对源里全部
 * ~1500 种小类型各触发一次 O(全槽) 扫描（Ex 端口 5 满速卡预算 65,536 物品/刻），
 * 百万级物品拷贝 + GC 风暴，单刻 60s 被看门狗判死。原生元件最多 63 类型且按
 * 大宗批量搬运，踩不到这个放大器。治理 = 端口主动搬入的<b>新</b>类型每刻至多
 * {@link #IO_NEW_TYPES_PER_TICK} 种（已持有类型的加量不受限——大宗加量每刻
 * 搬动次数天然受预算/数量约束）；1502 种全部吸入摊到 ~47 刻（约 2.4s）完成。
 */
public class MiscCellInventory implements StorageCell {

    /** 每字节物品数（AE2 惯例 8 个/字节——物品位 = 字节 × 8） */
    public static final long ITEMS_PER_BYTE = 8;
    /** 类型上限硬顶（整合包物品种类实际封顶） */
    public static final int TYPE_CAP = 16384;

    private final ItemStack stack;
    @Nullable
    private ISaveProvider saveProvider;
    /** 该档字节预算（从物品实例读；类型上限由 Limit 动态导出——空置时才可改 Limit） */
    private final long totalBytes;

    /** 扁平持有表（AEKey → 数量）——唯一的存储状态 */
    private final Object2LongOpenHashMap<AEKey> amounts = new Object2LongOpenHashMap<>();
    /** 物品总数（增量维护，字节计算 O(1)） */
    private long totalItems;
    private boolean persisted = true;

    // IO 搬出返回备忘（同一服务器刻内：刚被端口提取的量无条件接回，防吞物品）
    @Nullable
    private AEKey memoKey;
    private long memoAmount;
    private int memoTick = -1;

    // IO 限流配额（2026-12-01 多元件审计后改 per-network 共享）：搬入新类型 ≤32 种/刻、
    // 搬出 ≤8 种/刻（搬出依据：满元件清空卡顿实锤，每种搬出=网络侧一次全挂载插入试探，
    // 外部存储如无尽箱是 O(全槽) 暴力；同刻同种批量不受限）。**配额按网络计而非按元件计**
    // ——IO 端口 6 槽全塞智能元件时，按元件计=6×32 种/刻，限流被槽位数打穿、扫描风暴回归；
    // per-network 共享后无论几颗元件，每刻对源库存的试探总次数恒定。weakKeys 随网络回收。
    private static final int IO_NEW_TYPES_PER_TICK = 32;
    private static final int IO_EXTRACT_KINDS_PER_TICK = 8;
    private static final java.util.concurrent.ConcurrentMap<IGrid, IoRateLimit> RATE_LIMITS =
            new MapMaker().weakKeys().concurrencyLevel(1).makeMap();

    /** 交互登记的网络表（weakKeys 随网络回收）：挂载节点反射失败的宿主形态靠它兜底预热——
     *  任何一次插入/提取判定成功解析到的网络都会登记，刻末统一预热（幂等便宜） */
    static final java.util.Set<IGrid> KNOWN_GRIDS =
            java.util.Collections.newSetFromMap(new MapMaker().weakKeys().concurrencyLevel(1).makeMap());

    /** 同一网络的 IO 限流刻内计数（服务器线程独占，按服务器刻滚动清零） */
    private static final class IoRateLimit {
        int tick = -1;
        int newTypes;
        final java.util.Set<AEKey> extractedKinds = new java.util.HashSet<>();
    }

    // 毕业判定缓存：键 → 最近一次判定被拒的刻。端口场景（无宿主）getAvailableStacks 据此
    // 过滤"近期被拒"的类型——否则 AE2 端口每刻对全部持有类型做网络预演试探（每种 O(外部
    // 存储槽数)），大量未达 Limit 的类型搬不动却每刻被白试一遍，是卡顿主力。TTL 后全量
    // 重判（网络变化可能翻转判定）。挂载中元件绝不过滤（终端显示/网络缓存依赖全量）。
    private static final long VERDICT_TTL_TICKS = 100;
    private final Object2LongOpenHashMap<AEKey> rejectedAtTick = new Object2LongOpenHashMap<>();

    /** 无宿主（IO 端口内）变更的待落盘队列——每刻末统一 persist（服务器线程独占；
     *  端口一刻内可达数十次 MODULATE，逐次全量重编码组件是 O(类型数)×次数的浪费） */
    private static final java.util.Set<MiscCellInventory> PENDING_PERSIST = new java.util.HashSet<>();

    MiscCellInventory(ItemStack stack, @Nullable ISaveProvider saveProvider) {
        this.stack = stack;
        this.saveProvider = saveProvider;
        this.mountedNodeRef = resolveMountedNode(saveProvider);
        var cellItem = stack.getItem() instanceof io.github.madoka520.ae2intelligence.cell.SmartStorageCellItem smart
                ? smart
                : null;
        this.totalBytes = cellItem != null ? cellItem.totalBytes() : 4_194_304L;
        this.loadAmounts();
    }

    /**
     * 挂载宿主的网格节点（弱引用——元件随堆移动后旧节点随 BE/grid 回收）。
     * <p>
     * <b>为什么需要它（2026-12-10 用户实锤"放进扩展驱动器后物品无视 Limit 远超"破案）</b>：
     * AE2 驱动器（原版与 ExtendedAE——后者直接继承前者）挂载元件时传入的 {@code ISaveProvider}
     * 是<b>lambda</b>（字节码 {@code invokedynamic saveChanges:(LDriveBlockEntity;)}）——lambda
     * 合成类只实现 ISaveProvider 单方法接口，<b>不是 IActionHost</b>。旧版预热按
     * {@code saveProvider instanceof IActionHost} 反查网格，对驱动器宿主<b>恒 false</b>——
     * 2026-11-30 部署的刻末预热从未执行过（当时实测走了 IO 端口路径，不受守卫坑，未暴露）。
     * 预热失效 → 无 watcher 网络（驱动器网络常态——AE2 刻末只对有存储监控器/满量发射器的
     * 网络重建缓存）缓存恒脏 → 被动插入判定读在 {@code NetworkStorage.insert} 的
     * mountsInUse 守卫窗口内，脏缓存首读触发「clear 后被挡空」的重建 → 网络总量<b>恒读 0</b>
     * → existsElsewhere 恒"网络没有"开闸、单批判定恒"零散"整批收下——每批都收，
     * 持续灌入即远超 Limit。
     * <p>
     * 解法：反射拆 lambda 的捕获字段找回宿主 BE（{@code IGridConnectedBlockEntity}——
     * 驱动器 BE 本身就是 IActionHost）取其节点，挂载当刻即知网络（首窗消除）；
     * 意外宿主形态反射失败 → 返回 null，预热退回交互登记兜底（KNOWN_GRIDS）。
     */
    @Nullable
    private java.lang.ref.WeakReference<IGridNode> mountedNodeRef;

    /** 反射拆挂载宿主：宿主直连 IActionHost 取节点；lambda 宿主遍历捕获字段找网格化 BE */
    @Nullable
    private static java.lang.ref.WeakReference<IGridNode> resolveMountedNode(@Nullable ISaveProvider provider) {
        IGridNode node = null;
        if (provider instanceof IActionHost host) {
            node = host.getActionableNode();
        } else if (provider != null) {
            try {
                for (var field : provider.getClass().getDeclaredFields()) {
                    field.setAccessible(true);
                    if (field.get(provider) instanceof appeng.blockentity.grid.AENetworkedBlockEntity be) {
                        node = be.getActionableNode();
                        break;
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // 意外宿主形态：交给交互登记兜底，不影响挂载
            }
        }
        return node == null ? null : new java.lang.ref.WeakReference<>(node);
    }

    /** 读入扁平 STORAGE_CELL_INV；旧页合并数据（misc_cell_pages）摊平迁移（跨页同键数量求和） */
    private void loadAmounts() {
        var flat = this.stack.get(appeng.api.ids.AEComponents.STORAGE_CELL_INV);
        if (flat != null) {
            for (var genericStack : flat) {
                this.addRaw(genericStack.what(), genericStack.amount());
            }
            return;
        }
        // 旧页格式：逐页摊平（persist 时写扁平并清掉旧组件）
        var pages = this.stack.get(ModDataComponents.MISC_CELL_PAGES.get());
        if (pages != null) {
            for (ItemStack page : pages) {
                var data = page.get(appeng.api.ids.AEComponents.STORAGE_CELL_INV);
                if (data == null) {
                    continue;
                }
                for (var genericStack : data) {
                    this.addRaw(genericStack.what(), genericStack.amount());
                }
            }
        }
    }

    /** 载入用：无符号登记（不 markDirty——载入不算变更） */
    private void addRaw(AEKey what, long amount) {
        if (what == null || amount <= 0) {
            return;
        }
        this.amounts.put(what, this.amounts.getLong(what) + amount);
        this.totalItems += amount;
    }

    /** 处理器缓存命中时更新宿主：null 也生效——IO 端口（真持有者，取元件不传宿主）需要
     *  清掉从驱动器带来的旧宿主，否则 ioDirect 判定失效；嵌套元件检查的 null 调用只
     *  作用于"正在被插入"的堆，不可能命中挂载中的堆，洗掉也无碍。挂载节点随之重解
     *  （驱动器→端口来回移动时旧节点废弃） */
    void attach(@Nullable ISaveProvider saveProvider) {
        this.saveProvider = saveProvider;
        this.mountedNodeRef = resolveMountedNode(saveProvider);
    }

    /** 当前服务器刻（tick；-1=服务器未运行），{@link PatternInputs} 的缓存节流共用 */
    static int serverTick() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server != null ? server.getTickCount() : -1;
    }

    /** 当前 Limit（活读组件——右键改 Limit 立即生效，无需重建库存；单一实现在物品侧） */
    long threshold() {
        return io.github.madoka520.ae2intelligence.cell.SmartStorageCellItem.thresholdOf(this.stack);
    }

    // ---------- Limit 驱动的容量模型 ----------

    /** 物品位（该档能装的总物品数 = 字节 × 8） */
    private long itemSlots() {
        return this.totalBytes * ITEMS_PER_BYTE;
    }

    /** 类型上限 = 物品位 ÷ Limit（至少 1——Limit 高过元件容量时保底能收 1 种；
     *  封顶 16,384）。Limit 仅空置可改（2026-10-25 用户定稿——定死版低 Limit 浪费物品位，
     *  动态版联动反直觉，空置门禁两全：元件存续期间本值稳定不动） */
    public int typeCap() {
        long limit = Math.max(1, this.threshold());
        long cap = this.itemSlots() / limit;
        return (int) Math.max(1, Math.min(cap, TYPE_CAP));
    }

    /** 还能收下多少个该物品：字节兜底收口（正常路径由 Limit×类型上限 保证不越界，
     *  这里防"Limit 调高后老类型按新 Limit 加量"挤爆物品位的边角） */
    private long capacityFor(long amount) {
        long capacity = this.itemSlots() - this.totalItems;
        return Math.min(amount, Math.max(0, capacity));
    }

    // ---------- StorageCell 视图 ----------

    @Override
    public void persist() {
        if (this.persisted) {
            return;
        }
        if (this.amounts.isEmpty()) {
            this.stack.remove(appeng.api.ids.AEComponents.STORAGE_CELL_INV);
        } else {
            var list = new java.util.ArrayList<GenericStack>(this.amounts.size());
            for (var entry : this.amounts.object2LongEntrySet()) {
                if (entry.getLongValue() > 0) {
                    list.add(new GenericStack(entry.getKey(), entry.getLongValue()));
                }
            }
            this.stack.set(appeng.api.ids.AEComponents.STORAGE_CELL_INV, list);
        }
        // 旧页格式组件清理（迁移完成/新元件天然无）
        this.stack.remove(ModDataComponents.MISC_CELL_PAGES.get());
        this.persisted = true;
    }

    /** 变更标记：沿宿主链落盘；无宿主（IO端口内/预览）→ 入待落盘队列，本刻末统一落
     *  （crash 至多丢当刻变更，不劣于原生驱动器的惰性落盘节奏） */
    private void markDirty() {
        this.persisted = false;
        if (this.saveProvider != null) {
            this.saveProvider.saveChanges();
        } else {
            PENDING_PERSIST.add(this);
        }
    }

    /** 每刻末/停服前冲刷待落盘队列（主类构造器注册到 ServerTickEvent.Post 与
     *  ServerStoppingEvent——后者兜底 /stop 流程外的一致性） */
    public static void flushPendingPersists() {
        MiscCellHandler.warmAllNetworkCaches();
        if (PENDING_PERSIST.isEmpty()) {
            return;
        }
        for (var inv : PENDING_PERSIST) {
            inv.persist();
        }
        PENDING_PERSIST.clear();
    }

    /**
     * 刻末安全窗口预热本元件所在网络的存储缓存（由 {@link MiscCellHandler#warmAllNetworkCaches}
     * 逐元件调用）。AE2 的 {@code getCachedInventory()} 是<b>惰性重建</b>：onServerEndTick 只标脏
     * （无 watcher 的网络常态如此——IStorageWatcherNode 仅满量发射器/存储监控器实现，终端不注册），
     * 重建发生在下一次读取。而被动入库判定恰恰读在 {@code NetworkStorage.insert} 的
     * <b>mountsInUse 守卫窗口内</b>——脏状态下的首次读会触发「clear 后被守卫挡空」的重建，
     * 读到恒 0 的空表（2026-11-30 用户实锤"网络已有 64 圆石再放入 64 依旧收 50"；
     * 2026-12-10 再实锤"放进扩展驱动器后物品无视 Limit 远超"——见 {@link #mountedNodeRef}
     * 的完整破案：旧版按 {@code saveProvider instanceof IActionHost} 反查，驱动器宿主是
     * lambda 恒 false，预热从未执行过）。刻末提前重建好，插入路径的读就直接命中
     * 上一刻末的完整表。IO 端口路径不受此坑（其 insert 调用发生在网络 extract 返回之后，
     * 不在守卫窗口内），预热对其无副作用。残余竞态：刻中 mount/unmount 触发的
     * invalidateCache 与同刻插入相撞仍可能读到空表（超窄窗口，可接受）。
     */
    void warmNetworkCache() {
        var grid = this.mountedGrid();
        if (grid == null) {
            return;
        }
        grid.getStorageService().getCachedInventory();
        KNOWN_GRIDS.add(grid);   // 交互登记：反射失败的网络靠它兜底预热
    }

    @Override
    public void getAvailableStacks(KeyCounter out) {
        // 端口上下文（无宿主）：过滤近期被毕业判定拒绝的类型——AE2 端口清空方向的转移循环
        // 每刻对快照里的每条做网络插入预演（外部存储=全槽暴力），未达 Limit 的类型搬不动
        // 却每刻被白试（卡顿主力）。挂载中元件绝不过滤（终端显示/网络缓存依赖全量）。
        boolean portContext = this.saveProvider == null;
        for (var entry : this.amounts.object2LongEntrySet()) {
            if (entry.getLongValue() > 0
                    && (!portContext || !this.recentlyRejected(entry.getKey()))) {
                out.add(entry.getKey(), entry.getLongValue());
            }
        }
    }

    /** 该键是否在 TTL 内被毕业判定拒绝过（过期即出缓存，下一刻重新暴露重判） */
    private boolean recentlyRejected(AEKey what) {
        long at = this.rejectedAtTick.getLong(what);
        if (at == 0) {
            return false;
        }
        if (serverTick() - at > VERDICT_TTL_TICKS) {
            this.rejectedAtTick.removeLong(what);
            return false;
        }
        return true;
    }

    @Override
    public double getIdleDrain() {
        // 待机功耗随档位阶梯（原生阶梯上下衔接外推）
        if (this.totalBytes <= 1024) {
            return 1.0;
        } else if (this.totalBytes <= 4096) {
            return 1.5;
        } else if (this.totalBytes <= 16384) {
            return 2.0;
        } else if (this.totalBytes <= 65536) {
            return 2.5;
        } else if (this.totalBytes <= 262144) {
            return 3.0;
        } else if (this.totalBytes <= 1048576) {
            return 3.5;
        } else if (this.totalBytes <= 4194304) {
            return 4.0;
        }
        return 4.5;
    }

    @Override
    public CellState getStatus() {
        if (this.amounts.isEmpty()) {
            return CellState.EMPTY;
        }
        // 清空模式（Limit=0）：一律不收——按已满口径亮灯，提示玩家这是"只出不进"态
        if (this.threshold() <= 0) {
            return CellState.FULL;
        }
        if (this.totalItems >= this.itemSlots()) {
            return CellState.FULL;   // 物品位耗尽
        }
        if (this.amounts.size() < this.typeCap()) {
            return CellState.NOT_EMPTY;   // 还能收新类型
        }
        // 类型满：任一类型未到 Limit 仍可加量
        long limit = this.threshold();
        for (var amount : this.amounts.values()) {
            if (amount < limit) {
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
        if (amount <= 0 || !(what instanceof AEItemKey)) {
            return 0;   // 物品元件：只收物品键（与页引擎时代的物品元件语义一致）
        }
        long mine = this.amounts.getLong(what);
        if (this.isIoPortDirect(source)) {
            // 同刻返回备忘：端口搬出时网络塞不下退回的部分无条件接住（返回链不查返回值，拒收=吞物品）
            long returnable = mode == Actionable.MODULATE ? this.consumeMemo(what, amount)
                    : this.peekMemo(what);
            long accepted = 0;
            if (returnable > 0) {
                accepted = this.store(what, returnable, mode);
            }
            long remaining = amount - returnable;
            if (remaining > 0) {
                var grid = this.gridOf(source);
                // 合成链原料不收（与被动入库同口径，见 PatternInputs——端口搬运同样不碰样板输入）
                if (PatternInputs.isPatternInput(grid, what)) {
                    return accepted;
                }
                // 主动搬入：网络总量（不含本元件，端口元件不挂载）+ 本元件持有 < Limit 才收；
                // 整元件新类型另受类型上限（已持有的类型加量不受限）。新类型先过每刻限流闸
                // （per-network 配额——多颗元件共享，见 RATE_LIMITS；闸门放最前，被限的候选
                // 连网络读数都不必做），计数只在实际入库（MODULATE 且收到量）时增加——
                // SIMULATE 通过则其后同刻同类型的 MODULATE 必然通过（单线程顺序，闸门状态
                // 在两调用间不变），不会出现"预演放行→真实拒收→物品被端口抽回网络"的弹跳。
                boolean newType = mine <= 0;
                if ((mine > 0 || ioNewTypeBudgetLeft(grid))
                        && this.networkTotal(what, source) + mine < this.threshold()
                        && this.canAcceptType(what) && !this.isNonEmptyCell(what)) {
                    long got = this.store(what, remaining, mode);
                    accepted += got;
                    if (newType && got > 0 && mode == Actionable.MODULATE) {
                        countIoNewType(grid);
                    }
                }
            }
            return accepted;
        }
        // 被动入库：合成链原料不收（网络任何已编码样板的输入物品——2026-12-01 用户场景定稿：
        // 铁精华持续少量进网络被杂物元件反复吸走、自动合成又从元件取走，来回拉锯闪烁；
        // 有样板在用的东西是原料不是杂物，直接落主存储让合成链直取。键集缓存见 PatternInputs）。
        if (PatternInputs.isPatternInput(this.gridOf(source), what)) {
            return 0;
        }
        // 网络其它存储已有该物品 → 不收（判定读数的正确性由刻末缓存预热保障，
        // 见 warmNetworkCache——2026-11-30 用户实锤"网络已有 64 再放入 64 依旧收 50"即读数
        // 被 mountsInUse 守卫挡成空表所致）。
        if (this.existsElsewhere(what, source, mine)) {
            return 0;
        }
        // 零散/大宗单批判定（2026-12-01 用户确认"shift 存一组=单次 insert(amount=整组)"后定稿：
        // 本批入库后总量达到 Limit = 大宗物品 → 整批拒收流去主存储；未达线 = 零散 → 整批收下）。
        // 两条线任一达到即拒：
        // ① 元件自身的账——元件内已有的 + 本批达到 Limit。只看本元件自己的持有，不依赖任何
        //    外部读数（2026-12-24 用户实锤"元件内已超过 1000 还继续进"：此前只认网络缓存读数，
        //    读数读不到时——动作源带不出网格为 -1、读在 NetworkStorage.insert 守卫窗口内被挡成
        //    空表为 0——判定退化成"单批<Limit 就收"，元件内数量无限增长）；
        // ② 其它存储里的存量同样计入（网络缓存读数，已含本元件持有；解析不到 = -1 时此线不生效）。
        // 通过判定必有 amount < Limit − mine，元件内每种恒不达线。分批入口（漏斗逐个）在跨线批上
        // 仍会分裂，流式插入无全局视野，IO 搬出方向可腾退。
        long limit = this.threshold();
        if (mine + amount >= limit || this.networkTotal(what, source) + amount >= limit
                || !this.canAcceptType(what) || this.isNonEmptyCell(what)) {
            return 0;
        }
        return this.store(what, amount, mode);
    }

    /** 实际入库：物品位兜底收口 + 记账（Limit/类型闸门在调用侧已过） */
    private long store(AEKey what, long amount, Actionable mode) {
        long accepted = this.capacityFor(amount);
        if (accepted > 0 && mode == Actionable.MODULATE) {
            this.amounts.put(what, this.amounts.getLong(what) + accepted);
            this.totalItems += accepted;
            this.markDirty();
        }
        return accepted;
    }

    /** 整元件类型上限闸门：该类型已在元件中（加量），或类型数未满导出上限（新类型） */
    private boolean canAcceptType(AEKey what) {
        return this.amounts.getLong(what) > 0 || this.amounts.size() < this.typeCap();
    }

    /**
     * 非空存储元件不可嵌套入库（原生元件同语义——BasicCellInventory.innerInsert 同款守卫）：
     * 元件物品自带 STORAGE_CELL_INV 组件，嵌套入库 = 组件规模炸弹。空元件仍可入库
     * （canFitInsideCell=true）。备忘返回路径不受此守卫——历史数据里已嵌套的元件必须允许取出回流。
     * <p>
     * 2026-11-30 崩服复盘勘误：首轮诊断曾把「箱内非空元件被逐件搬入」当作看门狗冻结的根因，
     * 补上本守卫后依旧冻结——实锤真正根因是<b>小类型风暴</b>（见类注释：每种小数量物品各触发
     * 一次源库存全槽扫描，空元件一 tick 吸干全箱 ~1500 种），由 IO 搬入新类型每刻限流治理。
     * 本守卫作为防御保留。
     */
    private boolean isNonEmptyCell(AEKey what) {
        if (!(what instanceof AEItemKey itemKey)) {
            return false;
        }
        // 自家元件快路径：键上组件只读判空——O(1) 且零拷贝（getReadOnlyStack 返回内部堆，约定不可变）。
        // 走通用路径则是 toStack 整体拷贝组件 + StorageCells.getCellInventory 为临时堆全量装载
        // amounts——满元件 = O(类型数)，网络里流动的元件物品每判定一次就全量装载一次（2026-11-30
        // 复盘顺手加固：守卫语义不变，只消判定成本）。判空方向偏保守（误判非空=拒收嵌套，安全侧）。
        if (itemKey.getItem() instanceof io.github.madoka520.ae2intelligence.cell.SmartStorageCellItem) {
            var stack = itemKey.getReadOnlyStack();
            var flat = stack.get(appeng.api.ids.AEComponents.STORAGE_CELL_INV);
            if (flat != null && !flat.isEmpty()) {
                return true;
            }
            var pages = stack.get(ModDataComponents.MISC_CELL_PAGES.get());
            return pages != null && !pages.isEmpty();
        }
        var stack = itemKey.toStack();
        var cellInv = StorageCells.getCellInventory(stack, null);
        return cellInv != null && !cellInv.canFitInsideCell();
    }

    @Override
    public long extract(AEKey what, long amount, Actionable mode, IActionSource source) {
        MEStorage.checkPreconditions(what, amount, mode, source);
        boolean ioDirect = this.isIoPortDirect(source);
        if (ioDirect) {
            // 主动搬出：网络总量（含本元件持有）≥ Limit 的物品才放行——未达 Limit 的杂物留在元件里。
            // 判定结果写入毕业缓存（拒绝记时刻/TTL，放行即出缓存），供端口场景 getAvailableStacks
            // 过滤，防端口每刻对搬不动的类型做网络预演白试（见 rejectedAtTick 注释）
            long total = this.networkTotal(what, source) + this.amounts.getLong(what);
            if (total < this.threshold()) {
                this.rejectedAtTick.put(what, Math.max(0, serverTick()));
                return 0;
            }
            this.rejectedAtTick.removeLong(what);
            // 每刻搬出种数限流（大宗同种批量不受限；per-network 配额——多颗元件共享，
            // 见 RATE_LIMITS 注释）
            if (mode == Actionable.MODULATE && !extractKindAllowed(this.gridOf(source), what)) {
                return 0;
            }
        }
        long current = this.amounts.getLong(what);
        if (current <= 0) {
            return 0;
        }
        long taken = Math.min(amount, current);
        if (mode == Actionable.MODULATE) {
            if (taken >= current) {
                this.amounts.removeLong(what);
            } else {
                this.amounts.put(what, current - taken);
            }
            this.totalItems -= taken;
            this.markDirty();
        }
        if (taken > 0 && mode == Actionable.MODULATE && ioDirect) {
            this.recordMemo(what, taken);
        }
        return taken;
    }

    // ---------- 条件判定的支撑 ----------

    /** 是否为"IO 端口对端口内本元件"的直接操作：动作者=IO 端口本机 且 本库存无宿主
     *  （驱动器/箱子挂载的元件传宿主——被网络间接触达时不套端口条件） */
    private boolean isIoPortDirect(IActionSource source) {
        if (this.saveProvider != null) {
            return false;
        }
        return source.machine().filter(m -> m instanceof appeng.blockentity.storage.IOPortBlockEntity).isPresent();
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

    /** 网络缓存读数（本元件挂载时含本元件持有；解析不到网格返回 -1）。
     *  MEGA 在场时走<b>链感知</b>：物品在压缩链上时按本物品单位换算整条链各形态的展示量之和
     *  （大宗元件上报余数分配——低档形态展示量恒小于档位倍率而真实存量全在高档，单键读数
     *  会把大宗物品的低档形态误判成零散收进元件；2026-12-01 用户实锤铁锭/铁粒被误导入） */
    private long networkTotal(AEKey what, IActionSource source) {
        var grid = this.gridOf(source);
        if (grid == null) {
            return -1;
        }
        var cached = grid.getStorageService().getCachedInventory();
        if (what instanceof AEItemKey itemKey) {
            return io.github.madoka520.ae2intelligence.compat.MegaCompatibility
                    .chainAwareTotal(itemKey, cached);
        }
        return cached.get(what);
    }

    /**
     * 从动作源反查网格：机器动作者（含终端菜单宿主——AEBaseMenu 的 PlayerSource 带 via）。
     * 动作源带不出网格时（AE2 自家的<b>无线终端</b>存入用的就是不带宿主的
     * {@code new PlayerSource(player)}——WirelessTerminalMenuHost；另有其它模组的裸动作源，
     * 例如管道不经网络直接灌进 ME 箱子里的元件）退回<b>本元件挂载所在的网络</b>：元件装在哪，
     * "网络总量"就是哪的。解析成功顺带登记进 KNOWN_GRIDS（刻末兜底预热用，O(1)）
     */
    @Nullable
    private IGrid gridOf(IActionSource source) {
        var grid = source.machine()
                .map(IActionHost::getActionableNode)
                .map(IGridNode::getGrid)
                .orElse(null);
        if (grid == null) {
            grid = this.mountedGrid();
        }
        if (grid != null) {
            KNOWN_GRIDS.add(grid);
        }
        return grid;
    }

    /** 本元件挂载宿主所在的网络：宿主直连 IActionHost 取节点；驱动器的 lambda 宿主走反射拆出
     *  的挂载节点（见 {@link #mountedNodeRef}）。端口内/预览等无宿主形态 = null */
    @Nullable
    private IGrid mountedGrid() {
        IGridNode node = null;
        if (this.saveProvider instanceof IActionHost host) {
            node = host.getActionableNode();
        }
        if (node == null && this.mountedNodeRef != null) {
            node = this.mountedNodeRef.get();
        }
        return node == null ? null : node.getGrid();
    }

    // ---------- IO 搬出返回备忘 ----------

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

    // ---------- IO 限流（per-network 配额，见 RATE_LIMITS 注释） ----------

    /** 取网络配额（解析不到网格返回 null=不限流，与其它兜底同向） */
    @Nullable
    private static IoRateLimit rateLimitOf(@Nullable IGrid grid) {
        if (grid == null) {
            return null;
        }
        return RATE_LIMITS.computeIfAbsent(grid, g -> new IoRateLimit());
    }

    private static void syncLimit(IoRateLimit limit) {
        int tick = serverTick();
        if (tick != limit.tick) {
            limit.tick = tick;
            limit.newTypes = 0;
            limit.extractedKinds.clear();
        }
    }

    /** 搬出种数闸门：本刻已搬过同种恒放行（批量），新种至多 K 种（网络共享配额） */
    private static boolean extractKindAllowed(@Nullable IGrid grid, AEKey what) {
        var limit = rateLimitOf(grid);
        if (limit == null) {
            return true;
        }
        syncLimit(limit);
        if (limit.extractedKinds.contains(what)) {
            return true;
        }
        if (limit.extractedKinds.size() >= IO_EXTRACT_KINDS_PER_TICK) {
            return false;
        }
        limit.extractedKinds.add(what);
        return true;
    }

    /** 新类型闸门（只查不计数——计数见 {@link #countIoNewType}；网络共享配额） */
    private static boolean ioNewTypeBudgetLeft(@Nullable IGrid grid) {
        var limit = rateLimitOf(grid);
        if (limit == null) {
            return true;
        }
        syncLimit(limit);
        return limit.newTypes < IO_NEW_TYPES_PER_TICK;
    }

    /** 实际收入一个新类型 → 计数（网络共享配额） */
    private static void countIoNewType(@Nullable IGrid grid) {
        var limit = rateLimitOf(grid);
        if (limit == null) {
            return;
        }
        syncLimit(limit);
        limit.newTypes++;
    }

    /** 数量缩写显示（AE2 终端同款；tooltip/界面共用） */
    public static String formatAmount(long value) {
        return ReadableNumberConverter.format(value, 4);
    }
}

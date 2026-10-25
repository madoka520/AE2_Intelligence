package io.github.madoka520.ae2intelligence.parts;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.network.chat.Component;

/**
 * 分流路由存储：挂在网络上的<b>稳定包装器</b> {@link MEStorage}——
 * AE2 的插入链路（NetworkStorage）按优先级遍历挂载库存，没有"按物品选存储"的钩子，
 * 因此分流器自己持有两格存储元件（普通仓/批量仓），在 insert 里按网络总量决定去向。
 * <p>
 * 挂载对象生命周期与部件相同（换元件/换阈值<b>永不重挂载</b>——存储缓存每刻惰性重建
 * 自动感知内容变化；只有优先级/在线状态变化才 requestUpdate，与 StorageBusPart 的
 * 稳定 handler 同款模式）。总量判定 = max(网络缓存, 本地两仓镜像)：
 * 网络缓存在 NetworkStorage 插入循环内被 {@code mountsInUse} 递归守卫挡成空表时
 * （StorageService.updateCachedStacks 源码实证），本地镜像兜底；本地镜像在每次
 * MODULATE 后增量更新，同一刻内的连续插入也自洽（第二次插入能看到第一次的量）。
 * <p>
 * 溢出策略（不吞物品）：目标仓装不下的部分先转另一仓兜底，仍未接收的量如实返回
 * （由 NetworkStorage 继续流向低优先级存储，最终退还给插入方）。
 */
class SplitterStorage implements MEStorage {

    private final PartDynamicStorageSplitter part;

    /** 两仓各自的本地总量镜像（AEKey → 数量）：MODULATE 增量维护，换元件时整体重算 */
    private final Object2LongOpenHashMap<AEKey>[] bayTotals;

    @SuppressWarnings("unchecked")
    SplitterStorage(PartDynamicStorageSplitter part) {
        this.part = part;
        this.bayTotals = new Object2LongOpenHashMap[PartDynamicStorageSplitter.CELL_SLOTS];
        for (int i = 0; i < this.bayTotals.length; i++) {
            this.bayTotals[i] = new Object2LongOpenHashMap<>();
        }
    }

    /** 当前仓位的元件库存（未装元件 = null，路由时按空仓处理） */
    private MEStorage bay(int slot) {
        return this.part.cellHandler(slot);
    }

    /**
     * 分流插入：总量 &lt; 阈值 → 普通仓（补到阈值为止），超出部分 → 批量仓；
     * 总量 ≥ 阈值 → 全部批量仓。单次插入即可跨阈值（900+500 = 100 进普通、400 进批量），
     * 阈值切换不存在"卡在中间"的状态。
     */
    @Override
    public long insert(AEKey what, long amount, Actionable mode, IActionSource source) {
        MEStorage.checkPreconditions(what, amount, mode, source);
        var normal = this.bay(PartDynamicStorageSplitter.SLOT_NORMAL);
        var bulk = this.bay(PartDynamicStorageSplitter.SLOT_BULK);
        if (normal == null && bulk == null) {
            return 0;
        }
        long total = this.totalOf(what);
        long threshold = this.part.threshold();
        long toNormal = total >= threshold ? 0 : Math.min(amount, threshold - total);
        long toBulk = amount - toNormal;
        long accepted = 0;
        // 1) 普通仓额度（低于阈值的部分）：装不下的并入批量额度
        if (toNormal > 0) {
            if (normal != null) {
                long inserted = normal.insert(what, toNormal, mode, source);
                accepted += inserted;
                this.record(PartDynamicStorageSplitter.SLOT_NORMAL, what, inserted, mode);
                toBulk += toNormal - inserted;
            } else {
                toBulk += toNormal;   // 没装普通元件：全部额度让给批量仓
            }
        }
        // 2) 批量仓额度：装不下的再回普通仓兜底（不吞物品）
        if (toBulk > 0 && bulk != null) {
            long inserted = bulk.insert(what, toBulk, mode, source);
            accepted += inserted;
            this.record(PartDynamicStorageSplitter.SLOT_BULK, what, inserted, mode);
            long left = toBulk - inserted;
            if (left > 0 && normal != null) {
                long fallback = normal.insert(what, left, mode, source);
                accepted += fallback;
                this.record(PartDynamicStorageSplitter.SLOT_NORMAL, what, fallback, mode);
            }
        }
        // 3) 没装批量元件：批量额度整体回普通仓兜底
        if (toBulk > 0 && bulk == null && normal != null) {
            long inserted = normal.insert(what, toBulk, mode, source);
            accepted += inserted;
            this.record(PartDynamicStorageSplitter.SLOT_NORMAL, what, inserted, mode);
        }
        return accepted;
    }

    /** 提取：两仓都开放（普通仓先、批量仓补足——对玩家只是网络里的一份总量） */
    @Override
    public long extract(AEKey what, long amount, Actionable mode, IActionSource source) {
        MEStorage.checkPreconditions(what, amount, mode, source);
        long extracted = 0;
        var normal = this.bay(PartDynamicStorageSplitter.SLOT_NORMAL);
        var bulk = this.bay(PartDynamicStorageSplitter.SLOT_BULK);
        if (normal != null) {
            extracted += normal.extract(what, amount, mode, source);
            this.record(PartDynamicStorageSplitter.SLOT_NORMAL, what, -extracted, mode);
        }
        if (extracted < amount && bulk != null) {
            long got = bulk.extract(what, amount - extracted, mode, source);
            extracted += got;
            this.record(PartDynamicStorageSplitter.SLOT_BULK, what, -got, mode);
        }
        return extracted;
    }

    /** 两仓合并上报（存储缓存按网络全部挂载库存自动汇总——同一物品跨仓数量正确合计） */
    @Override
    public void getAvailableStacks(KeyCounter out) {
        for (int slot = 0; slot < PartDynamicStorageSplitter.CELL_SLOTS; slot++) {
            var bay = this.bay(slot);
            if (bay != null) {
                bay.getAvailableStacks(out);
            }
        }
    }

    /** 任一仓已持有该物品时优先接收（对齐 AE2 存储元件语义：已有的堆优先收纳，
     *  同优先级下与其它存储竞争时不被"未持有者"抢先） */
    @Override
    public boolean isPreferredStorageFor(AEKey what, IActionSource source) {
        return this.bayTotals[0].getLong(what) > 0 || this.bayTotals[1].getLong(what) > 0;
    }

    @Override
    public Component getDescription() {
        return Component.translatable("gui.ae2intelligence.storage_splitter");
    }

    /** 判定用总量 = max(网络缓存读数, 本地两仓镜像)——镜像恒 ≤ 真实网络总量，
     *  读数比镜像小只可能是缓存在插入循环内被递归守卫挡成空表，取镜像兜底 */
    private long totalOf(AEKey key) {
        long cached = 0;
        var grid = this.part.getMainNode().getGrid();
        if (grid != null) {
            cached = grid.getStorageService().getCachedInventory().get(key);
        }
        return Math.max(cached,
                this.bayTotals[0].getLong(key) + this.bayTotals[1].getLong(key));
    }

    /** MODULATE 变更写入本地镜像（归零移除防无限增长） */
    private void record(int slot, AEKey what, long delta, Actionable mode) {
        if (mode != Actionable.MODULATE || delta == 0) {
            return;
        }
        var map = this.bayTotals[slot];
        map.put(what, map.getLong(what) + delta);
        if (map.getLong(what) <= 0) {
            map.removeLong(what);
        }
    }

    /** 该仓元件更换后重算镜像（在部件重建元件库存句柄时调用；O(元件内类型数)，仅换元件时发生） */
    void rebuildBayTotals(int slot) {
        var map = this.bayTotals[slot];
        map.clear();
        var bay = this.bay(slot);
        if (bay != null) {
            var counter = new KeyCounter();
            bay.getAvailableStacks(counter);
            for (var entry : counter) {
                if (entry.getLongValue() > 0) {
                    map.put(entry.getKey(), entry.getLongValue());
                }
            }
        }
    }
}

package io.github.madoka520.ae2intelligence.cell;

import java.util.HashSet;
import java.util.Set;

import com.google.common.collect.MapMaker;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import org.jetbrains.annotations.Nullable;

/**
 * 网络样板输入键集缓存：杂物元件的"合成链原料不收"判定（2026-12-01 用户场景定稿：
 * 铁精华持续少量进网络→被杂物元件反复吸走→自动合成又从元件取走→来回拉锯闪烁——
 * 中间产物是合成链原料不是杂物）。判定语义：<b>网络里任何已编码样板的输入物品（含
 * fuzzy 替代输入）一律不收</b>——样板来源两路：样板供应器（ICraftingProvider）与
 * <b>分子装配室自带样板槽</b>（装配室不是供应器、网络样板索引看不见它的槽，但槽内样板
 * 在被真实使用，其输入同样是合成链原料——2026-12-01 用户实锤"铁精华→铁样板插在装配室
 * 里，铁精华照旧被杂物元件收走"）。让其直接落主存储，合成链直取、稳定无抖动。
 * <p>
 * 键集按网络缓存（weakKeys——网格消亡即可回收），<b>惰性重建</b>：判定时距上次
 * 构建超过 {@link #REFRESH_TICKS} 才重建（新编码样板对判定的生效延迟 ≤5 秒）。
 * 重建只遍历 pattern 列表与装配室节点（纯内存读，不触网络存储），不在 NetworkStorage 的
 * mountsInUse 守卫路径上，插入中调用安全。解析不到网格 → 视为无样板（开闸，
 * 物品绝不因判定失败而无去处）。
 */
final class PatternInputs {

    /** 键集重建间隔（tick）——新编码样板生效延迟上限 5 秒 */
    private static final long REFRESH_TICKS = 100;

    private static final java.util.concurrent.ConcurrentMap<IGrid, Entry> CACHE =
            new MapMaker().weakKeys().concurrencyLevel(1).makeMap();

    private record Entry(Set<AEKey> inputs, long builtAtTick) {
    }

    private PatternInputs() {
    }

    /** 该物品是否为网络里任何已编码样板的输入（含 fuzzy 替代输入） */
    static boolean isPatternInput(@Nullable IGrid grid, AEKey what) {
        if (grid == null) {
            return false;
        }
        long tick = MiscCellInventory.serverTick();
        var entry = CACHE.get(grid);
        if (entry == null || tick - entry.builtAtTick() > REFRESH_TICKS) {
            entry = build(grid, tick);
            CACHE.put(grid, entry);
        }
        return entry.inputs().contains(what);
    }

    /** 全量重建：遍历网络全部节点的样板供应，收集所有输入键 */
    private static Entry build(IGrid grid, long tick) {
        Set<AEKey> inputs = new HashSet<>();
        for (IGridNode node : grid.getNodes()) {
            var provider = node.getService(ICraftingProvider.class);
            if (provider == null) {
                continue;
            }
            for (IPatternDetails pattern : provider.getAvailablePatterns()) {
                collectInputs(pattern, inputs);
            }
        }
        // 分子装配室自带样板槽：装配室不是 ICraftingProvider（网络样板索引看不见它的槽，
        // 2026-10-18 实证），但槽内样板在被真实使用（网络推单执行/手动喂料都算）——其输入
        // 同样是合成链原料（2026-12-01 用户实锤"铁精华→铁样板插在装配室里，铁精华照旧被
        // 杂物元件收走"）。getCurrentPattern 服务端返回缓存计划，零解码成本。
        for (IGridNode node : grid.getMachineNodes(
                appeng.blockentity.crafting.MolecularAssemblerBlockEntity.class)) {
            if (!(node.getOwner() instanceof appeng.blockentity.crafting.MolecularAssemblerBlockEntity assembler)) {
                continue;
            }
            var pattern = assembler.getCurrentPattern();
            if (pattern != null) {
                collectInputs(pattern, inputs);
            }
        }
        return new Entry(inputs, tick);
    }

    /** 收集一条样板的全部输入键（含 fuzzy 替代输入） */
    private static void collectInputs(IPatternDetails pattern, Set<AEKey> out) {
        for (var input : pattern.getInputs()) {
            for (GenericStack possible : input.getPossibleInputs()) {
                if (possible != null && possible.what() != null) {
                    out.add(possible.what());
                }
            }
        }
    }
}

package io.github.madoka520.ae2intelligence.cell;

import com.google.common.collect.MapMaker;
import appeng.api.storage.StorageCells;
import appeng.api.storage.cells.ICellHandler;
import appeng.api.storage.cells.ISaveProvider;
import appeng.api.storage.cells.StorageCell;
import io.github.madoka520.ae2intelligence.item.SmartStorageCellItem;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 杂物存储元件的元件处理器（{@link StorageCells#addCellHandler} 登记，主类
 * FMLCommonSetupEvent 注册）：认领本模组的杂物元件物品并返回其<b>合并库存</b>
 * （256 页 16k 原生元件，见 {@link MiscCellInventory}）。
 * <p>
 * <b>按物品堆实例缓存合并库存</b>（MapMaker weakKeys = 身份相等 + 弱引用）：
 * IO 端口每刻都会重取元件库存，驱动器在元件更换时重建——同一堆实例复用同一库存，
 * 页内数据与镜像只构建一次；元件被移动（驱动器→背包→端口）堆实例不变，缓存命中
 * 后 {@code attach} 更新宿主即可。缓存天然不阻碍 GC（弱键）。
 * <p>
 * 认领集与 AE2 内置 BasicCellHandler 不相交（对方只认 IBasicCellItem 物品，
 * 本模组杂物元件是普通 Item）——注册顺序无关紧要。
 */
public class MiscCellHandler implements ICellHandler {

    public static final MiscCellHandler INSTANCE = new MiscCellHandler();

    /** 合并库存缓存：物品堆实例（身份）→ 库存（弱键，堆被丢弃即回收） */
    private static final java.util.concurrent.ConcurrentMap<ItemStack, MiscCellInventory> WRAPPERS =
            new MapMaker().weakKeys().concurrencyLevel(1).makeMap();

    private MiscCellHandler() {
    }

    @Override
    public boolean isCell(ItemStack is) {
        return is != null && is.getItem() instanceof SmartStorageCellItem;
    }

    @Override
    public StorageCell getCellInventory(ItemStack is, @Nullable ISaveProvider host) {
        if (!this.isCell(is)) {
            return null;
        }
        var cached = WRAPPERS.get(is);
        if (cached == null) {
            cached = new MiscCellInventory(is, host);
            WRAPPERS.put(is, cached);
        } else {
            cached.attach(host);
        }
        return cached;
    }

    /**
     * 刻末预热所有挂载中元件所在网络的存储缓存（见 MiscCellInventory#warmNetworkCache；
     * 同一网络多颗元件重复调用零成本——首次重建后缓存不再脏，后续为字段读）。
     * 兜底层：交互登记的 KNOWN_GRIDS 全量预热——挂载节点反射失败的宿主形态
     * （2026-12-10 破案：驱动器宿主是 lambda 非 IActionHost，旧版预热从未执行过）
     * 靠任何一次交互时 {@code gridOf} 登记的网络覆盖。
     */
    static void warmAllNetworkCaches() {
        for (var wrapper : WRAPPERS.values()) {
            wrapper.warmNetworkCache();
        }
        for (var grid : MiscCellInventory.KNOWN_GRIDS) {
            grid.getStorageService().getCachedInventory();
        }
    }
}

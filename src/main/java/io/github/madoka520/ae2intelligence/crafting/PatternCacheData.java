package io.github.madoka520.ae2intelligence.crafting;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * <b>样板缓存空间</b>的全局存储（SavedData，存主世界维度）：<b>网络级共享</b>——
 * 任何一台智能样板管理终端打开的都是同一份缓存（2026-09-12 定稿），存放"暂时
 * 没在用的已编码样板"（不参与网络供应，取出后再放回供应器/装配室生效）。
 * <p>
 * 一页 {@link #PAGE_SIZE} 格起步，满页 {@link #growByPage()} 自动扩一页、无上限——
 * {@code ItemStackHandler.setSize} 会<b>清空全部内容</b>，扩页必须先拷贝回填
 * （2026-09 实锤）。序列化键 {@link #TAG}（"Slots"，存档已按此布局读写，
 * 改键名=玩家存量样板失联）。
 */
public class PatternCacheData extends SavedData {

    /** 每页格数（一屏 6 行 × 9 列） */
    public static final int PAGE_SIZE = 54;

    /** 库存 NBT 在存档里的键（与既有存档兼容，勿改） */
    private static final String TAG = "Slots";

    /** 存档 id（世界 data 目录下的 ae2intelligence_pattern_cache.dat） */
    private static final String DATA_ID = "ae2intelligence_pattern_cache";

    /** 底层库存：任何槽位变化自动标脏（SavedData 不标脏永不落盘——2026-09-13 实锤
     *  "放进缓存的样板重启全丢"：批量/手动/取出各写入点都直接操作 handler，散点补
     *  setDirty 易漏，挂在库存变更钩子上一次覆盖现在与未来的全部路径） */
    ItemStackHandler handler = new ItemStackHandler(PAGE_SIZE) {
        @Override
        protected void onContentsChanged(int slot) {
            setDirty();
        }
    };

    /** 分份键前缀（2026-09-19 网络分份定稿：<前缀><网络UUID>，见 PatternCaches） */
    private static final String DATA_PREFIX = "ae2intelligence_pattern_cache_";

    /** 取某网络的缓存（服务端；固定挂主世界维度）。首次访问时若旧全局缓存
     *  （单键时代）还有内容，整体迁移进本网络并清空旧档（一次性，此后旧键不读） */
    public static PatternCacheData getFor(MinecraftServer server, java.util.UUID networkId) {
        var storage = server.getLevel(Level.OVERWORLD).getDataStorage();
        var data = storage.computeIfAbsent(
                new SavedData.Factory<>(PatternCacheData::new, PatternCacheData::load),
                DATA_PREFIX + networkId);
        var legacy = storage.get(
                new SavedData.Factory<>(PatternCacheData::new, PatternCacheData::load), DATA_ID);
        if (legacy != null && !legacy.isEmpty()) {
            for (int i = 0; i < legacy.handler.getSlots() && i < data.handler.getSlots(); i++) {
                data.handler.setStackInSlot(i, legacy.handler.getStackInSlot(i));
            }
            legacy.clear();
            legacy.setDirty();
            data.setDirty();
        }
        return data;
    }

    /** 是否空缓存（旧档/分份迁移判定：空档不值得搬运；跨包供缓存器方块迁移用） */
    public boolean isEmpty() {
        for (int i = 0; i < this.handler.getSlots(); i++) {
            if (!this.handler.getStackInSlot(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** 该网络键的缓存里是否存有样板——只读探测，<b>不创建实例</b>（盘上无此键的文件
     *  即视为空；供 {@code PatternCaches} 分份键的"数据优先裁决"用，勿用于业务读写） */
    static boolean hasStoredData(MinecraftServer server, java.util.UUID networkId) {
        var storage = server.getLevel(Level.OVERWORLD).getDataStorage();
        var data = storage.get(
                new SavedData.Factory<>(PatternCacheData::new, PatternCacheData::load),
                DATA_PREFIX + networkId);
        return data != null && !data.isEmpty();
    }

    /** 清空全部槽位（旧档迁移完成后归档为空，避免重复搬运；跨包供缓存器方块迁移用） */
    public void clear() {
        for (int i = 0; i < this.handler.getSlots(); i++) {
            this.handler.setStackInSlot(i, net.minecraft.world.item.ItemStack.EMPTY);
        }
    }

    /** 底层库存（样板存取/遍历都走它） */
    public IItemHandlerModifiable handler() {
        return this.handler;
    }

    /** 满页自动扩一页（无上限）。setSize 会清空全部内容——新建更大库存逐格拷贝回填
     *  （扩页后新开菜单拿到的就是新实例；批量编码在无菜单持有旧实例时调用） */
    public void growByPage() {
        var bigger = new ItemStackHandler(this.handler.getSlots() + PAGE_SIZE) {
            @Override
            protected void onContentsChanged(int slot) {
                setDirty();
            }
        };
        for (int i = 0; i < this.handler.getSlots(); i++) {
            bigger.setStackInSlot(i, this.handler.getStackInSlot(i));
        }
        this.handler = bigger;
        this.setDirty();
    }

    /** 存档：槽位拷贝回填（setSize 会清空，见类注释） */
    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put(TAG, this.handler.serializeNBT(registries));
        return tag;
    }

    /** 读档（键 "Slots" 的 ItemStackHandler 布局：{Size, Items}） */
    public static PatternCacheData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new PatternCacheData();
        if (tag.contains(TAG)) {
            data.handler.deserializeNBT(registries, tag.getCompound(TAG));
        }
        return data;
    }
}

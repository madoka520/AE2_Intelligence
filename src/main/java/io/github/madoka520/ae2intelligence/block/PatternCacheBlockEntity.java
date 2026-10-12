package io.github.madoka520.ae2intelligence.block;

import appeng.blockentity.grid.AENetworkedBlockEntity;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.crafting.PatternCacheData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * <b>样板缓存器</b>的方块实体（2026-10-13 用户定稿"加个样板缓存器的机器"）：
 * 样板缓存的实体化载体——一台放在网络上的方块，缓存内容就是它自己的库存
 * （一页 {@link PatternCacheData#PAGE_SIZE} 格起步，满页自动扩页、无上限）。
 * <p>
 * 背景：此前缓存是"每个 ME 网络一份"的 SavedData，网络名（UUID）寄存在智能终端
 * NBT 里收敛——AE2 无网络 id 下的妥协方案，脆弱且反直觉（collect 收集缺陷曾致
 * 每台终端各看各的缓存）。实体化后不再需要任何"网络起名"机制：方块就是缓存，
 * 批量编码沿电网找它写入，玩家右键直接打开，数据随方块 NBT 落盘万无一失。
 * <p>
 * 电网节点仅用于<b>被网络发现</b>（批量编码按 {@code getMachineNodes(本类)} 收集，
 * owner=方块实体自身进机器表精确类索引）；节点无任何服务。旧"网络分份"SavedData
 * 的存量在 {@link #ensureMigrated()} 一次性导入（需网上还有终端以解析旧键）。
 */
public class PatternCacheBlockEntity extends AENetworkedBlockEntity {

    /** 库存 NBT 键（与 PatternCacheData 的 "Slots" 同名同布局） */
    private static final String TAG_SLOTS = "Slots";

    /** 底层库存：任何槽位变化自动标脏（BE 不标脏不落盘——SavedData 时代同款教训） */
    private ItemStackHandler handler = newHandler(PatternCacheData.PAGE_SIZE);

    public PatternCacheBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState blockState) {
        super(type, pos, blockState);
    }

    /** 世界生成/注册表工厂：绑定本模组的 BE 类型（holder 届时已绑） */
    public static PatternCacheBlockEntity create(BlockPos pos, BlockState state) {
        return new PatternCacheBlockEntity(AE2Intelligence.PATTERN_CACHE_BE.get(), pos, state);
    }

    /** 底层库存（菜单/批量编码读写都走它；只读场景直接遍历） */
    public ItemStackHandler handler() {
        return this.handler;
    }

    /** 满页自动扩一页（无上限）。<b>ItemStackHandler.setSize 会清空全部内容</b>，
     * 扩页必须新建更大实例拷贝回填（PatternCacheData 同款陷阱与写法） */
    public void growByPage() {
        var bigger = newHandler(this.handler.getSlots() + PatternCacheData.PAGE_SIZE);
        for (int i = 0; i < this.handler.getSlots(); i++) {
            bigger.setStackInSlot(i, this.handler.getStackInSlot(i));
        }
        this.handler = bigger;
        this.setChanged();
    }

    @Override
    public void loadTag(CompoundTag data, HolderLookup.Provider registries) {
        super.loadTag(data, registries);
        if (data.contains(TAG_SLOTS, Tag.TAG_COMPOUND)) {
            // 新建实例再反序列化（deserializeNBT 内部 setSize 会清空——替换实例规避）
            this.handler = newHandler(PatternCacheData.PAGE_SIZE);
            this.handler.deserializeNBT(registries, data.getCompound(TAG_SLOTS));
        }
    }

    @Override
    public void saveAdditional(CompoundTag data, HolderLookup.Provider registries) {
        super.saveAdditional(data, registries);
        data.put(TAG_SLOTS, this.handler.serializeNBT(registries));
    }

    /** 旧"网络分份"缓存的一次性导入（幂等）：网上还有智能终端时可解析旧键，把
     * 存量样板搬进本机并清空旧档；本机库存非空时跳过（不覆盖玩家已放入的样板），
     * 网上没有终端时放弃（旧键无法归属——存量留档无害） */
    public void ensureMigrated() {
        if (this.getLevel() == null || this.getLevel().isClientSide()
                || this.getMainNode().getGrid() == null) {
            return;
        }
        for (int i = 0; i < this.handler.getSlots(); i++) {
            if (!this.handler.getStackInSlot(i).isEmpty()) {
                return;   // 本机非空：不迁移
            }
        }
        var legacy = io.github.madoka520.ae2intelligence.crafting.PatternCaches
                .legacyDataFor(this.getMainNode().getGrid());
        if (legacy == null || legacy.isEmpty()) {
            return;
        }
        var legacyHandler = legacy.handler();
        for (int i = 0; i < legacyHandler.getSlots(); i++) {
            var stack = legacyHandler.getStackInSlot(i);
            if (stack.isEmpty()) {
                continue;
            }
            int slot = firstEmptySlot();
            if (slot < 0) {
                this.growByPage();
                slot = this.handler.getSlots() - PatternCacheData.PAGE_SIZE;
            }
            this.handler.setStackInSlot(slot, stack.copy());
        }
        legacy.clear();
        legacy.setDirty();
        this.setChanged();
    }

    /** 首个空槽（-1 = 全满） */
    private int firstEmptySlot() {
        for (int i = 0; i < this.handler.getSlots(); i++) {
            if (this.handler.getStackInSlot(i).isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    /** 新建"变更即标脏"的库存实例（加载/扩页共用；匿名类内经限定 this 调本 BE 的 setChanged） */
    private ItemStackHandler newHandler(int size) {
        return new ItemStackHandler(size) {
            @Override
            protected void onContentsChanged(int slot) {
                PatternCacheBlockEntity.this.setChanged();
            }
        };
    }
}

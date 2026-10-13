package io.github.madoka520.ae2intelligence.block;

import appeng.blockentity.grid.AENetworkedBlockEntity;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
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
 * （一页 {@link #PAGE_SIZE} 格起步，满页自动扩页、无上限）。
 * <p>
 * 背景：此前缓存是"每个 ME 网络一份"的 SavedData，网络名（UUID）寄存在智能终端
 * NBT 里收敛——AE2 无网络 id 下的妥协方案，脆弱且反直觉（collect 收集缺陷曾致
 * 每台终端各看各的缓存）。实体化后不再需要任何"网络起名"机制：方块就是缓存，
 * 批量编码沿电网找它写入，玩家右键直接打开，数据随方块 NBT 落盘万无一失。
 * <p>
 * 电网节点仅用于<b>被网络发现</b>（批量编码按 {@code getMachineNodes(本类)} 收集，
 * owner=方块实体自身进机器表精确类索引）；节点无任何服务。
 */
public class PatternCacheBlockEntity extends AENetworkedBlockEntity {

    /** 库存 NBT 键 */
    private static final String TAG_SLOTS = "Slots";

    /** 每页格数（一屏 6 行 × 9 列；菜单可视格与扩页共用本常量） */
    public static final int PAGE_SIZE = 54;

    /** 底层库存：任何槽位变化自动标脏（BE 不标脏不落盘——SavedData 时代同款教训） */
    private ItemStackHandler handler = newHandler(PAGE_SIZE);

    public PatternCacheBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState blockState) {
        super(type, pos, blockState);
        // 与 AE2 全部网络设备同口径：占用 1 个频道（无旗标=被动成员不占频道，
        // 2026-10-14 用户指出"为什么不占用频道"补上；isActive 语义随之成为
        // "有电且分到频道"，与界面 stillValid 门禁注释声明的语义真正一致）
        this.getMainNode().setFlags(appeng.api.networking.GridFlags.REQUIRE_CHANNEL);
    }

    /** 世界生成/注册表工厂：绑定本模组的 BE 类型（holder 届时已绑） */
    public static PatternCacheBlockEntity create(BlockPos pos, BlockState state) {
        return new PatternCacheBlockEntity(AE2Intelligence.PATTERN_CACHE_BE.get(), pos, state);
    }

    /** 底层库存（菜单/批量编码读写都走它；只读场景直接遍历） */
    public ItemStackHandler handler() {
        return this.handler;
    }

    /** 是否装有样板（掉落物是否要带内容组件的判定——空缓存不掉组件，保持可堆叠） */
    public boolean hasContents() {
        for (int i = 0; i < this.handler.getSlots(); i++) {
            if (!this.handler.getStackInSlot(i).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** 满页自动扩一页（无上限）。<b>ItemStackHandler.setSize 会清空全部内容</b>，
     * 扩页必须新建更大实例拷贝回填（PatternCacheData 同款陷阱与写法） */
    public void growByPage() {
        var bigger = newHandler(this.handler.getSlots() + PAGE_SIZE);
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
            this.handler = newHandler(PAGE_SIZE);
            this.handler.deserializeNBT(registries, data.getCompound(TAG_SLOTS));
        }
    }

    @Override
    public void saveAdditional(CompoundTag data, HolderLookup.Provider registries) {
        super.saveAdditional(data, registries);
        data.put(TAG_SLOTS, this.handler.serializeNBT(registries));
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

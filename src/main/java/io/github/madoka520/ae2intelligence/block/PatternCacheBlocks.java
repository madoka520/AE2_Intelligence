package io.github.madoka520.ae2intelligence.block;

import io.github.madoka520.ae2intelligence.core.ModIds;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 样板缓存器的注册对象：方块与方块实体类型（方块物品与其它物品同表，见 registry.ModItems）。
 * 方块实体类靠这里的类型 holder 构造自己，所以注册跟着方块走——放进 registry 包会让
 * block 与 registry 互相依赖。
 */
public final class PatternCacheBlocks {

    /** 工具类只放静态成员，禁止实例化 */
    private PatternCacheBlocks() {
    }

    /** 方块注册表（样板缓存器） */
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ModIds.MOD_ID);

    /** 方块实体注册表（样板缓存器） */
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ModIds.MOD_ID);

    /** 样板缓存器方块：样板缓存的实体化载体（缓存内容=方块自身库存），右键打开缓存界面 */
    public static final DeferredHolder<Block, PatternCacheBlock> PATTERN_CACHE_BLOCK =
            BLOCKS.register("pattern_cache", PatternCacheBlock::new);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PatternCacheBlockEntity>> PATTERN_CACHE_BE =
            BLOCK_ENTITY_TYPES.register("pattern_cache",
                    () -> BlockEntityType.Builder.of(PatternCacheBlockEntity::create,
                            PATTERN_CACHE_BLOCK.get()).build(null));

    /** 挂到模组总线（主类构造器调用）；调用即触发本类的静态初始化，注册项赶在注册事件之前登记 */
    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        BLOCK_ENTITY_TYPES.register(modEventBus);
    }
}

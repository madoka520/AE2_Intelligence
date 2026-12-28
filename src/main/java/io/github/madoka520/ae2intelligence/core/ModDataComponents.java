package io.github.madoka520.ae2intelligence.core;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.world.item.ItemStack;

/** 本模组的数据组件：杂物元件的页数据 / 阈值，无线智能终端的随身状态（注册表与类型都在这里） */
public final class ModDataComponents {

    /** 工具类只放静态成员，禁止实例化 */
    private ModDataComponents() {
    }

    /** 数据组件注册表（杂物元件的页数据/阈值） */
    private static final DeferredRegister<net.minecraft.core.component.DataComponentType<?>> DATA_COMPONENTS =
            DeferredRegister.create(net.minecraft.core.registries.Registries.DATA_COMPONENT_TYPE, ModIds.MOD_ID);

    /** 杂物元件页数据：每页 = 一个 1k 原生元件物品堆（自带 AE2 原生 STORAGE_CELL_INV 数据） */
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>,
            net.minecraft.core.component.DataComponentType<java.util.List<ItemStack>>> MISC_CELL_PAGES =
            DATA_COMPONENTS.register("misc_cell_pages", () ->
                    net.minecraft.core.component.DataComponentType
                            .<java.util.List<ItemStack>>builder()
                            .persistent(ItemStack.CODEC.listOf())
                            .networkSynchronized(ItemStack.OPTIONAL_STREAM_CODEC.apply(
                                    net.minecraft.network.codec.ByteBufCodecs.list()))
                            .build());

    /** 杂物元件数量阈值（物品网络总量 < 阈值 视为"杂物"；缺省取配置默认） */
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>,
            net.minecraft.core.component.DataComponentType<Integer>> MISC_CELL_THRESHOLD =
            DATA_COMPONENTS.register("misc_cell_threshold", () ->
                    net.minecraft.core.component.DataComponentType
                            .<Integer>builder()
                            .persistent(com.mojang.serialization.Codec.intRange(0, 1_000_000_000))
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT)
                            .build());

    // ---------- 无线智能终端的随身状态（2026-12-07 物品自持会话：对齐有线部件 NBT 语义） ----------

    /** 无线智能样板编码终端的当前树目标键（物品 id / 自描述材料键；持久随身） */
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>,
            net.minecraft.core.component.DataComponentType<String>> SMART_TARGET =
            DATA_COMPONENTS.register("smart_target", () ->
                    net.minecraft.core.component.DataComponentType
                            .<String>builder()
                            .persistent(com.mojang.serialization.Codec.STRING)
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8)
                            .build());

    /** 无线智能样板编码终端的物品黑名单（物品 id 列表；与有线部件 NBT 同语义） */
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>,
            net.minecraft.core.component.DataComponentType<java.util.List<String>>> SMART_BLACKLIST =
            DATA_COMPONENTS.register("smart_blacklist", () ->
                    net.minecraft.core.component.DataComponentType
                            .<java.util.List<String>>builder()
                            .persistent(com.mojang.serialization.Codec.STRING.listOf())
                            .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8
                                    .apply(net.minecraft.network.codec.ByteBufCodecs.list(1024)))
                            .build());

    /** 无线终端编辑器的编码槽状态（PatternEncodingLogic 的 NBT 往返；ae2wtlib 范式） */
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>,
            net.minecraft.core.component.DataComponentType<net.minecraft.world.item.component.CustomData>> PATTERN_EDITOR_STATE =
            DATA_COMPONENTS.register("pattern_editor_state", () ->
                    net.minecraft.core.component.DataComponentType
                            .<net.minecraft.world.item.component.CustomData>builder()
                            .persistent(net.minecraft.world.item.component.CustomData.CODEC)
                            .networkSynchronized(net.minecraft.world.item.component.CustomData.STREAM_CODEC)
                            .build());

    /** 挂到模组总线（主类构造器调用）；调用即触发本类的静态初始化，注册项赶在注册事件之前登记 */
    public static void register(IEventBus modEventBus) {
        DATA_COMPONENTS.register(modEventBus);
    }
}

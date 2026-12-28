package io.github.madoka520.ae2intelligence.registry;

import appeng.items.parts.PartItem;
import io.github.madoka520.ae2intelligence.block.PatternCacheBlocks;
import io.github.madoka520.ae2intelligence.core.ModIds;
import io.github.madoka520.ae2intelligence.cell.SmartStorageCellItem;
import io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal;
import io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 本模组的物品：材料、两个智能终端的部件物品、智能元件各档、样板缓存器的方块物品。
 * ae2wtlib 的无线终端不在此表（缺库时整体不注册，见 wireless.WirelessTerminalHooks）。
 */
public final class ModItems {

    /** 工具类只放静态成员，禁止实例化 */
    private ModItems() {
    }

    /** 物品注册表 */
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ModIds.MOD_ID);

    public static final DeferredItem<BlockItem> PATTERN_CACHE_ITEM =
            ITEMS.registerSimpleBlockItem(PatternCacheBlocks.PATTERN_CACHE_BLOCK);

    // 智能处理器：智能样板编码终端的升级材料。处理器家族正统压印链（2026-10-13 用户定稿
    // "处理器都应该用压印器做，加新的印刷板"）——智能电路板（工程压印板+紫水晶，
    // mode inscribe）→ 压印组装（上印刷神经板/中红石/下印刷硅，mode press）
    public static final DeferredItem<Item> NEURAL_PROCESSOR =
            ITEMS.registerSimpleItem("neural_processor", new Item.Properties());

    // 智能电路板：智能处理器的印刷板中间产物（AE2 印刷板家族同形态——
    // 工程压印板压流萤水晶而成，压印板不消耗）
    public static final DeferredItem<Item> PRINTED_NEURAL_PROCESSOR =
            ITEMS.registerSimpleItem("printed_neural_processor", new Item.Properties());

    // 智能样板编码终端：可放置到 AE2 线缆上的部件物品（右键打开样板编码界面），
    // "智能"功能待定，当前行为与原版样板编码终端一致
    public static final DeferredItem<PartItem<PartSmartPatternEncodingTerminal>> SMART_PATTERN_ENCODING_TERMINAL =
            ITEMS.registerItem("smart_pattern_encoding_terminal",
                    props -> new PartItem<>(props, PartSmartPatternEncodingTerminal.class, PartSmartPatternEncodingTerminal::new));

    // 智能样板管理终端：继承原版样板管理终端（模型/联动同款），右键打开本模组的
    // 按模组分组样板总览（树画布，只读分组；取出/放回与编辑为后续阶段）
    public static final DeferredItem<PartItem<PartSmartPatternAccessTerminal>>
            SMART_PATTERN_ACCESS_TERMINAL =
            ITEMS.registerItem("smart_pattern_access_terminal",
                    props -> new PartItem<>(props, PartSmartPatternAccessTerminal.class,
                            PartSmartPatternAccessTerminal::new));

    // ME智能元件外壳：智能元件家族的高级外壳（原版外壳配方底排金属换紫水晶碎片），
    // 用于直接合成 64k 及以上档位（16k 基础配方仍用原版外壳）
    public static final DeferredItem<Item> SMART_CELL_HOUSING =
            ITEMS.registerSimpleItem("smart_cell_housing", new Item.Properties());

    // ME 智能存储元件（分档家族 16k→4m，2026-10-25 用户定稿"低配做几档、低级合高级、
    // 命名仿 AE 风格"）：每档 = 若干 16k 原生元件页合并（页数 1/4/16/64/261），
    // 字节 16k/64k/256k/1m/4.28M，类型上限 63/252/1008/4032/16384（见 cell/ 包注释）；
    // 4m 档沿用历史 id misc_storage_cell（测试存量兼容）
    public static final DeferredItem<Item> SMART_CELL_1K =
            ITEMS.registerItem("smart_storage_cell_1k",
                    props -> new SmartStorageCellItem(props.stacksTo(1), 1024L));
    public static final DeferredItem<Item> SMART_CELL_4K =
            ITEMS.registerItem("smart_storage_cell_4k",
                    props -> new SmartStorageCellItem(props.stacksTo(1), 4096L));
    public static final DeferredItem<Item> SMART_CELL_16K =
            ITEMS.registerItem("smart_storage_cell_16k",
                    props -> new SmartStorageCellItem(props.stacksTo(1), 16384L));
    public static final DeferredItem<Item> SMART_CELL_64K =
            ITEMS.registerItem("smart_storage_cell_64k",
                    props -> new SmartStorageCellItem(props.stacksTo(1), 65536L));
    public static final DeferredItem<Item> SMART_CELL_256K =
            ITEMS.registerItem("smart_storage_cell_256k",
                    props -> new SmartStorageCellItem(props.stacksTo(1), 262144L));
    public static final DeferredItem<Item> SMART_CELL_1M =
            ITEMS.registerItem("smart_storage_cell_1m",
                    props -> new SmartStorageCellItem(props.stacksTo(1), 1048576L));
    public static final DeferredItem<Item> MISC_STORAGE_CELL =
            ITEMS.registerItem("misc_storage_cell",
                    props -> new SmartStorageCellItem(props.stacksTo(1), 4194304L));
    public static final DeferredItem<Item> SMART_CELL_16M =
            ITEMS.registerItem("smart_storage_cell_16m",
                    props -> new SmartStorageCellItem(props.stacksTo(1), 16777216L));
    public static final DeferredItem<Item> SMART_CELL_64M =
            ITEMS.registerItem("smart_storage_cell_64m",
                    props -> new SmartStorageCellItem(props.stacksTo(1), 67108864L));
    public static final DeferredItem<Item> SMART_CELL_256M =
            ITEMS.registerItem("smart_storage_cell_256m",
                    props -> new SmartStorageCellItem(props.stacksTo(1), 268435456L));

    /** 挂到模组总线（主类构造器调用）；调用即触发本类的静态初始化，注册项赶在注册事件之前登记 */
    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}

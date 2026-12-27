package io.github.madoka520.ae2intelligence;

import appeng.items.parts.PartItem;
import com.mojang.logging.LogUtils;
import io.github.madoka520.ae2intelligence.menu.PatternCacheMenu;
import io.github.madoka520.ae2intelligence.menu.SmartPatternEditMenu;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;

@Mod(AE2Intelligence.MOD_ID)
public class AE2Intelligence {

    public static final String MOD_ID = "ae2intelligence";
    public static final Logger LOGGER = LogUtils.getLogger();

    /** 模组命名空间的 id 工厂（网络载荷类型等统一走这里） */
    public static ResourceLocation id(String path) {
        return new ResourceLocation(MOD_ID, path);
    }

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD_ID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, MOD_ID);

    /** 方块注册表（样板缓存器） */
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD_ID);

    /** 方块实体注册表（样板缓存器） */
    public static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);

    /** 样板缓存器方块：样板缓存的实体化载体（缓存内容=方块自身库存），右键打开缓存界面 */
    public static final RegistryObject<io.github.madoka520.ae2intelligence.block.PatternCacheBlock> PATTERN_CACHE_BLOCK =
            BLOCKS.register("pattern_cache",
                    io.github.madoka520.ae2intelligence.block.PatternCacheBlock::new);

    public static final RegistryObject<net.minecraft.world.item.BlockItem> PATTERN_CACHE_ITEM =
            ITEMS.register("pattern_cache", () -> new net.minecraft.world.item.BlockItem(
                    PATTERN_CACHE_BLOCK.get(), new Item.Properties()));

    public static final RegistryObject<net.minecraft.world.level.block.entity.BlockEntityType<io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity>> PATTERN_CACHE_BE =
            BLOCK_ENTITY_TYPES.register("pattern_cache",
                    () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
                            io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity::create,
                            PATTERN_CACHE_BLOCK.get()).build(null));

    /** 配方序列化器（终端融合特殊配方） */
    public static final DeferredRegister<net.minecraft.world.item.crafting.RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, MOD_ID);

    public static final RegistryObject<net.minecraft.world.item.crafting.RecipeSerializer<io.github.madoka520.ae2intelligence.crafting.SmartTerminalFusionRecipe>>
            SMART_TERMINAL_FUSION = RECIPE_SERIALIZERS.register("smart_terminal_fusion",
            () -> io.github.madoka520.ae2intelligence.crafting.SmartTerminalFusionRecipe.SERIALIZER);

    // 样板缓存空间的容器类型：客户端工厂从打开包读 双锚点（终端会话锚+缓存器锚）+维度
    public static final RegistryObject<MenuType<PatternCacheMenu>> PATTERN_CACHE_MENU =
            MENUS.register("pattern_cache", () -> IForgeMenuType.create(
                    (id, inv, buf) -> new PatternCacheMenu(
                            id, inv, io.github.madoka520.ae2intelligence.network.TerminalAnchor.STREAM_CODEC.decode(buf),
                            buf.readBlockPos(), buf.readBoolean(),
                            buf.readResourceKey(net.minecraft.core.registries.Registries.DIMENSION))));

    // 样板就地编辑菜单：继承 AE2 样板编码终端菜单，编码保存写回供应器原样板
    // （MenuType 由 SmartPatternEditMenu.TYPE 自建并注册——AE2 15 的 MenuTypeBuilder.build
    //   会走 ae2: 命名空间与 AE2 的注册队列，这里保持本模组命名空间注册）

    // 智能处理器：智能样板编码终端的升级材料。处理器家族正统压印链（2026-10-13 用户定稿
    // "处理器都应该用压印器做，加新的印刷板"）——智能电路板（工程压印板+紫水晶，
    // mode inscribe）→ 压印组装（上印刷神经板/中红石/下印刷硅，mode press）
    public static final RegistryObject<Item> NEURAL_PROCESSOR =
            ITEMS.register("neural_processor", () -> new Item(new Item.Properties()));

    // 智能电路板：智能处理器的印刷板中间产物（AE2 印刷板家族同形态——
    // 工程压印板压流萤水晶而成，压印板不消耗）
    public static final RegistryObject<Item> PRINTED_NEURAL_PROCESSOR =
            ITEMS.register("printed_neural_processor", () -> new Item(new Item.Properties()));

    // 智能样板编码终端：可放置到 AE2 线缆上的部件物品（右键打开样板编码界面），
    // "智能"功能待定，当前行为与原版样板编码终端一致
    public static final RegistryObject<PartItem<PartSmartPatternEncodingTerminal>> SMART_PATTERN_ENCODING_TERMINAL =
            ITEMS.register("smart_pattern_encoding_terminal",
                    () -> new PartItem<>(new Item.Properties(), PartSmartPatternEncodingTerminal.class, PartSmartPatternEncodingTerminal::new));

    // 智能样板管理终端：继承原版样板管理终端（模型/联动同款），右键打开本模组的
    // 按模组分组样板总览（树画布，只读分组；取出/放回与编辑为后续阶段）
    public static final RegistryObject<PartItem<io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal>>
            SMART_PATTERN_ACCESS_TERMINAL =
            ITEMS.register("smart_pattern_access_terminal",
                    () -> new PartItem<>(new Item.Properties(), io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal.class,
                            io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal::new));

    // ME智能元件外壳：智能元件家族的高级外壳（原版外壳配方底排金属换紫水晶碎片），
    // 用于直接合成 64k 及以上档位（16k 基础配方仍用原版外壳）
    public static final RegistryObject<Item> SMART_CELL_HOUSING =
            ITEMS.register("smart_cell_housing", () -> new Item(new Item.Properties()));

    // ME 智能存储元件（分档家族 16k→4m，2026-10-25 用户定稿"低配做几档、低级合高级、
    // 命名仿 AE 风格"）：每档 = 若干 16k 原生元件页合并（页数 1/4/16/64/261），
    // 字节 16k/64k/256k/1m/4.28M，类型上限 63/252/1008/4032/16384（见 cell/ 包注释）；
    // 4m 档沿用历史 id misc_storage_cell（测试存量兼容）
    public static final RegistryObject<Item> SMART_CELL_1K =
            ITEMS.register("smart_storage_cell_1k", () -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(new Item.Properties().stacksTo(1), 1024L));
    public static final RegistryObject<Item> SMART_CELL_4K =
            ITEMS.register("smart_storage_cell_4k", () -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(new Item.Properties().stacksTo(1), 4096L));
    public static final RegistryObject<Item> SMART_CELL_16K =
            ITEMS.register("smart_storage_cell_16k", () -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(new Item.Properties().stacksTo(1), 16384L));
    public static final RegistryObject<Item> SMART_CELL_64K =
            ITEMS.register("smart_storage_cell_64k", () -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(new Item.Properties().stacksTo(1), 65536L));
    public static final RegistryObject<Item> SMART_CELL_256K =
            ITEMS.register("smart_storage_cell_256k", () -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(new Item.Properties().stacksTo(1), 262144L));
    public static final RegistryObject<Item> SMART_CELL_1M =
            ITEMS.register("smart_storage_cell_1m", () -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(new Item.Properties().stacksTo(1), 1048576L));
    public static final RegistryObject<Item> MISC_STORAGE_CELL =
            ITEMS.register("misc_storage_cell", () -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(new Item.Properties().stacksTo(1), 4194304L));
    public static final RegistryObject<Item> SMART_CELL_16M =
            ITEMS.register("smart_storage_cell_16m", () -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(new Item.Properties().stacksTo(1), 16777216L));
    public static final RegistryObject<Item> SMART_CELL_64M =
            ITEMS.register("smart_storage_cell_64m", () -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(new Item.Properties().stacksTo(1), 67108864L));
    public static final RegistryObject<Item> SMART_CELL_256M =
            ITEMS.register("smart_storage_cell_256m", () -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(new Item.Properties().stacksTo(1), 268435456L));

    // 本模组专属的创造物品栏：以后新增物品都在 displayItems 里登记一行
    public static final RegistryObject<CreativeModeTab> MAIN_TAB =
            CREATIVE_MODE_TABS.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.ae2intelligence.main"))
                    .icon(() -> new ItemStack(NEURAL_PROCESSOR.get()))
                    .withSearchBar()
                    .displayItems((parameters, output) -> {
                        output.accept(NEURAL_PROCESSOR.get());
                        output.accept(SMART_PATTERN_ENCODING_TERMINAL.get());
                        output.accept(SMART_PATTERN_ACCESS_TERMINAL.get());
                        output.accept(SMART_CELL_HOUSING.get());
                        output.accept(SMART_CELL_1K.get());
                        output.accept(SMART_CELL_4K.get());
                        output.accept(SMART_CELL_16K.get());
                        output.accept(SMART_CELL_64K.get());
                        output.accept(SMART_CELL_256K.get());
                        output.accept(SMART_CELL_1M.get());
                        output.accept(MISC_STORAGE_CELL.get());
                        output.accept(SMART_CELL_16M.get());
                        output.accept(SMART_CELL_64M.get());
                        output.accept(SMART_CELL_256M.get());
                        output.accept(PATTERN_CACHE_ITEM.get());
                        output.accept(PRINTED_NEURAL_PROCESSOR.get());
                    })
                    .build());

    /** 模组构造：总线注册 + EMI/JEI 二选一前置强制检查（缺失进 Forge 报错屏） */
    public AE2Intelligence(IEventBus modEventBus, net.minecraftforge.fml.ModContainer modContainer) {
        // 前置二选一强制检查：Forge 依赖声明不支持"或"关系（emi/jei 只能声明 optional），
        // 都没装时在此拒绝加载——异常消息会显示在 Forge 加载错误屏上。
        // 服务端不受限（side=CLIENT 的依赖，且收割/查询都是客户端能力）
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient()
                && !net.minecraftforge.fml.ModList.get().isLoaded("emi")
                && !net.minecraftforge.fml.ModList.get().isLoaded("jei")) {
            throw new IllegalStateException(
                    "AE2 Intelligence 需要 EMI 或 JEI 其中之一作为客户端前置（都装时优先使用 EMI），请至少安装其中一个");
        }
        // Forge 1.20.1 的 ModContainer 没有 registerConfig（NeoForge 21 才有），走 ModLoadingContext
        net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
                net.minecraftforge.fml.config.ModConfig.Type.COMMON, SmartTreeConfig.SPEC);
        // 界面观感偏好（菱形物品框 / 白色仿 AE 背景）：只存客户端，默认全关
        net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
                net.minecraftforge.fml.config.ModConfig.Type.CLIENT, ClientConfig.SPEC);
        // 网络载荷：Forge 的 SimpleChannel 要求加载期登记完（协议版本、收发方向、处理器见 SmartTreeNetwork）
        SmartTreeNetwork.register();
        // 杂物存储元件的元件处理器登记（StorageCells 按 isCell 认领——本模组物品不实现
        // IBasicCellItem，与 AE2 内置 BasicCellHandler 的认领集不相交，注册顺序无关）；
        // 须在 AE2 的 FMLCommonSetupEvent 之后注册（其 javadoc 契约）
        modEventBus.addListener(this::commonSetup);
        // 杂物元件无宿主变更的落盘冲刷（IO 端口内每刻多次 MODULATE 合并为每刻一次
        // 全量编码；停服前再兜底一次，防最终存档读到旧 NBT）——见 MiscCellInventory
        net.minecraftforge.common.MinecraftForge.EVENT_BUS
                .addListener((net.minecraftforge.event.TickEvent.ServerTickEvent event) -> {
                    if (event.phase == net.minecraftforge.event.TickEvent.Phase.END) {
                        io.github.madoka520.ae2intelligence.cell.MiscCellInventory.flushPendingPersists();
                    }
                });
        net.minecraftforge.common.MinecraftForge.EVENT_BUS
                .addListener((net.minecraftforge.event.server.ServerStoppingEvent event) ->
                        io.github.madoka520.ae2intelligence.cell.MiscCellInventory.flushPendingPersists());
        ITEMS.register(modEventBus);
        CREATIVE_MODE_TABS.register(modEventBus);
        MENUS.register(modEventBus);
        RECIPE_SERIALIZERS.register(modEventBus);
        BLOCKS.register(modEventBus);
        BLOCK_ENTITY_TYPES.register(modEventBus);
        // AE2 基类方块接线：Properties 构造器不设 blockEntityClass（AE2 自家经注册管线
        // 回填），第三方必须自己调 setBlockEntity——缺了会在 AEBaseBlockEntity.onReady
        // →getBlockEntityBlockState 处 NPE（blockEntityClass 为 null），放置即崩
        // （2026-10-14 用户实锤）。挂在 BE 类型注册事件后：此时方块与 BE 类型都已绑定。
        // 网络节点宿主不用另行登记：缓存器实体继承 AE2 15 的 AENetworkBlockEntity，
        // GridHelper.getNodeHost 按 instanceof IInWorldGridNodeHost 直接认（1.20.1 无能力注册步骤）
        modEventBus.addListener((net.minecraftforge.registries.RegisterEvent event) -> {
            if (event.getRegistryKey().equals(Registries.BLOCK_ENTITY_TYPE)) {
                PATTERN_CACHE_BLOCK.get().setBlockEntity(
                        io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity.class,
                        PATTERN_CACHE_BE.get(), null, null);
            }
        });
        LOGGER.info("AE2 Intelligence loaded");
    }

    /** 公共初始化：登记杂物元件处理器（须在 AE2 自身的 FMLCommonSetupEvent 之后，契约见 StorageCells.addCellHandler） */
    private void commonSetup(net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent event) {
        event.enqueueWork(() -> appeng.api.storage.StorageCells.addCellHandler(
                io.github.madoka520.ae2intelligence.cell.MiscCellHandler.INSTANCE));
    }
}

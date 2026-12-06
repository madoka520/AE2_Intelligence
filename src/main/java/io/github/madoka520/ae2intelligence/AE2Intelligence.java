package io.github.madoka520.ae2intelligence;

import appeng.items.parts.PartItem;
import com.mojang.logging.LogUtils;
import io.github.madoka520.ae2intelligence.menu.PatternCacheMenu;
import io.github.madoka520.ae2intelligence.menu.SmartPatternEditMenu;
import io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

@Mod(AE2Intelligence.MOD_ID)
public class AE2Intelligence {

    public static final String MOD_ID = "ae2intelligence";
    public static final Logger LOGGER = LogUtils.getLogger();

    /** 模组命名空间的 id 工厂（网络载荷类型等统一走这里） */
    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, MOD_ID);

    /** 方块注册表（样板缓存器） */
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);

    /** 方块实体注册表（样板缓存器） */
    public static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);

    /** 样板缓存器方块：样板缓存的实体化载体（缓存内容=方块自身库存），右键打开缓存界面 */
    public static final DeferredHolder<net.minecraft.world.level.block.Block,
            io.github.madoka520.ae2intelligence.block.PatternCacheBlock> PATTERN_CACHE_BLOCK =
            BLOCKS.register("pattern_cache",
                    io.github.madoka520.ae2intelligence.block.PatternCacheBlock::new);

    public static final DeferredItem<net.minecraft.world.item.BlockItem> PATTERN_CACHE_ITEM =
            ITEMS.registerSimpleBlockItem(PATTERN_CACHE_BLOCK);

    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>,
            net.minecraft.world.level.block.entity.BlockEntityType<io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity>> PATTERN_CACHE_BE =
            BLOCK_ENTITY_TYPES.register("pattern_cache",
                    () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
                            io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity::create,
                            PATTERN_CACHE_BLOCK.get()).build(null));

    /** 配方序列化器（终端融合特殊配方） */
    public static final DeferredRegister<net.minecraft.world.item.crafting.RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, MOD_ID);

    public static final DeferredHolder<net.minecraft.world.item.crafting.RecipeSerializer<?>,
            net.minecraft.world.item.crafting.RecipeSerializer<io.github.madoka520.ae2intelligence.crafting.SmartTerminalFusionRecipe>>
            SMART_TERMINAL_FUSION = RECIPE_SERIALIZERS.register("smart_terminal_fusion",
            () -> io.github.madoka520.ae2intelligence.crafting.SmartTerminalFusionRecipe.SERIALIZER);

    // 样板缓存空间的容器类型：客户端工厂从打开包读 双锚点（终端会话锚+缓存器锚）+维度
    public static final DeferredHolder<MenuType<?>, MenuType<PatternCacheMenu>> PATTERN_CACHE_MENU =
            MENUS.register("pattern_cache", () -> IMenuTypeExtension.create(
                    (id, inv, buf) -> new PatternCacheMenu(
                            id, inv, io.github.madoka520.ae2intelligence.network.TerminalAnchor.STREAM_CODEC.decode(buf),
                            buf.readBlockPos(), buf.readBoolean(),
                            buf.readResourceKey(net.minecraft.core.registries.Registries.DIMENSION))));

    // 样板就地编辑菜单：继承 AE2 样板编码终端菜单，编码保存写回供应器原样板
    // （MenuType 由 MenuTypeBuilder 构建——宿主解析/MenuOpener 打开链路同 AE2 原生）
    public static final DeferredHolder<MenuType<?>, MenuType<SmartPatternEditMenu>> SMART_PATTERN_EDIT_MENU =
            MENUS.register("smart_pattern_edit", () -> SmartPatternEditMenu.TYPE);

    // 智能处理器：智能样板编码终端的升级材料。处理器家族正统压印链（2026-10-13 用户定稿
    // "处理器都应该用压印器做，加新的印刷板"）——智能电路板（工程压印板+紫水晶，
    // mode inscribe）→ 压印组装（上印刷神经板/中红石/下印刷硅，mode press）
    public static final DeferredItem<Item> NEURAL_PROCESSOR =
            ITEMS.registerSimpleItem("neural_processor", new Item.Properties());

    // 智能电路板：智能处理器的印刷板中间产物（AE2 印刷板家族同形态——
    // 工程压印板压流萤水晶而成，压印板不消耗）
    public static final DeferredItem<Item> PRINTED_NEURAL_PROCESSOR =
            ITEMS.registerSimpleItem("printed_neural_processor", new Item.Properties());

    // 加载动画测试物品（开发期验收用）：右键开加载动画预览屏——见 item/LoadingTestItem。
    // **仅开发环境注册**（2026-09-16 用户定稿"只对开发模式可见"）：FMLEnvironment.production
    // 是运行期常量——同一 jar 在 dev 注册、在用户环境整体缺席（无物品/无创造页/无 /give）；
    // 生产环境此字段为 null，引用处必须判空（创造页已守卫）
    public static final DeferredItem<Item> LOADING_TEST =
            net.neoforged.fml.loading.FMLEnvironment.production
                    ? null
                    : ITEMS.registerItem("loading_test",
                            props -> new io.github.madoka520.ae2intelligence.item.LoadingTestItem(props));

    // 智能样板编码终端：可放置到 AE2 线缆上的部件物品（右键打开样板编码界面），
    // "智能"功能待定，当前行为与原版样板编码终端一致
    public static final DeferredItem<PartItem<PartSmartPatternEncodingTerminal>> SMART_PATTERN_ENCODING_TERMINAL =
            ITEMS.registerItem("smart_pattern_encoding_terminal",
                    props -> new PartItem<>(props, PartSmartPatternEncodingTerminal.class, PartSmartPatternEncodingTerminal::new));

    // 智能样板管理终端：继承原版样板管理终端（模型/联动同款），右键打开本模组的
    // 按模组分组样板总览（树画布，只读分组；取出/放回与编辑为后续阶段）
    public static final DeferredItem<PartItem<io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal>>
            SMART_PATTERN_ACCESS_TERMINAL =
            ITEMS.registerItem("smart_pattern_access_terminal",
                    props -> new PartItem<>(props, io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal.class,
                            io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal::new));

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
                    props -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(props.stacksTo(1), 1024L));
    public static final DeferredItem<Item> SMART_CELL_4K =
            ITEMS.registerItem("smart_storage_cell_4k",
                    props -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(props.stacksTo(1), 4096L));
    public static final DeferredItem<Item> SMART_CELL_16K =
            ITEMS.registerItem("smart_storage_cell_16k",
                    props -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(props.stacksTo(1), 16384L));
    public static final DeferredItem<Item> SMART_CELL_64K =
            ITEMS.registerItem("smart_storage_cell_64k",
                    props -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(props.stacksTo(1), 65536L));
    public static final DeferredItem<Item> SMART_CELL_256K =
            ITEMS.registerItem("smart_storage_cell_256k",
                    props -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(props.stacksTo(1), 262144L));
    public static final DeferredItem<Item> SMART_CELL_1M =
            ITEMS.registerItem("smart_storage_cell_1m",
                    props -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(props.stacksTo(1), 1048576L));
    public static final DeferredItem<Item> MISC_STORAGE_CELL =
            ITEMS.registerItem("misc_storage_cell",
                    props -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(props.stacksTo(1), 4194304L));
    public static final DeferredItem<Item> SMART_CELL_16M =
            ITEMS.registerItem("smart_storage_cell_16m",
                    props -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(props.stacksTo(1), 16777216L));
    public static final DeferredItem<Item> SMART_CELL_64M =
            ITEMS.registerItem("smart_storage_cell_64m",
                    props -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(props.stacksTo(1), 67108864L));
    public static final DeferredItem<Item> SMART_CELL_256M =
            ITEMS.registerItem("smart_storage_cell_256m",
                    props -> new io.github.madoka520.ae2intelligence.item.SmartStorageCellItem(props.stacksTo(1), 268435456L));

    /** 数据组件注册表（杂物元件的页数据/阈值） */
    public static final DeferredRegister<net.minecraft.core.component.DataComponentType<?>> DATA_COMPONENTS =
            DeferredRegister.create(net.minecraft.core.registries.Registries.DATA_COMPONENT_TYPE, MOD_ID);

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

    // 本模组专属的创造物品栏：以后新增物品都在 displayItems 里登记一行
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN_TAB =
            CREATIVE_MODE_TABS.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.ae2intelligence.main"))
                    .icon(() -> new ItemStack(NEURAL_PROCESSOR.get()))
                    .withSearchBar()
                    .displayItems((parameters, output) -> {
                        output.accept(NEURAL_PROCESSOR.get());
                        if (LOADING_TEST != null) {
                            output.accept(LOADING_TEST.get());   // 仅开发环境在场（生产为 null）
                        }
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
                        if (net.neoforged.fml.ModList.get().isLoaded("ae2wtlib")) {
                            output.accept(BuiltInRegistries.ITEM.get(
                                    id("wireless_smart_pattern_encoding_terminal")));
                            output.accept(BuiltInRegistries.ITEM.get(
                                    id("wireless_smart_pattern_access_terminal")));
                        }
                    })
                    .build());

    /** 模组构造：总线注册 + EMI/JEI 二选一前置强制检查（缺失进 NeoForge 报错屏） */
    public AE2Intelligence(IEventBus modEventBus, net.neoforged.fml.ModContainer modContainer) {
        // 前置二选一强制检查：NeoForge 依赖声明不支持"或"关系（emi/jei 只能声明 optional），
        // 都没装时在此拒绝加载——异常消息会显示在 NeoForge 加载错误屏上。
        // 服务端不受限（side=CLIENT 的依赖，且收割/查询都是客户端能力）
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()
                && !net.neoforged.fml.ModList.get().isLoaded("emi")
                && !net.neoforged.fml.ModList.get().isLoaded("jei")) {
            throw new IllegalStateException(
                    "AE2 Intelligence 需要 EMI 或 JEI 其中之一作为客户端前置（都装时优先使用 EMI），请至少安装其中一个");
        }
        modContainer.registerConfig(net.neoforged.fml.config.ModConfig.Type.COMMON, SmartTreeConfig.SPEC);
        // 杂物存储元件的元件处理器登记（StorageCells 按 isCell 认领——本模组物品不实现
        // IBasicCellItem，与 AE2 内置 BasicCellHandler 的认领集不相交，注册顺序无关）；
        // 须在 AE2 的 FMLCommonSetupEvent 之后注册（其 javadoc 契约）
        modEventBus.addListener(this::commonSetup);
        // 杂物元件无宿主变更的落盘冲刷（IO 端口内每刻多次 MODULATE 合并为每刻一次
        // 全量编码；停服前再兜底一次，防最终存档读到旧组件）——见 MiscCellInventory
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS
                .addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) ->
                        io.github.madoka520.ae2intelligence.cell.MiscCellInventory.flushPendingPersists());
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS
                .addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent event) ->
                        io.github.madoka520.ae2intelligence.cell.MiscCellInventory.flushPendingPersists());
        ITEMS.register(modEventBus);
        CREATIVE_MODE_TABS.register(modEventBus);
        MENUS.register(modEventBus);
        RECIPE_SERIALIZERS.register(modEventBus);
        BLOCKS.register(modEventBus);
        BLOCK_ENTITY_TYPES.register(modEventBus);
        DATA_COMPONENTS.register(modEventBus);
        // AE2 基类方块接线：Properties 构造器不设 blockEntityClass（AE2 自家经注册管线
        // 回填），第三方必须自己调 setBlockEntity——缺了会在 AENetworkedBlockEntity.onReady
        // →getBlockEntityBlockState 处 NPE（blockEntityClass 为 null），放置即崩
        // （2026-10-14 用户实锤）。挂在 BE 类型注册事件后：此时方块与 BE 类型都已绑定
        modEventBus.addListener((net.neoforged.neoforge.registries.RegisterEvent event) -> {
            if (event.getRegistryKey().equals(Registries.BLOCK_ENTITY_TYPE)) {
                PATTERN_CACHE_BLOCK.get().setBlockEntity(
                        io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity.class,
                        PATTERN_CACHE_BE.get(), null, null);
            }
        });
        // AE2 的节点发现走 NeoForge 能力：GridHelper.getNodeHost 读 AECapabilities.IN_WORLD_GRID_NODE_HOST，
        // AE2 只给自家 AEBlockEntities 注册表里的类型批量注册——第三方 BE 必须自己补，
        // 否则线缆不认（无视觉连接、不组网、getMachineNodes 也发现不了，2026-10-14 用户实锤
        // "缓存器不与线缆连接"）。RegisterCapabilitiesEvent 在注册表事件之后，holder 均已绑定
        modEventBus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) -> {
            event.registerBlockEntity(appeng.api.AECapabilities.IN_WORLD_GRID_NODE_HOST,
                    PATTERN_CACHE_BE.get(), (be, ctx) -> be);
        });
        // AE2WirelessTerminalLibrary 可选联动：库在场才引导无线终端（物品注册/WUT 对接/可链接注册），
        // 缺库整体缺席。守卫必须在调用方——WirelessTerminalHooks 的字节码引用 ItemWT/无线物品类，
        // 无守卫触碰会把这串引用带进主类的链接期校验（2026-10-12 无 wtlib 环境启动即崩的根因：
        // FML 反射主类构造器触发 JVM 校验，静态解析字节码引用的类；isLoaded 只挡运行时执行挡不住校验）
        if (net.neoforged.fml.ModList.get().isLoaded("ae2wtlib")) {
            io.github.madoka520.ae2intelligence.compat.WirelessTerminalHooks.register(modEventBus);
        }
        LOGGER.info("AE2 Intelligence loaded");
    }

    /** 公共初始化：登记杂物元件处理器（须在 AE2 自身的 FMLCommonSetupEvent 之后，契约见 StorageCells.addCellHandler） */
    private void commonSetup(net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event) {
        event.enqueueWork(() -> appeng.api.storage.StorageCells.addCellHandler(
                io.github.madoka520.ae2intelligence.cell.MiscCellHandler.INSTANCE));
    }
}

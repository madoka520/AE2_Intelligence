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

    /** 配方序列化器（终端融合特殊配方） */
    public static final DeferredRegister<net.minecraft.world.item.crafting.RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, MOD_ID);

    public static final DeferredHolder<net.minecraft.world.item.crafting.RecipeSerializer<?>,
            net.minecraft.world.item.crafting.RecipeSerializer<io.github.madoka520.ae2intelligence.crafting.SmartTerminalFusionRecipe>>
            SMART_TERMINAL_FUSION = RECIPE_SERIALIZERS.register("smart_terminal_fusion",
            () -> io.github.madoka520.ae2intelligence.crafting.SmartTerminalFusionRecipe.SERIALIZER);

    // 样板缓存空间的容器类型：客户端工厂从打开包里读 部件位置+朝向（stillValid 距离/存在性判定用）
    public static final DeferredHolder<MenuType<?>, MenuType<PatternCacheMenu>> PATTERN_CACHE_MENU =
            MENUS.register("pattern_cache", () -> IMenuTypeExtension.create(
                    (id, inv, buf) -> new PatternCacheMenu(
                            id, inv, buf.readBlockPos(), buf.readEnum(Direction.class))));

    // 样板就地编辑菜单：继承 AE2 样板编码终端菜单，编码保存写回供应器原样板
    // （MenuType 由 MenuTypeBuilder 构建——宿主解析/MenuOpener 打开链路同 AE2 原生）
    public static final DeferredHolder<MenuType<?>, MenuType<SmartPatternEditMenu>> SMART_PATTERN_EDIT_MENU =
            MENUS.register("smart_pattern_edit", () -> SmartPatternEditMenu.TYPE);

    // 神经处理器：智能样板编码终端的升级材料（压印器：逻辑处理器 + 计算处理器），
    // 配方见 data/ae2intelligence/recipe/neural_processor.json
    public static final DeferredItem<Item> NEURAL_PROCESSOR =
            ITEMS.registerSimpleItem("neural_processor", new Item.Properties());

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
                        if (net.neoforged.fml.ModList.get().isLoaded("ae2wtlib")) {
                            output.accept(BuiltInRegistries.ITEM.get(
                                    id("wireless_smart_pattern_encoding_terminal")));
                            output.accept(BuiltInRegistries.ITEM.get(
                                    id("wireless_smart_pattern_access_terminal")));
                        }
                    })
                    .build());

    /** 模组入口：注册公共配置、物品与创造物品栏（NeoForge 构造注入 mod 事件总线） */
    /** 无线智能样板编码终端（仅 ae2wtlib 在场时注册；物品类 extends ItemWT，缺库不可加载）。
     *  类型声明为 Object 容器 + 取值处强转——字段类型不能引用 ItemWT（缺库时类加载直接炸） */
    public static final DeferredRegister.Items WT_ITEMS = DeferredRegister.createItems(MOD_ID);
    public static final DeferredItem<Item> WIRELESS_SMART_PATTERN_ENCODING_TERMINAL =
            WT_ITEMS.registerItem("wireless_smart_pattern_encoding_terminal",
                    props -> new io.github.madoka520.ae2intelligence.item.WirelessSmartTerminalItem());

    /** 无线智能样板管理终端（同样仅 ae2wtlib 在场时注册）：远程打开链接网络上的
     *  智能样板管理终端总览；自身也可参与终端融合，融合清单随物品生效 */
    public static final DeferredItem<Item> WIRELESS_SMART_PATTERN_ACCESS_TERMINAL =
            WT_ITEMS.registerItem("wireless_smart_pattern_access_terminal",
                    props -> new io.github.madoka520.ae2intelligence.item.WirelessSmartAccessTerminalItem());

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
        ITEMS.register(modEventBus);
        CREATIVE_MODE_TABS.register(modEventBus);
        MENUS.register(modEventBus);
        RECIPE_SERIALIZERS.register(modEventBus);
        // AE2WirelessTerminalLibrary 可选联动：库在场才注册无线终端（物品/事件/可对接），缺库整体缺席
        if (net.neoforged.fml.ModList.get().isLoaded("ae2wtlib")) {
            WT_ITEMS.register(modEventBus);
            // 注册进万能终端/热键体系。lambda 延迟到 ae2wtlib_api 的 ITEM RegisterEvent
            // （AddTerminalEvent.run() 在那里执行）——我们声明 BEFORE，届时本物品已绑定；
            // 菜单类型参数 null：本终端不走 AE2 菜单，open() 已接管为自研载荷屏
            // 宿主工厂必须给真实 WTMenuHost（曾返回 null：WUT 切终端时客户端组件补丁落空 →
            // CURRENT_TERMINAL 不同步 → 打开下一终端菜单时客户端解析宿主失败被踢连接，2026-09-12 实锤）
            de.mari_023.ae2wtlib.api.registration.AddTerminalEvent.register(event -> event
                    .builder("smart_pattern_encoding", (item, player, locator, opener) ->
                            new io.github.madoka520.ae2intelligence.compat.SmartTerminalMenuHost(item, player, locator, opener),
                            null,
                            (de.mari_023.ae2wtlib.api.terminal.ItemWT) WIRELESS_SMART_PATTERN_ENCODING_TERMINAL.get(),
                            de.mari_023.ae2wtlib.api.gui.Icon.PATTERN_ENCODING)
                    .addTerminal());
            de.mari_023.ae2wtlib.api.registration.AddTerminalEvent.register(event -> event
                    .builder("smart_pattern_access", (item, player, locator, opener) ->
                            new io.github.madoka520.ae2intelligence.compat.SmartTerminalMenuHost(item, player, locator, opener),
                            null,
                            (de.mari_023.ae2wtlib.api.terminal.ItemWT) WIRELESS_SMART_PATTERN_ACCESS_TERMINAL.get(),
                            de.mari_023.ae2wtlib.api.gui.Icon.PATTERN_ACCESS)
                    .addTerminal());
            // 对接注册需要已绑定的 Item 实例：等本模组物品注册完成（ITEM RegisterEvent；
            // 构造器里直接 .get() 会踩 "unbound value" NPE——曾致启动崩溃）
            modEventBus.addListener((net.neoforged.neoforge.registries.RegisterEvent event) -> {
                if (event.getRegistryKey().equals(net.minecraft.core.registries.Registries.ITEM)) {
                    appeng.api.features.GridLinkables.register(WIRELESS_SMART_PATTERN_ENCODING_TERMINAL.get(),
                            appeng.items.tools.powered.WirelessTerminalItem.LINKABLE_HANDLER);
                    appeng.api.features.GridLinkables.register(WIRELESS_SMART_PATTERN_ACCESS_TERMINAL.get(),
                            appeng.items.tools.powered.WirelessTerminalItem.LINKABLE_HANDLER);
                }
            });
        }
        LOGGER.info("AE2 Intelligence loaded");
    }
}

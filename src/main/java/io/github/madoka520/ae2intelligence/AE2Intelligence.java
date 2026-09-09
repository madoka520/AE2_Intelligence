package io.github.madoka520.ae2intelligence;

import appeng.items.parts.PartItem;
import com.mojang.logging.LogUtils;
import io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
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

    // 神经处理器：智能样板编码终端的升级材料（压印器：逻辑处理器 + 计算处理器），
    // 配方见 data/ae2intelligence/recipe/neural_processor.json
    public static final DeferredItem<Item> NEURAL_PROCESSOR =
            ITEMS.registerSimpleItem("neural_processor", new Item.Properties());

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
                        output.accept(SMART_PATTERN_ENCODING_TERMINAL.get());
                        output.accept(SMART_PATTERN_ACCESS_TERMINAL.get());
                    })
                    .build());

    /** 模组入口：注册公共配置、物品与创造物品栏（NeoForge 构造注入 mod 事件总线） */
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
        LOGGER.info("AE2 Intelligence loaded");
    }
}

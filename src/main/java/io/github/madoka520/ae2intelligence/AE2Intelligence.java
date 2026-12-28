package io.github.madoka520.ae2intelligence;

import io.github.madoka520.ae2intelligence.block.PatternCacheBlocks;
import io.github.madoka520.ae2intelligence.config.ClientConfig;
import io.github.madoka520.ae2intelligence.config.SmartTreeConfig;
import io.github.madoka520.ae2intelligence.crafting.SmartTerminalFusionRecipe;
import io.github.madoka520.ae2intelligence.core.ModDataComponents;
import io.github.madoka520.ae2intelligence.core.ModIds;
import io.github.madoka520.ae2intelligence.core.ModLog;
import io.github.madoka520.ae2intelligence.registry.ModCreativeTabs;
import io.github.madoka520.ae2intelligence.registry.ModItems;
import io.github.madoka520.ae2intelligence.registry.ModMenus;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

/**
 * 模组入口：只做接线——前置检查、配置注册、各 holder 的注册表挂到模组总线、几处 AE2 接线的
 * 事件监听。本类不持有任何注册对象 / 日志 / id（那些在 core、config、registry 与各功能包），
 * 所以模组内没有别的类需要 import 根包。
 */
@Mod(ModIds.MOD_ID)
public class AE2Intelligence {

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
        // 界面观感偏好（菱形物品框 / 白色仿 AE 背景）：只存客户端，默认全关
        modContainer.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT, ClientConfig.SPEC);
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
        // 各注册表挂到模组总线。register 是静态方法，调用时才初始化对应的 holder 类，
        // 注册项都赶在注册事件之前登记完
        ModItems.register(modEventBus);
        ModCreativeTabs.register(modEventBus);
        ModMenus.register(modEventBus);
        SmartTerminalFusionRecipe.register(modEventBus);
        PatternCacheBlocks.register(modEventBus);
        ModDataComponents.register(modEventBus);
        // AE2 基类方块接线：Properties 构造器不设 blockEntityClass（AE2 自家经注册管线
        // 回填），第三方必须自己调 setBlockEntity——缺了会在 AENetworkedBlockEntity.onReady
        // →getBlockEntityBlockState 处 NPE（blockEntityClass 为 null），放置即崩
        // （2026-10-14 用户实锤）。挂在 BE 类型注册事件后：此时方块与 BE 类型都已绑定
        modEventBus.addListener((net.neoforged.neoforge.registries.RegisterEvent event) -> {
            if (event.getRegistryKey().equals(Registries.BLOCK_ENTITY_TYPE)) {
                PatternCacheBlocks.PATTERN_CACHE_BLOCK.get().setBlockEntity(
                        io.github.madoka520.ae2intelligence.block.PatternCacheBlockEntity.class,
                        PatternCacheBlocks.PATTERN_CACHE_BE.get(), null, null);
            }
        });
        // AE2 的节点发现走 NeoForge 能力：GridHelper.getNodeHost 读 AECapabilities.IN_WORLD_GRID_NODE_HOST，
        // AE2 只给自家 AEBlockEntities 注册表里的类型批量注册——第三方 BE 必须自己补，
        // 否则线缆不认（无视觉连接、不组网、getMachineNodes 也发现不了，2026-10-14 用户实锤
        // "缓存器不与线缆连接"）。RegisterCapabilitiesEvent 在注册表事件之后，holder 均已绑定
        modEventBus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) -> {
            event.registerBlockEntity(appeng.api.AECapabilities.IN_WORLD_GRID_NODE_HOST,
                    PatternCacheBlocks.PATTERN_CACHE_BE.get(), (be, ctx) -> be);
        });
        // AE2WirelessTerminalLibrary 可选联动：库在场才引导无线终端（物品注册/WUT 对接/可链接注册），
        // 缺库整体缺席。守卫必须在调用方——WirelessTerminalHooks 的字节码引用 ItemWT/无线物品类，
        // 无守卫触碰会把这串引用带进主类的链接期校验（2026-10-12 无 wtlib 环境启动即崩的根因：
        // FML 反射主类构造器触发 JVM 校验，静态解析字节码引用的类；isLoaded 只挡运行时执行挡不住校验）
        if (net.neoforged.fml.ModList.get().isLoaded("ae2wtlib")) {
            io.github.madoka520.ae2intelligence.compat.WirelessTerminalHooks.register(modEventBus);
        }
        ModLog.LOGGER.info("AE2 Intelligence loaded");
    }

    /** 公共初始化：登记杂物元件处理器（须在 AE2 自身的 FMLCommonSetupEvent 之后，契约见 StorageCells.addCellHandler） */
    private void commonSetup(net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event) {
        event.enqueueWork(() -> appeng.api.storage.StorageCells.addCellHandler(
                io.github.madoka520.ae2intelligence.cell.MiscCellHandler.INSTANCE));
    }
}

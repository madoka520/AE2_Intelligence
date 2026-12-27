package io.github.madoka520.ae2intelligence.client;

import appeng.api.util.AEColor;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.client.gui.PatternCacheScreen;
import io.github.madoka520.ae2intelligence.client.gui.browser.RecipeBrowsers;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.event.RecipesUpdatedEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraft.client.gui.screens.MenuScreens;

@EventBusSubscriber(modid = AE2Intelligence.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ClientSetup {

    /** 工具类只放静态成员，禁止实例化 */
    private ClientSetup() {
    }

    // 样板编码/管理终端的发光蒙版分层 tint（display_base 模型，tintindex 1-4）。
    // 参照 AE2 的做法（InitItemColors 给每个 PartItem 注册 StaticItemColor——
    // 终端图标的 bright/medium/dark 分层是灰白底、必须乘色才不是白色；
    // 管理终端物品此前漏注册，图标一直纯白，2026-09-12 实锤补上）。
    // 染色家族与原版区分（2026-09-12 用户定稿"不要完全一样"）：AE2 全部 PartItem
    // 都是 fluix/TRANSPARENT 染色——同染同贴图 = 完全同貌；我们按界面身份色各染
    // 各的：编码终端=紫（树屏主题紫）、管理终端=绿（界面"已有样板"绿），仍走
    // AEColor 色阶变体保证明暗分层，补不透明 alpha（AE2 侧等价 makeOpaque）。
    @SubscribeEvent
    public static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        event.register(tinted(AEColor.PURPLE), AE2Intelligence.SMART_PATTERN_ENCODING_TERMINAL.get());
        event.getItemColors().register(tinted(AEColor.GREEN), AE2Intelligence.SMART_PATTERN_ACCESS_TERMINAL.get());
    }

    /** AEColor 色阶 → 不透明 ItemColor（tintIndex 无对应层返回 -1 = 不染） */
    private static net.minecraft.client.color.item.ItemColor tinted(AEColor color) {
        return (stack, tintIndex) -> {
            int variant = color.getVariantByTintIndex(tintIndex);
            return variant == -1 ? -1 : 0xFF000000 | variant;
        };
    }

    /** 样板缓存空间的容器屏幕（菜单类型在主类注册；打开入口在智能样板管理终端界面）；
     *  样板就地编辑屏幕 = AE2 编码终端界面原样 + 编码按钮提示词换成就地编辑语义
     *  （界面/槽位/交互全原版，样板槽锁定在菜单侧） */
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        // Forge 1.20.1 没有专门的菜单屏幕登记事件：客户端初始化时在主线程登记
        event.enqueueWork(() -> {
            MenuScreens.register(AE2Intelligence.PATTERN_CACHE_MENU.get(), PatternCacheScreen::new);
            MenuScreens.register(io.github.madoka520.ae2intelligence.menu.SmartPatternEditMenu.TYPE, ClientSetup::createEditScreen);
        });
        // 屏幕事件走 Forge 总线（不在上面的模组总线上）
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(ClientSetup::onScreenInit);
    }

    /** 就地编辑屏幕工厂（lambda 隐式参数推不出泛型，落成显式类型的方法引用） */
    private static io.github.madoka520.ae2intelligence.client.gui.SmartPatternEditScreen createEditScreen(
            io.github.madoka520.ae2intelligence.menu.SmartPatternEditMenu menu,
            net.minecraft.world.entity.player.Inventory playerInventory,
            net.minecraft.network.chat.Component title) {
        return new io.github.madoka520.ae2intelligence.client.gui.SmartPatternEditScreen(menu,
                playerInventory, title,
                appeng.client.gui.style.StyleManager.loadStyleDoc(
                        "/screens/terminals/pattern_encoding_terminal.json"));
    }

    /** 服务端配方同步（进世界 / /reload）后失效查看器侧缓存——JEI 收割全量缓存必须重建
     * （JEI reload 不更换 runtime 实例，按实例失效不够；EMI 无缓存，默认空操作）；
     * 收割已知物品集合一并清空（内容可能已变，全量重收） */
    @SubscribeEvent
    public static void onRecipesUpdated(RecipesUpdatedEvent event) {
        RecipeBrowsers.invalidateCaches();
        io.github.madoka520.ae2intelligence.client.gui.browser.TreeHarvest.clearKnownItems();
    }

    /** 任意屏幕初始化后：给"由本模组管理终端代开的对方界面"注入返回按钮（见 TerminalBackButtonHook） */
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        io.github.madoka520.ae2intelligence.client.gui.TerminalBackButtonHook.onScreenInit(event);
    }

}

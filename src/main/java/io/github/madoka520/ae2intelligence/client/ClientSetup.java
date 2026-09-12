package io.github.madoka520.ae2intelligence.client;

import appeng.api.util.AEColor;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.client.gui.PatternCacheScreen;
import io.github.madoka520.ae2intelligence.client.gui.browser.RecipeBrowsers;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = AE2Intelligence.MOD_ID, value = Dist.CLIENT)
public final class ClientSetup {

    /** 工具类只放静态成员，禁止实例化 */
    private ClientSetup() {
    }

    // 样板编码/管理终端的发光蒙版分层 tint（display_base 模型，tintindex 1-4）。
    // 参照 AE2 的做法（InitItemColors 给每个 PartItem 注册 StaticItemColor——
    // 终端图标的 bright/medium/dark 分层是灰白底、必须乘色才不是白色；
    // 管理终端物品此前漏注册，图标一直纯白，2026-09-12 实锤补上）：
    // 用 AE2 API 的 AEColor.Fluix（AEColor.TRANSPARENT）按索引取色阶，不硬编码数值；
    // 补上不透明 alpha（AE2 侧等价于 makeOpaque）。
    @SubscribeEvent
    public static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> {
            int color = AEColor.TRANSPARENT.getVariantByTintIndex(tintIndex);
            return color == -1 ? -1 : 0xFF000000 | color;
        }, AE2Intelligence.SMART_PATTERN_ENCODING_TERMINAL.get(),
                AE2Intelligence.SMART_PATTERN_ACCESS_TERMINAL.get());
    }

    /** 样板缓存空间的容器屏幕（菜单类型在主类注册；打开入口在智能样板管理终端界面）；
     *  样板就地编辑屏幕 = AE2 编码终端界面原样 + 编码按钮提示词换成就地编辑语义
     *  （界面/槽位/交互全原版，样板槽锁定在菜单侧） */
    @SubscribeEvent
    public static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
        event.register(AE2Intelligence.PATTERN_CACHE_MENU.get(), PatternCacheScreen::new);
        event.register(AE2Intelligence.SMART_PATTERN_EDIT_MENU.get(), ClientSetup::createEditScreen);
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
    @SubscribeEvent
    public static void onScreenInit(net.neoforged.neoforge.client.event.ScreenEvent.Init.Post event) {
        io.github.madoka520.ae2intelligence.client.gui.TerminalBackButtonHook.onScreenInit(event);
    }

}

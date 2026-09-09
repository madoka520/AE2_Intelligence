package io.github.madoka520.ae2intelligence.client;

import appeng.api.util.AEColor;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.client.gui.browser.RecipeBrowsers;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

@EventBusSubscriber(modid = AE2Intelligence.MOD_ID, value = Dist.CLIENT)
public final class ClientSetup {

    /** 工具类只放静态成员，禁止实例化 */
    private ClientSetup() {
    }

    // 样板编码终端的发光蒙版分层（display_base 模型，tintindex 1-4）。
    // 参照 ExtendedAE 的做法：用 AE2 API 的 AEColor.Fluix（AEColor.TRANSPARENT）
    // 按索引取色阶，不硬编码数值；补上不透明 alpha（AE2 侧等价于 makeOpaque）。
    @SubscribeEvent
    public static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> {
            int color = AEColor.TRANSPARENT.getVariantByTintIndex(tintIndex);
            return color == -1 ? -1 : 0xFF000000 | color;
        }, AE2Intelligence.SMART_PATTERN_ENCODING_TERMINAL.get());
    }

    /** 服务端配方同步（进世界 / /reload）后失效查看器侧缓存——JEI 收割全量缓存必须重建
     * （JEI reload 不更换 runtime 实例，按实例失效不够；EMI 无缓存，默认空操作）；
     * 收割已知物品集合一并清空（内容可能已变，全量重收） */
    @SubscribeEvent
    public static void onRecipesUpdated(RecipesUpdatedEvent event) {
        RecipeBrowsers.invalidateCaches();
        io.github.madoka520.ae2intelligence.client.gui.browser.TreeHarvest.clearKnownItems();
    }

}

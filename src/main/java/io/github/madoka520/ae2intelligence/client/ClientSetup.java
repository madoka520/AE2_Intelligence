package io.github.madoka520.ae2intelligence.client;

import appeng.api.util.AEColor;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen;
import io.github.madoka520.ae2intelligence.container.SmartTreeMenu;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

@EventBusSubscriber(modid = AE2Intelligence.MOD_ID, value = Dist.CLIENT)
public final class ClientSetup {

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

    @SubscribeEvent
    public static void onRegisterMenuScreens(net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) {
        appeng.init.client.InitScreens.register(event, SmartTreeMenu.TYPE,
                SmartTreeScreen::new, "/screens/smart_tree.json");
    }
}

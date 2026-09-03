package io.github.madoka520.ae2intelligence.client;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

@EventBusSubscriber(modid = AE2Intelligence.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {

    private ClientSetup() {
    }

    // 样板编码终端的发光蒙版分层（display_base 模型）：
    // tintindex 1=dark、2=medium、3=bright、4=colored，颜色乘算在白色蒙版上。
    // AE2 只给自家物品注册了紫色系染色，我们的物品需自行注册，
    // 否则蒙版以纯白渲染，物品图标会变成一块白板。
    @SubscribeEvent
    public static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> switch (tintIndex) {
            case 1 -> 0xFF2AA7B5; // dark：深青
            case 2 -> 0xFF45D6E0; // medium：中青
            case 3 -> 0xFF9BF0F6; // bright：亮青
            case 4 -> 0xFFE5B54B; // colored：金色点缀，呼应样板格中心
            default -> 0xFFFFFFFF;
        }, AE2Intelligence.SMART_PATTERN_ENCODING_TERMINAL.get());
    }
}

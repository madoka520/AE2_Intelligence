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
    // tintindex 1=dark、2=medium、3=bright、4=medium-bright。
    // 色值逐字来自 AE2 源码 AEColor.Fluix（AE2 对自家部件物品的默认染色）：
    // blackVariant=0x5A479E、mediumVariant=0x915DCD、whiteVariant=0xE2A3E3，
    // 第 4 层为 AE2 的算法：白档与中档逐通道取平均；其余索引不染色。
    @SubscribeEvent
    public static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> switch (tintIndex) {
            case 1 -> 0xFF5A479E; // dark
            case 2 -> 0xFF915DCD; // medium
            case 3 -> 0xFFE2A3E3; // bright
            case 4 -> 0xFFB980D8; // medium-bright = avg(white, medium)
            default -> -1;
        }, AE2Intelligence.SMART_PATTERN_ENCODING_TERMINAL.get());
    }
}

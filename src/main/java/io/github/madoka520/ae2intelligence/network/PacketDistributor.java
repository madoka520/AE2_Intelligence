package io.github.madoka520.ae2intelligence.network;

import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * 载荷发送入口（1.20.1 版本线自带的垫片，静态方法名与 1.21 NeoForge 的
 * {@code net.neoforged.neoforge.network.PacketDistributor} 相同）。
 * <p>
 * 两条版本线要共用业务代码、修复靠 cherry-pick 互挑，所以发包处的写法保持与 main 分支一致
 * （{@code PacketDistributor.sendToPlayer / sendToServer}），只是 import 指到这里；
 * 真正的发散在 {@link SmartTreeNetwork} 的通道里。Forge 自己也有一个同名类
 * （{@code net.minecraftforge.network.PacketDistributor}，发往哪里的目标工厂），本包不引用它。
 */
public final class PacketDistributor {

    /** 工具类只放静态成员，禁止实例化 */
    private PacketDistributor() {
    }

    /** 发给指定玩家（服务端用）；Forge 1.20.1 的 PacketTarget 收 Supplier */
    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        SmartTreeNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player), payload);
    }

    /** 发给服务器（客户端用） */
    public static void sendToServer(CustomPacketPayload payload) {
        SmartTreeNetwork.CHANNEL.sendToServer(payload);
    }
}

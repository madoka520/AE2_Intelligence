package io.github.madoka520.ae2intelligence.network.codec;

import net.minecraft.resources.ResourceLocation;

/**
 * 网络载荷标记接口（1.20.1 版本线自带的垫片，形状照 1.21 原版的
 * {@code net.minecraft.network.protocol.common.custom.CustomPacketPayload}）。
 * <p>
 * 1.20.1 的 Forge 用 {@code SimpleChannel} 收发，按注册顺序给载荷编号、不认这个接口——
 * 注册入口在 {@link io.github.madoka520.ae2intelligence.network.SmartTreeNetwork}。
 * 保留它是为了让载荷文件除了 import 一行以外与 main 分支同形。
 */
public interface CustomPacketPayload {

    /** 本载荷的种类 */
    Type<? extends CustomPacketPayload> type();

    /**
     * 载荷种类：注册名是这条载荷固定的身份标签
     *
     * @param id 载荷注册名（两条版本线相同）
     * @param <T> 载荷类型
     */
    record Type<T extends CustomPacketPayload>(ResourceLocation id) {
    }
}

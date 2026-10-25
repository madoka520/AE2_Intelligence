package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S 分流器配置：界面里调整分流阈值/挂载优先级（当前打开的 {@link io.github.madoka520.ae2intelligence.menu.SplitterMenu}
 * 的服务端实例应用——定位不靠坐标，开着界面才能改，天然限定操作者）。
 * 客户端按钮按下即发新值，服务端钳幅后应用，DataSlot 随容器广播回推。
 */
public record SetSplitterConfig(long threshold, int priority) implements CustomPacketPayload {

    public static final Type<SetSplitterConfig> TYPE = new Type<>(AE2Intelligence.id("splitter_config"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetSplitterConfig> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, SetSplitterConfig::threshold,
            ByteBufCodecs.VAR_INT, SetSplitterConfig::priority,
            SetSplitterConfig::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

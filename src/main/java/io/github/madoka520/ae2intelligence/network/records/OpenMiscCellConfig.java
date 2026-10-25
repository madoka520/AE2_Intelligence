package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C 打开智能存储元件 Limit 配置界面：携带当前 Limit（服务端权威值；
 * 档位容量/用量由客户端从手持元件直读）。界面无容器，手持元件右键触发。
 */
public record OpenMiscCellConfig(int threshold) implements CustomPacketPayload {

    public static final Type<OpenMiscCellConfig> TYPE = new Type<>(AE2Intelligence.id("misc_cell_config"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenMiscCellConfig> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpenMiscCellConfig::threshold,
            OpenMiscCellConfig::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

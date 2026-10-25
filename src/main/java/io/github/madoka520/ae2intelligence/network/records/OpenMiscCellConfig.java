package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C 打开杂物元件阈值配置界面：携带当前阈值与已存类型数（服务端权威值；
 * 界面本身无容器，手持元件右键触发）。
 */
public record OpenMiscCellConfig(int threshold, int storedTypes) implements CustomPacketPayload {

    public static final Type<OpenMiscCellConfig> TYPE = new Type<>(AE2Intelligence.id("misc_cell_config"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenMiscCellConfig> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpenMiscCellConfig::threshold,
            ByteBufCodecs.VAR_INT, OpenMiscCellConfig::storedTypes,
            OpenMiscCellConfig::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

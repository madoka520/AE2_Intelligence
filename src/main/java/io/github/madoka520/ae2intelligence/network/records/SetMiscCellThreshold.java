package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S 杂物元件阈值：应用到玩家手中（主手/副手）的杂物存储元件物品堆上
 * （服务端钳幅 1..10 亿；组件写入后随物品栏自动同步回客户端）。
 */
public record SetMiscCellThreshold(int threshold) implements CustomPacketPayload {

    public static final Type<SetMiscCellThreshold> TYPE = new Type<>(AE2Intelligence.id("misc_cell_threshold"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetMiscCellThreshold> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SetMiscCellThreshold::threshold,
            SetMiscCellThreshold::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;

/**
 * S2C 打开智能存储元件 Limit 配置界面：携带当前 Limit（服务端权威值）。
 * 编辑器恒可用——上调由 maxLimitOf 动态钳幅（物品位÷已存类型数，类型上限不得低于
 * 已存类型数），下调与设 0 恒可；档位用量由客户端手持直读。
 */
public record OpenMiscCellConfig(int threshold) implements CustomPacketPayload {

    public static final Type<OpenMiscCellConfig> TYPE = new Type<>(AE2Intelligence.id("misc_cell_config"));

    public static final StreamCodec<FriendlyByteBuf, OpenMiscCellConfig> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpenMiscCellConfig::threshold,
            OpenMiscCellConfig::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

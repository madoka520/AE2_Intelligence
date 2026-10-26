package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C 打开智能存储元件 Limit 配置界面：携带当前 Limit 与<b>空置锁定</b>标记
 * （2026-10-25 用户定稿：类型上限 = 物品位 ÷ Limit 动态跟随，但 Limit 只在元件
 * 空置时可改——locked=true 时界面只读并提示）。档位用量由客户端手持直读。
 */
public record OpenMiscCellConfig(int threshold, boolean locked) implements CustomPacketPayload {

    public static final Type<OpenMiscCellConfig> TYPE = new Type<>(AE2Intelligence.id("misc_cell_config"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenMiscCellConfig> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpenMiscCellConfig::threshold,
            ByteBufCodecs.BOOL, OpenMiscCellConfig::locked,
            OpenMiscCellConfig::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

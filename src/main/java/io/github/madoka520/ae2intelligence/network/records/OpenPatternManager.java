package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;

import java.util.List;

/**
 * S2C 打开样板管理总览：携带部件位与<b>可切换终端清单</b>（内置 AE2 原版样板
 * 访问终端 + 合成融合的其它终端——恒非空，界面"切换终端"按钮常驻，点击轮换目标）。
 */
public record OpenPatternManager(BlockPos pos, Direction side, List<String> switchable,
        boolean viaWut) implements CustomPacketPayload {
    public static final Type<OpenPatternManager> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_open"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenPatternManager> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenPatternManager::pos,
            Direction.STREAM_CODEC, OpenPatternManager::side,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(8)), OpenPatternManager::switchable,
            ByteBufCodecs.BOOL, OpenPatternManager::viaWut,
            OpenPatternManager::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

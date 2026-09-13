package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.network.records.PatternDef;
import io.github.madoka520.ae2intelligence.network.records.EditExistingPattern;

/**
 * C2S 取出网络上已有的样板（样板管理总览单击节点）：从供应器槽位移除该样板并
 * 放入玩家背包。def/index 的匹配语义与 {@link EditExistingPattern} 一致
 * （下标命中且内容一致优先，失配回退按内容匹配）。
 */
public record TakePattern(BlockPos pos, Direction side, PatternDef def, int index)
        implements CustomPacketPayload {
    public static final Type<TakePattern> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_take"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TakePattern> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, TakePattern::pos,
            Direction.STREAM_CODEC, TakePattern::side,
            PatternDef.CODEC, TakePattern::def,
            ByteBufCodecs.VAR_INT, TakePattern::index,
            TakePattern::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

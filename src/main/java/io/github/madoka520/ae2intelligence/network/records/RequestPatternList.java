package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
public record RequestPatternList(BlockPos pos, Direction side, boolean refresh) implements CustomPacketPayload {
    public static final Type<RequestPatternList> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RequestPatternList> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RequestPatternList::pos,
            Direction.STREAM_CODEC, RequestPatternList::side,
            ByteBufCodecs.BOOL, RequestPatternList::refresh,
            RequestPatternList::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

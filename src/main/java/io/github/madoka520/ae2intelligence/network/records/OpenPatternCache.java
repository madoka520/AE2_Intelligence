package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
public record OpenPatternCache(BlockPos pos, Direction side) implements CustomPacketPayload {
    public static final Type<OpenPatternCache> TYPE = new Type<>(AE2Intelligence.id("pattern_cache_open"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenPatternCache> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenPatternCache::pos,
            Direction.STREAM_CODEC, OpenPatternCache::side,
            OpenPatternCache::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
public record OpenPatternCache(TerminalAnchor anchor) implements CustomPacketPayload {
    public static final Type<OpenPatternCache> TYPE = new Type<>(AE2Intelligence.id("pattern_cache_open"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenPatternCache> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, OpenPatternCache::anchor,
            OpenPatternCache::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
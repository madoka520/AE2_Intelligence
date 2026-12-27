package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
public record PatternLink(int from, int to) {
    public static final StreamCodec<FriendlyByteBuf, PatternLink> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PatternLink::from,
            ByteBufCodecs.VAR_INT, PatternLink::to,
            PatternLink::new);
}

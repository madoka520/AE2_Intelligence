package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
public record PatternLink(int from, int to) {
    public static final StreamCodec<RegistryFriendlyByteBuf, PatternLink> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PatternLink::from,
            ByteBufCodecs.VAR_INT, PatternLink::to,
            PatternLink::new);
}

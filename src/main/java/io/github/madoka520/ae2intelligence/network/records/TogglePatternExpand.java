package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
public record TogglePatternExpand(TerminalAnchor anchor, String itemId) implements CustomPacketPayload {
    public static final Type<TogglePatternExpand> TYPE = new Type<>(AE2Intelligence.id("smart_tree_pattern_expand"));
    public static final StreamCodec<FriendlyByteBuf, TogglePatternExpand> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, TogglePatternExpand::anchor,
            ByteBufCodecs.STRING_UTF8, TogglePatternExpand::itemId,
            TogglePatternExpand::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
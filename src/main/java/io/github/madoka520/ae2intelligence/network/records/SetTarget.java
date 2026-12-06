package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
public record SetTarget(TerminalAnchor anchor, String itemId) implements CustomPacketPayload {
    public static final Type<SetTarget> TYPE = new Type<>(AE2Intelligence.id("smart_tree_target"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SetTarget> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, SetTarget::anchor,
            ByteBufCodecs.STRING_UTF8, SetTarget::itemId,
            SetTarget::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
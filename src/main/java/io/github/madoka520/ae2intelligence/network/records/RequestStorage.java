package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
public record RequestStorage(TerminalAnchor anchor) implements CustomPacketPayload {
    public static final Type<RequestStorage> TYPE = new Type<>(AE2Intelligence.id("smart_tree_req_storage"));
    public static final StreamCodec<FriendlyByteBuf, RequestStorage> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, RequestStorage::anchor,
            RequestStorage::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
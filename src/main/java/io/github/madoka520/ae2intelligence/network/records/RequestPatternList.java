package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
public record RequestPatternList(TerminalAnchor anchor, boolean refresh) implements CustomPacketPayload {
    public static final Type<RequestPatternList> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_request"));
    public static final StreamCodec<FriendlyByteBuf, RequestPatternList> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, RequestPatternList::anchor,
            ByteBufCodecs.BOOL, RequestPatternList::refresh,
            RequestPatternList::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
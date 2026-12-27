package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
public record ToggleMachineBlacklist(TerminalAnchor anchor, String machineKey) implements CustomPacketPayload {
    public static final Type<ToggleMachineBlacklist> TYPE = new Type<>(AE2Intelligence.id("smart_tree_machine_blacklist"));
    public static final StreamCodec<FriendlyByteBuf, ToggleMachineBlacklist> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, ToggleMachineBlacklist::anchor,
            ByteBufCodecs.STRING_UTF8, ToggleMachineBlacklist::machineKey,
            ToggleMachineBlacklist::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
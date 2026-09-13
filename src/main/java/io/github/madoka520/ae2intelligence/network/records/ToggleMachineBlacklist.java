package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
public record ToggleMachineBlacklist(BlockPos pos, Direction side, String machineKey) implements CustomPacketPayload {
    public static final Type<ToggleMachineBlacklist> TYPE = new Type<>(AE2Intelligence.id("smart_tree_machine_blacklist"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ToggleMachineBlacklist> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ToggleMachineBlacklist::pos,
            Direction.STREAM_CODEC, ToggleMachineBlacklist::side,
            ByteBufCodecs.STRING_UTF8, ToggleMachineBlacklist::machineKey,
            ToggleMachineBlacklist::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

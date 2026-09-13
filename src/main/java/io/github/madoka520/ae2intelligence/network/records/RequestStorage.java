package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
public record RequestStorage(BlockPos pos, Direction side) implements CustomPacketPayload {
    public static final Type<RequestStorage> TYPE = new Type<>(AE2Intelligence.id("smart_tree_req_storage"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RequestStorage> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RequestStorage::pos,
            Direction.STREAM_CODEC, RequestStorage::side,
            RequestStorage::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

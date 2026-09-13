package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
public record SelectRecipe(BlockPos pos, Direction side, String itemId, String recipeId, String machineId) implements CustomPacketPayload {
    public static final Type<SelectRecipe> TYPE = new Type<>(AE2Intelligence.id("smart_tree_select_recipe"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SelectRecipe> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SelectRecipe::pos,
            Direction.STREAM_CODEC, SelectRecipe::side,
            ByteBufCodecs.STRING_UTF8, SelectRecipe::itemId,
            ByteBufCodecs.STRING_UTF8, SelectRecipe::recipeId,
            ByteBufCodecs.STRING_UTF8, SelectRecipe::machineId,
            SelectRecipe::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

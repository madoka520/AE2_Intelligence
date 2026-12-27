package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
public record SelectRecipe(TerminalAnchor anchor, String itemId, String recipeId, String machineId) implements CustomPacketPayload {
    public static final Type<SelectRecipe> TYPE = new Type<>(AE2Intelligence.id("smart_tree_select_recipe"));
    public static final StreamCodec<FriendlyByteBuf, SelectRecipe> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, SelectRecipe::anchor,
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
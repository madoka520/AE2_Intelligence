package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
import java.util.List;
import io.github.madoka520.ae2intelligence.crafting.records.ExternalRecipeDef;
public record ExternalRecipes(TerminalAnchor anchor, List<ExternalRecipeDef> defs) implements CustomPacketPayload {
    public static final Type<ExternalRecipes> TYPE = new Type<>(AE2Intelligence.id("smart_tree_external"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExternalRecipes> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, ExternalRecipes::anchor,
            ExternalRecipeDef.CODEC.apply(ByteBufCodecs.list(256)), ExternalRecipes::defs,
            ExternalRecipes::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
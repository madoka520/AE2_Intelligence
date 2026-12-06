package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
import java.util.List;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;
public record ChemicalRecipes(TerminalAnchor anchor, List<MaterialRecipeDef> defs) implements CustomPacketPayload {
    public static final Type<ChemicalRecipes> TYPE = new Type<>(AE2Intelligence.id("smart_tree_chemical"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ChemicalRecipes> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, ChemicalRecipes::anchor,
            MaterialRecipeDef.CODEC.apply(ByteBufCodecs.list(64)), ChemicalRecipes::defs,
            ChemicalRecipes::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
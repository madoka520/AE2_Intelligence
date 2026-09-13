package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
public record OpenPatternEditor(BlockPos pos, Direction side, String itemId, String recipeId,
                                String materialSpec) implements CustomPacketPayload {
    public static final Type<OpenPatternEditor> TYPE = new Type<>(AE2Intelligence.id("smart_tree_open_editor"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenPatternEditor> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenPatternEditor::pos,
            Direction.STREAM_CODEC, OpenPatternEditor::side,
            ByteBufCodecs.STRING_UTF8, OpenPatternEditor::itemId,
            ByteBufCodecs.STRING_UTF8, OpenPatternEditor::recipeId,
            ByteBufCodecs.STRING_UTF8, OpenPatternEditor::materialSpec,
            OpenPatternEditor::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

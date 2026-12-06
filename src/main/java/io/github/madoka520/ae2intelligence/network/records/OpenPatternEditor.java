package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
public record OpenPatternEditor(TerminalAnchor anchor, String itemId, String recipeId,
                                String materialSpec) implements CustomPacketPayload {
    public static final Type<OpenPatternEditor> TYPE = new Type<>(AE2Intelligence.id("smart_tree_open_editor"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenPatternEditor> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, OpenPatternEditor::anchor,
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
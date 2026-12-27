package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
public record OpenPatternEditor(TerminalAnchor anchor, String itemId, String recipeId,
                                String materialSpec) implements CustomPacketPayload {
    public static final Type<OpenPatternEditor> TYPE = new Type<>(AE2Intelligence.id("smart_tree_open_editor"));
    public static final StreamCodec<FriendlyByteBuf, OpenPatternEditor> CODEC = StreamCodec.composite(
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
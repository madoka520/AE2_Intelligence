package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
public record OpenScreen(BlockPos pos, Direction side, boolean viaWut,
                         java.util.List<String> encodingTerminals) implements CustomPacketPayload {
    public static final Type<OpenScreen> TYPE = new Type<>(AE2Intelligence.id("smart_tree_open"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenScreen> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenScreen::pos,
            Direction.STREAM_CODEC, OpenScreen::side,
                ByteBufCodecs.BOOL, OpenScreen::viaWut,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(16)), OpenScreen::encodingTerminals,
            OpenScreen::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S 切换到融合的样板管理终端（总览界面"切换终端"按钮）：服务端校验该终端
 * 确在部件融合清单里，再以本部件为宿主代开对方菜单。
 */
public record SwitchPatternTerminal(BlockPos pos, Direction side, String terminalId)
        implements CustomPacketPayload {
    public static final Type<SwitchPatternTerminal> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_switch"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SwitchPatternTerminal> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SwitchPatternTerminal::pos,
            Direction.STREAM_CODEC, SwitchPatternTerminal::side,
            ByteBufCodecs.STRING_UTF8, SwitchPatternTerminal::terminalId,
            SwitchPatternTerminal::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

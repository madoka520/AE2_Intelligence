package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;

/**
 * C2S 切换到融合的样板管理终端（总览界面"切换终端"按钮）：服务端校验该终端
 * 确在部件融合清单里，再以本部件为宿主代开对方菜单。
 */
public record SwitchPatternTerminal(TerminalAnchor anchor, String terminalId)
        implements CustomPacketPayload {
    public static final Type<SwitchPatternTerminal> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_switch"));
    public static final StreamCodec<FriendlyByteBuf, SwitchPatternTerminal> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, SwitchPatternTerminal::anchor,
            ByteBufCodecs.STRING_UTF8, SwitchPatternTerminal::terminalId,
            SwitchPatternTerminal::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
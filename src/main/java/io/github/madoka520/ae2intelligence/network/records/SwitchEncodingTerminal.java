package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.network.records.SwitchPatternTerminal;

/**
 * C2S 切换到原版样板编码终端界面：树屏标题行"切换终端"按钮发出——智能编码终端
 * 部件本就继承 AE2 原版编码终端部件（宿主契约天然满足），服务端以本部件为宿主
 * 代开原版 {@code PatternEncodingTermMenu}（手动自由挑输入做自定义样板的缺口由
 * 原版界面补齐）。切回 = 关掉原版界面重新右键本部件（或界面里的返回按钮，
 * 见 TerminalBackButtonHook）。固定单一目标，无需轮换清单（与管理终端的融合
 * 切换 {@link SwitchPatternTerminal} 区分）。
 */
public record SwitchEncodingTerminal(BlockPos pos, Direction side) implements CustomPacketPayload {

    public static final Type<SwitchEncodingTerminal> TYPE =
            new Type<>(AE2Intelligence.id("encoding_terminal_switch"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SwitchEncodingTerminal> CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, SwitchEncodingTerminal::pos,
                    Direction.STREAM_CODEC, SwitchEncodingTerminal::side,
                    SwitchEncodingTerminal::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

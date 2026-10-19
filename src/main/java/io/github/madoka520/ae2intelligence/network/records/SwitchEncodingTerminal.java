package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S 切换到原版样板编码终端界面：树屏标题行"切换终端"按钮发出——智能编码终端
 * 部件本就继承 AE2 原版编码终端部件（宿主契约天然满足），服务端以本部件为宿主
 * 代开原版 {@code PatternEncodingTermMenu}（手动自由挑输入做自定义样板的缺口由
 * 原版界面补齐）。切回 = 关掉原版界面重新右键本部件（或界面里的返回按钮，
 * 见 TerminalBackButtonHook）。
 * <p>target 非空 = 融合的编码终端 id（2026-10-19 用户定稿"无线智能编码终端也可经
 * 合成添加同类编码终端"）：以玩家背包里的无线智能编码终端堆为宿主 MenuOpener
 * 代开对方菜单（物品宿主菜单）。空串 = 内置原版编码终端（兼容原有语义）。
 */
public record SwitchEncodingTerminal(BlockPos pos, Direction side, String target) implements CustomPacketPayload {

    public SwitchEncodingTerminal {
        target = target == null ? "" : target;
    }

    public static final Type<SwitchEncodingTerminal> TYPE =
            new Type<>(AE2Intelligence.id("encoding_terminal_switch"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SwitchEncodingTerminal> CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, SwitchEncodingTerminal::pos,
                    Direction.STREAM_CODEC, SwitchEncodingTerminal::side,
                    ByteBufCodecs.STRING_UTF8, SwitchEncodingTerminal::target,
                    SwitchEncodingTerminal::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

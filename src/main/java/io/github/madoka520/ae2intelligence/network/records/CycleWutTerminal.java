package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S 无线通用终端切换：本模组自研界面（树/管理总览——空壳菜单）里发 Ae2wtlibAPI 的
 * {@code CycleTerminalPacket} 会被服务端拒识（其要求当前菜单是 AE2 菜单且宿主为
 * 无线通用终端物品），故自带载荷：服务端在玩家背包里定位无线通用终端并切换到
 * 下一个/上一个已注册终端（{@code backward} = 右键反向，见 compat/WutCycling）。
 */
public record CycleWutTerminal(boolean backward) implements CustomPacketPayload {

    public static final Type<CycleWutTerminal> TYPE = new Type<>(AE2Intelligence.id("wut_cycle"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CycleWutTerminal> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, CycleWutTerminal::backward,
            CycleWutTerminal::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S 无线通用终端切换：本模组自研界面（树/管理总览——没有服务端菜单）里发的切换请求，
 * 服务端逻辑与 ae2wtlib 自家按钮的 {@code CycleTerminalPacket} 逐行一致（见 compat/WutCycling）。
 * {@code backward} = 右键反向（上一个）；{@code manager} = 发自哪一侧的界面（样板管理总览
 * = true，合成树 = false）——ae2wtlib 从当前菜单取定位器，本模组没有服务端菜单，靠它找到
 * 打开该界面的无线会话，再取会话记下的那台 WUT。
 */
public record CycleWutTerminal(boolean backward, boolean manager) implements CustomPacketPayload {

    public static final Type<CycleWutTerminal> TYPE = new Type<>(AE2Intelligence.id("wut_cycle"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CycleWutTerminal> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, CycleWutTerminal::backward,
            ByteBufCodecs.BOOL, CycleWutTerminal::manager,
            CycleWutTerminal::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

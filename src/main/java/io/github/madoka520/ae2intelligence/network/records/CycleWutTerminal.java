package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S 无线通用终端切换·<b>旧版 ae2wtlib（&lt;19.5.0）路径</b>：本模组自研界面（树/管理
 * 总览——没有服务端菜单）里发的循环切换请求，服务端逻辑与旧版 ae2wtlib 自家按钮的
 * {@code CycleTerminalPacket} 逐行一致（见 compat/WutCycling）。新版（带终端选择）走
 * {@link SelectWutTerminal}，客户端按 ae2wtlib 版本号二选一（WutCycling.hasTerminalSelection）。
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

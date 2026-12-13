package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S 在无线通用终端的<b>终端选择小窗</b>里选一台终端（<b>新版 ae2wtlib ≥19.5.0 路径</b>；
 * 旧版走 {@link CycleWutTerminal}，客户端按 ae2wtlib 版本号二选一——WutCycling.hasTerminalSelection）：
 * 服务端逻辑与新版按钮的 {@code SelectTerminalPacket} 逐行一致（见 compat/WutCycling）。
 * {@code terminal} = 所选终端的
 * 注册名（{@code WTDefinition.terminalName}）；{@code manager} = 发自哪一侧的界面（样板管理
 * 总览 = true，合成树 = false）——ae2wtlib 从当前菜单取定位器，本模组自研界面没有服务端菜单，
 * 靠它找到打开该界面的无线会话，再取会话记下的那台 WUT。
 */
public record SelectWutTerminal(String terminal, boolean manager) implements CustomPacketPayload {

    public static final Type<SelectWutTerminal> TYPE = new Type<>(AE2Intelligence.id("wut_select"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SelectWutTerminal> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, SelectWutTerminal::terminal,
            ByteBufCodecs.BOOL, SelectWutTerminal::manager,
            SelectWutTerminal::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

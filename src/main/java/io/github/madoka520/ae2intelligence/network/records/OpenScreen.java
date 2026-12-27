package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;

/**
 * S2C 打开合成树屏。{@code viaWut} = 本次经无线通用终端分派打开（才显示切换按钮）；
 * {@code wutSlot} = 那台无线通用终端在玩家背包里的槽位（切换按钮 tooltip 与终端选择小窗
 * 据此取<b>同一台</b> WUT（对齐 ae2wtlib 用菜单宿主堆）；非经 WUT / 不是背包定位 = -1）。
 */
public record OpenScreen(TerminalAnchor anchor, boolean viaWut, int wutSlot) implements CustomPacketPayload {
    public static final Type<OpenScreen> TYPE = new Type<>(AE2Intelligence.id("smart_tree_open"));
    public static final StreamCodec<FriendlyByteBuf, OpenScreen> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, OpenScreen::anchor,
                ByteBufCodecs.BOOL, OpenScreen::viaWut,
                ByteBufCodecs.VAR_INT, OpenScreen::wutSlot,
            OpenScreen::new);

    /** 有线部件的打开（不经无线通用终端，wutSlot = -1） */
    public OpenScreen(TerminalAnchor anchor, boolean viaWut) {
        this(anchor, viaWut, -1);
    }

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

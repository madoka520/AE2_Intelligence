package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;

import java.util.List;

/**
 * S2C 打开样板管理总览：携带部件位与<b>可切换终端清单</b>（内置 AE2 原版样板
 * 访问终端 + 合成融合的其它终端——恒非空，界面"切换终端"按钮常驻，点击轮换目标）。
 * {@code wutSlot} = 经无线通用终端打开时那台 WUT 在玩家背包里的槽位（切换按钮 tooltip 与
 * 终端选择小窗取<b>同一台</b>；非经 WUT / 不是背包定位 = -1，见 OpenScreen）。
 */
public record OpenPatternManager(TerminalAnchor anchor, List<String> switchable,
        boolean viaWut, int wutSlot) implements CustomPacketPayload {
    public static final Type<OpenPatternManager> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_open"));
    public static final StreamCodec<FriendlyByteBuf, OpenPatternManager> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, OpenPatternManager::anchor,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(8)), OpenPatternManager::switchable,
            ByteBufCodecs.BOOL, OpenPatternManager::viaWut,
            ByteBufCodecs.VAR_INT, OpenPatternManager::wutSlot,
            OpenPatternManager::new);

    /** 无 WUT 槽位的打开（有线部件 / 经 WUT 但定位不在背包：wutSlot = -1） */
    public OpenPatternManager(TerminalAnchor anchor, List<String> switchable, boolean viaWut) {
        this(anchor, switchable, viaWut, -1);
    }

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
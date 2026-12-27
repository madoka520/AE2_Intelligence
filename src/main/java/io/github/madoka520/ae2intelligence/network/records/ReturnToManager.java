package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;

/**
 * C2S 返回样板管理总览：子界面（样板缓存等）的"返回"按钮发出——服务端关掉当前
 * 容器后重发 {@link OpenPatternManager}（清单按玩家视角合并）。2026-09-12 用户定稿
 * "加返回按钮"取代此前的关闭自动回总览。
 */
public record ReturnToManager(TerminalAnchor anchor) implements CustomPacketPayload {

    public static final Type<ReturnToManager> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_return"));

    public static final StreamCodec<FriendlyByteBuf, ReturnToManager> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, ReturnToManager::anchor,
            ReturnToManager::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.core.ModIds;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S 返回样板管理总览：子界面（样板缓存等）的"返回"按钮发出——服务端关掉当前
 * 容器后重发 {@link OpenPatternManager}（清单按玩家视角合并）。
 */
public record ReturnToManager(TerminalAnchor anchor) implements CustomPacketPayload {

    public static final Type<ReturnToManager> TYPE = new Type<>(ModIds.id("pattern_manager_return"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ReturnToManager> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, ReturnToManager::anchor,
            ReturnToManager::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
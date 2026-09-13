package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternManager;

/**
 * C2S 返回样板管理总览：子界面（样板缓存等）的"返回"按钮发出——服务端关掉当前
 * 容器后重发 {@link OpenPatternManager}（清单按玩家视角合并）。2026-09-12 用户定稿
 * "加返回按钮"取代此前的关闭自动回总览。
 */
public record ReturnToManager(BlockPos pos, Direction side) implements CustomPacketPayload {

    public static final Type<ReturnToManager> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_return"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ReturnToManager> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ReturnToManager::pos,
            Direction.STREAM_CODEC, ReturnToManager::side,
            ReturnToManager::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

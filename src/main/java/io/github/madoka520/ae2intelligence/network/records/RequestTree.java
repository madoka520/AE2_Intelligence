package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;

/**
 * C2S 请求合成树数据（2026-09-19 客户端驱动开屏：面板先渲染出第一帧带加载动画，
 * 屏幕 render 首帧主动发本载荷，服务端再采集存储清单 + 解析发送整树——服务端
 * 不再在开屏同刻推送，首开的重活不再与建屏同帧叠加，用户实锤"所谓加载动画
 * 根本不会被看到"后定稿"先打开面板再去请求数据"）
 */
public record RequestTree(BlockPos pos, Direction side) implements CustomPacketPayload {
    public static final Type<RequestTree> TYPE = new Type<>(AE2Intelligence.id("smart_tree_req_tree"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RequestTree> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RequestTree::pos,
            Direction.STREAM_CODEC, RequestTree::side,
            RequestTree::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

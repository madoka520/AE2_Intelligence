package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.core.ModIds;

/**
 * C2S 请求合成树数据（客户端驱动开屏）：屏幕 render 首帧主动发本载荷，服务端再
 * 采集存储清单 + 解析发送整树——面板已先渲染出带加载动画的第一帧，首开的重活
 * 不与建屏同帧叠加，加载动画真实可见。
 */
public record RequestTree(TerminalAnchor anchor) implements CustomPacketPayload {
    public static final Type<RequestTree> TYPE = new Type<>(ModIds.id("smart_tree_req_tree"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RequestTree> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, RequestTree::anchor,
            RequestTree::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;

/**
 * C2S 请求加载一个未加载节点（TREE_SPEC S-58）：key = 节点身份键（物品 id / 材料自描述键，
 * 与截断/选择同一键空间）。服务端把它记入会话展开名单后整树重解析重发——名单内的键不受
 * 自动深度与深度硬上限约束；预算若仍不足，它照旧是未加载节点。
 */
public record ExpandNode(TerminalAnchor anchor, String key) implements CustomPacketPayload {
    public static final Type<ExpandNode> TYPE = new Type<>(AE2Intelligence.id("smart_tree_expand_node"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExpandNode> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, ExpandNode::anchor,
            ByteBufCodecs.STRING_UTF8, ExpandNode::key,
            ExpandNode::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

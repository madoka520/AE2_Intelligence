package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
/**
 * 树数据载荷。单字符串超过 32767 字符会让 STRING_UTF8 编码抛异常、直接踢掉连接
 * （2026-09-05 赛特斯环配方展开后树膨胀到 38K 字符触发过），
 * 因此服务端统一经 {@link SmartTreeNetwork#sendTreeData} 按 ~30000 字符分块发送，客户端组装。
 */
public record TreeDataPayload(String data, int partIndex, int partCount) implements CustomPacketPayload {
    public static final Type<TreeDataPayload> TYPE = new Type<>(AE2Intelligence.id("smart_tree_data"));
    public static final StreamCodec<FriendlyByteBuf, TreeDataPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, TreeDataPayload::data,
            ByteBufCodecs.VAR_INT, TreeDataPayload::partIndex,
            ByteBufCodecs.VAR_INT, TreeDataPayload::partCount,
            TreeDataPayload::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

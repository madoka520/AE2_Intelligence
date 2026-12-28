package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.core.ModIds;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
/**
 * 树数据载荷。单字符串超过 32767 字符会让 STRING_UTF8 编码抛异常、直接踢掉连接
 * （2026-09-05 赛特斯环配方展开后树膨胀到 38K 字符触发过），
 * 因此服务端统一经 {@link #send} 按 ~30000 字符分块发送，客户端组装。
 */
public record TreeDataPayload(String data, int partIndex, int partCount) implements CustomPacketPayload {
    public static final Type<TreeDataPayload> TYPE = new Type<>(ModIds.id("smart_tree_data"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TreeDataPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, TreeDataPayload::data,
            ByteBufCodecs.VAR_INT, TreeDataPayload::partIndex,
            ByteBufCodecs.VAR_INT, TreeDataPayload::partCount,
            TreeDataPayload::new);

    /** 单块字符数（低于 32767 的 STRING_UTF8 硬上限，留出余量） */
    private static final int TREE_CHUNK = 30000;

    /** 服务端发送树数据的唯一入口：超长自动分块（原因见类注释） */
    public static void send(ServerPlayer player, String data) {
        if (data.length() <= TREE_CHUNK) {
            PacketDistributor.sendToPlayer(player, new TreeDataPayload(data, 0, 1));
            return;
        }
        int count = (data.length() + TREE_CHUNK - 1) / TREE_CHUNK;
        for (int i = 0; i < count; i++) {
            PacketDistributor.sendToPlayer(player, new TreeDataPayload(
                    data.substring(i * TREE_CHUNK, Math.min(data.length(), (i + 1) * TREE_CHUNK)), i, count));
        }
    }

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

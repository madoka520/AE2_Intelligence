package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;

/**
 * C2S 展开/收起某物品的更多配方分支（S-52 分页）：点击树上"展开节点"（fn="x"）发出——
 * collapse=false 可见分支数 +5 / true 收回 5 条（下限 8），全局记忆跨终端共享，服务端重发树。
 */
public record ExpandBranches(BlockPos pos, Direction side, String itemId, boolean collapse) implements CustomPacketPayload {

    public static final Type<ExpandBranches> TYPE =
            new Type<>(AE2Intelligence.id("smart_tree_expand_branches"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ExpandBranches> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ExpandBranches::pos,
            Direction.STREAM_CODEC, ExpandBranches::side,
            ByteBufCodecs.STRING_UTF8, ExpandBranches::itemId,
            ByteBufCodecs.BOOL, ExpandBranches::collapse,
            ExpandBranches::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

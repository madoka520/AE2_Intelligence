package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;

/**
 * C2S 展开某物品的更多配方分支（S-52 分页）：点击树上"展开节点"（fn="x"）发出——
 * 服务端把全局记忆里该物品的可见分支数 +5 后重发树（跨终端共享）。
 */
public record ExpandBranches(BlockPos pos, Direction side, String itemId) implements CustomPacketPayload {

    public static final Type<ExpandBranches> TYPE =
            new Type<>(AE2Intelligence.id("smart_tree_expand_branches"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ExpandBranches> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ExpandBranches::pos,
            Direction.STREAM_CODEC, ExpandBranches::side,
            ByteBufCodecs.STRING_UTF8, ExpandBranches::itemId,
            ExpandBranches::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

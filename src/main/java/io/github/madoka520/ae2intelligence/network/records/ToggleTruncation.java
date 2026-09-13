package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;
/**
 * 切换截断（物品或材料节点）。itemId 为<b>自描述键</b>：物品 id（"命名空间:路径"）
 * 或材料键（"键空间:id"，如 "chem:mekanism:hydrogen"）——服务端按
 * {@link io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec#isMaterialKey} 路由，
 * 不再需要 boolean 类型标记（第三个键空间也能表达）。
 */
public record ToggleTruncation(BlockPos pos, Direction side, String itemId) implements CustomPacketPayload {
    public static final Type<ToggleTruncation> TYPE = new Type<>(AE2Intelligence.id("smart_tree_toggle"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ToggleTruncation> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ToggleTruncation::pos,
            Direction.STREAM_CODEC, ToggleTruncation::side,
            ByteBufCodecs.STRING_UTF8, ToggleTruncation::itemId,
            ToggleTruncation::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

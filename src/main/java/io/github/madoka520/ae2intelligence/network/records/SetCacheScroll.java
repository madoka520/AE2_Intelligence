package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S 样板缓存滚动同步：客户端把可视窗口偏移（滚动行）同步给服务端菜单——
 * 两端视图必须一致，点击的格序号才能对上底层库存（客户端先行生效 + 此包对齐，
 * 服务端 {@code serverScrollTo} 后立即推送可见内容）。
 */
public record SetCacheScroll(BlockPos pos, Direction side, int scrollRows) implements CustomPacketPayload {

    public static final Type<SetCacheScroll> TYPE = new Type<>(AE2Intelligence.id("pattern_cache_scroll"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetCacheScroll> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SetCacheScroll::pos,
            Direction.STREAM_CODEC, SetCacheScroll::side,
            ByteBufCodecs.VAR_INT, SetCacheScroll::scrollRows,
            SetCacheScroll::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;

/**
 * C2S 样板缓存滚动同步：客户端把可视窗口偏移（滚动行）同步给服务端菜单——
 * 两端视图必须一致，点击的格序号才能对上底层库存（客户端先行生效 + 此包对齐，
 * 服务端 {@code serverScrollTo} 后立即推送可见内容）。
 */
public record SetCacheScroll(TerminalAnchor anchor, int scrollRows) implements CustomPacketPayload {

    public static final Type<SetCacheScroll> TYPE = new Type<>(AE2Intelligence.id("pattern_cache_scroll"));

    public static final StreamCodec<FriendlyByteBuf, SetCacheScroll> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, SetCacheScroll::anchor,
            ByteBufCodecs.VAR_INT, SetCacheScroll::scrollRows,
            SetCacheScroll::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
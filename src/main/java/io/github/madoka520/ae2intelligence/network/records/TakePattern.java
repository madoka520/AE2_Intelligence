package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;

/**
 * C2S 取出网络上已有的样板（样板管理总览单击节点）：从供应器槽位移除该样板并
 * 放入玩家背包。def/index 的匹配语义与 {@link EditExistingPattern} 一致
 * （下标命中且内容一致优先，失配回退按内容匹配）。
 */
public record TakePattern(TerminalAnchor anchor, PatternDef def, int index)
        implements CustomPacketPayload {
    public static final Type<TakePattern> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_take"));
    public static final StreamCodec<FriendlyByteBuf, TakePattern> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, TakePattern::anchor,
            PatternDef.CODEC, TakePattern::def,
            ByteBufCodecs.VAR_INT, TakePattern::index,
            TakePattern::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
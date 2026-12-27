package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;

/**
 * C2S 编辑网络上已有的样板（样板管理总览双击节点）：
 * def = 客户端节点携带的样板定义（服务端重扫后按下标/内容匹配真实样板堆），
 * index = 该定义在清单全序列中的下标（扫描输出稳定排序，双端一致；
 * 下标失配时回退按 def 内容匹配——清单在两次轮询间变化也不至于点错）。
 */
public record EditExistingPattern(TerminalAnchor anchor, PatternDef def, int index)
        implements CustomPacketPayload {
    public static final Type<EditExistingPattern> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_edit"));
    public static final StreamCodec<FriendlyByteBuf, EditExistingPattern> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, EditExistingPattern::anchor,
            PatternDef.CODEC, EditExistingPattern::def,
            ByteBufCodecs.VAR_INT, EditExistingPattern::index,
            EditExistingPattern::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
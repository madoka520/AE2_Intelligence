package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
import java.util.List;
/**
 * S2C 样板清单分块：offset = 本块首条在全序列中的下标（客户端按下标拼装全序列）；
 * last = 末块，links 只随末块发送（全局下标对）。
 * 节点 = <b>每条样板</b>（不是产物物品），分组 = 样板类型（配方类型 id），
 * 连线 = 同类型样板间的 产物→输入 关系
 */
public record PatternGraph(TerminalAnchor anchor, boolean last, int offset,
                           List<PatternDef> defs, List<PatternLink> links) implements CustomPacketPayload {
    public static final Type<PatternGraph> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_list"));
    public static final StreamCodec<FriendlyByteBuf, PatternGraph> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, PatternGraph::anchor,
            ByteBufCodecs.BOOL, PatternGraph::last,
            ByteBufCodecs.VAR_INT, PatternGraph::offset,
            PatternDef.CODEC.apply(ByteBufCodecs.list(128)), PatternGraph::defs,
            PatternLink.CODEC.apply(ByteBufCodecs.list(2000)), PatternGraph::links,
            PatternGraph::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
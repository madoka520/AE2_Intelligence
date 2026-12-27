package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;

/**
 * C2S 返回智能合成树界面：原版样板编码终端界面里的"返回"按钮发出（经
 * TerminalBackButtonHook 注入）——服务端关掉当前容器后重走开树三连
 * （打开界面/存储清单/树数据，见部件 reopenTree）。WUT 会话标记沿用部件
 * 记忆，返回后切换按钮可见性与原会话一致。
 */
public record ReturnToTree(TerminalAnchor anchor) implements CustomPacketPayload {

    public static final Type<ReturnToTree> TYPE =
            new Type<>(AE2Intelligence.id("smart_tree_return"));

    public static final StreamCodec<FriendlyByteBuf, ReturnToTree> CODEC =
            StreamCodec.composite(
                    TerminalAnchor.STREAM_CODEC, ReturnToTree::anchor,
                    ReturnToTree::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
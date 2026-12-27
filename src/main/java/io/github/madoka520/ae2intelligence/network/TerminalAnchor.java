package io.github.madoka520.ae2intelligence.network;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;

import javax.annotation.Nullable;

/**
 * 终端会话锚点：载荷里"本次交互归属于哪个终端"的自描述标识，两种形态：
 * <ul>
 * <li><b>有线锚</b> = 部件的世界坐标（{@code BlockPos + Direction}，经
 * {@code CableBusBlockEntity.getPart(side)} 解析回部件实例）；</li>
 * <li><b>无线哨兵</b>（{@link #WIRELESS}，pos 为 null）= 无线会话的空坐标哨兵形态
 * （本分支 1.20.1 不带无线终端，该形态保留为协议兼容，当前链路不会产生它）。</li>
 * </ul>
 * 全部 C2S/S2C 终端载荷的 {@code pos + side} 两字段统一并成本字段——字段数变化使
 * 全部构造点在编译期强制暴露，杜绝静默漏改。
 */
public record TerminalAnchor(@Nullable BlockPos pos, @Nullable Direction side) {

    /** 无线会话哨兵（record 无状态，单例共享即可） */
    public static final TerminalAnchor WIRELESS = new TerminalAnchor(null, null);

    /** 有线部件锚工厂（坐标 + 朝向） */
    public static TerminalAnchor of(BlockPos pos, Direction side) {
        return new TerminalAnchor(pos, side);
    }

    /** 是否无线会话锚 */
    public boolean wireless() {
        return pos == null;
    }

    /** 载荷编解码：先写无线位；有线再跟坐标 + 朝向（无线省 7 字节/包，批量编码 128 条/包有感） */
    public static final StreamCodec<FriendlyByteBuf, TerminalAnchor> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public TerminalAnchor decode(FriendlyByteBuf buf) {
                    if (buf.readBoolean()) {
                        return WIRELESS;
                    }
                    return new TerminalAnchor(buf.readBlockPos(), buf.readEnum(Direction.class));
                }

                @Override
                public void encode(FriendlyByteBuf buf, TerminalAnchor anchor) {
                    buf.writeBoolean(anchor.wireless());
                    if (!anchor.wireless()) {
                        buf.writeBlockPos(anchor.pos);
                        buf.writeEnum(anchor.side);
                    }
                }
            };
}

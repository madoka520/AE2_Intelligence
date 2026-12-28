package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import javax.annotation.Nullable;

/**
 * 终端会话锚点：载荷里"本次交互归属于哪个终端"的自描述标识，两种形态：
 * <ul>
 * <li><b>有线锚</b> = 部件的世界坐标（{@code BlockPos + Direction}，经
 * {@code CableBusBlockEntity.getPart(side)} 解析回部件实例）；</li>
 * <li><b>无线哨兵</b>（{@link #WIRELESS}，pos 为 null）= 服务端按玩家 UUID 取
 * {@link io.github.madoka520.ae2intelligence.item.WirelessTerminalSessions} 的无线会话
 * ——不要求网络里存在有线部件（2026-12-07 用户定稿"禁止保留部件依赖"，无线终端
 * 物品自持会话：链接上网络即可用）。附带收益：无线锚不再按 {@code player.level()}
 * 查方块，量子桥卡跨维度会话不再静默失败。</li>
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
    public static final StreamCodec<RegistryFriendlyByteBuf, TerminalAnchor> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public TerminalAnchor decode(RegistryFriendlyByteBuf buf) {
                    if (buf.readBoolean()) {
                        return WIRELESS;
                    }
                    return new TerminalAnchor(buf.readBlockPos(), buf.readEnum(Direction.class));
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, TerminalAnchor anchor) {
                    buf.writeBoolean(anchor.wireless());
                    if (!anchor.wireless()) {
                        buf.writeBlockPos(anchor.pos);
                        buf.writeEnum(anchor.side);
                    }
                }
            };
}

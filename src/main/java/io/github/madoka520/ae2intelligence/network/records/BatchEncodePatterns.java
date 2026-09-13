package io.github.madoka520.ae2intelligence.network.records;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/**
 * C2S 批量编码样板（阶段 C）：客户端按当前树行组好计划——树上每个还没有样板的物品节点
 * 一条（引用节点跳过、函数定义组照收），recipeId 为节点选定的配方，
 * machineItemId 为客户端机器行的首选/选中机器物品（服务端据此匹配贴着该机器的供应器）。
 * 服务端校验网络已有样板（跳过）、消耗背包空白样板后编码投放
 * （合成样板 → 分子装配室样板槽；处理样板 → 贴机器的供应器），聊天栏回报统计。
 */
public record BatchEncodePatterns(BlockPos pos, Direction side, List<Entry> entries)
        implements CustomPacketPayload {

    public static final Type<BatchEncodePatterns> TYPE = new Type<>(AE2Intelligence.id("smart_tree_batch_encode"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BatchEncodePatterns> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BatchEncodePatterns::pos,
            Direction.STREAM_CODEC, BatchEncodePatterns::side,
            Entry.CODEC.apply(ByteBufCodecs.list(128)), BatchEncodePatterns::entries,
            BatchEncodePatterns::new);

    /** 一条待编码节点：物品 + 配方 id + 机器提示（可空——构造时规范化为空串，
     *  STRING_UTF8 编码 NEVER 见 null，曾因 null 直接 NPE 断线） */
    public record Entry(String itemId, String recipeId, String machineItemId) {
        public Entry {
            machineItemId = machineItemId == null ? "" : machineItemId;
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Entry::itemId,
                ByteBufCodecs.STRING_UTF8, Entry::recipeId,
                ByteBufCodecs.STRING_UTF8, Entry::machineItemId,
                Entry::new);
    }

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

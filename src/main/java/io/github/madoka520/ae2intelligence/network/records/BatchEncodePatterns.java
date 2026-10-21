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
 * machineItemIds 为客户端机器行的<b>全部</b>机器物品清单（选中/首选排首位——服务端按序
 * 匹配贴着对应机器的供应器投放；2026-10-18 用户定稿"没有首选机器时应自动放入列表里
 * 其它机器的供应器"——单提示版本在网络里没有那台机器时会把样板错落缓存）。
 * 服务端校验网络已有样板（跳过）、消耗背包空白样板后编码投放
 * （合成样板 → 贴装配室的供应器；处理样板 → 贴机器的供应器），聊天栏回报统计。
 */
public record BatchEncodePatterns(BlockPos pos, Direction side, List<Entry> entries)
        implements CustomPacketPayload {

    public static final Type<BatchEncodePatterns> TYPE = new Type<>(AE2Intelligence.id("smart_tree_batch_encode"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BatchEncodePatterns> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BatchEncodePatterns::pos,
            Direction.STREAM_CODEC, BatchEncodePatterns::side,
            Entry.CODEC.apply(ByteBufCodecs.list(128)), BatchEncodePatterns::entries,
            BatchEncodePatterns::new);

    /** 一条待编码节点：物品 + 配方 id + 机器清单（构造时规范化：null→空表、滤空串——
     *  STRING_UTF8 编码 NEVER 见 null，曾因 null 直接 NPE 断线） */
    public record Entry(String itemId, String recipeId, List<String> machineItemIds) {
        public Entry {
            machineItemIds = machineItemIds == null ? List.of()
                    : machineItemIds.stream().filter(s -> s != null && !s.isEmpty()).toList();
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Entry::itemId,
                ByteBufCodecs.STRING_UTF8, Entry::recipeId,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(256)), Entry::machineItemIds,
                Entry::new);
    }

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

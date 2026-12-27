package io.github.madoka520.ae2intelligence.network.codec;

import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 常用值的流式编解码常量（1.20.1 版本线自带的垫片，名字与 1.21 原版的
 * {@code net.minecraft.network.codec.ByteBufCodecs} 相同）。
 * <p>
 * 线上格式与 1.21 的同名常量逐字节一致（变长整数 / 布尔 / 变长字节长度的 UTF-8 字符串），
 * 实现直接调 1.20.1 {@link FriendlyByteBuf} 自己的读写方法。载荷文件里只用到下面几个成员；
 * 要用新的成员时先在这里按原版补齐，不要在载荷里手写读写。
 */
public final class ByteBufCodecs {

    /** 工具类只放静态成员，禁止实例化 */
    private ByteBufCodecs() {
    }

    /** 字符串长度上限（字符数），与原版 STRING_UTF8 相同：单字符串超过它编码直接抛异常 */
    public static final int MAX_STRING_LENGTH_CHARS = 32767;

    /** 布尔：1 字节 */
    public static final StreamCodec<FriendlyByteBuf, Boolean> BOOL =
            StreamCodec.of(FriendlyByteBuf::writeBoolean, FriendlyByteBuf::readBoolean);

    /** 整数：变长编码（1~5 字节，小数省字节） */
    public static final StreamCodec<FriendlyByteBuf, Integer> VAR_INT =
            StreamCodec.of(FriendlyByteBuf::writeVarInt, FriendlyByteBuf::readVarInt);

    /** 字符串：变长字节长度 + UTF-8 字节 */
    public static final StreamCodec<FriendlyByteBuf, String> STRING_UTF8 = StreamCodec.of((buf, value) -> {
        if (value.length() > MAX_STRING_LENGTH_CHARS) {
            throw new EncoderException("String too big: " + value.length() + " > " + MAX_STRING_LENGTH_CHARS);
        }
        buf.writeUtf(value);
    }, buf -> buf.readUtf(MAX_STRING_LENGTH_CHARS));

    /**
     * 物品堆（空堆允许，对应 1.21 的 {@code ItemStack.OPTIONAL_STREAM_CODEC}）：
     * 1.20.1 存物品堆走 NBT，不需要查注册表
     */
    public static final StreamCodec<FriendlyByteBuf, ItemStack> OPTIONAL_ITEM_STACK =
            StreamCodec.of(FriendlyByteBuf::writeItem, FriendlyByteBuf::readItem);

    /** 列表：变长条数 + 逐个元素；解码时条数超过 {@code maxSize} 抛异常（防止畸形包撑爆内存） */
    public static <B extends FriendlyByteBuf, V> StreamCodec.CodecOperation<B, V, List<V>> list(int maxSize) {
        return codec -> new StreamCodec<B, List<V>>() {
            @Override
            public List<V> decode(B buf) {
                int size = buf.readVarInt();
                if (size > maxSize) {
                    throw new DecoderException("List is too long: " + size + " items, maximum is " + maxSize);
                }
                List<V> list = new ArrayList<>(size);
                for (int i = 0; i < size; i++) {
                    list.add(codec.decode(buf));
                }
                return List.copyOf(list);
            }

            @Override
            public void encode(B buf, List<V> value) {
                buf.writeVarInt(value.size());
                for (V element : value) {
                    codec.encode(buf, element);
                }
            }
        };
    }
}

package io.github.madoka520.ae2intelligence.network.codec;

import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * 载荷的流式编解码器（1.20.1 版本线自带的垫片，接口形状照 1.21 原版的
 * {@code net.minecraft.network.codec.StreamCodec}）。
 * <p>
 * 这套 API 是 1.20.2 才进原版的，1.20.1 没有。两条版本线要共用载荷代码、修复靠
 * cherry-pick 互挑，所以这里按原版的签名把本项目用到的成员复刻一份：
 * {@link #decode} / {@link #encode} / {@link #apply}（配 {@link ByteBufCodecs#list}）/
 * {@link #composite}（1~6 个字段）。载荷文件里除了 import 一行，写法与 main 分支相同。
 * <p>
 * 用到而这里没有的成员时，先按原版签名在这里补，不要在载荷里绕着写。
 *
 * @param <B> 缓冲区类型（本项目恒为 {@link net.minecraft.network.FriendlyByteBuf}——
 *            1.20.1 存物品堆走 NBT、不需要查注册表，没有 1.21 的 RegistryFriendlyByteBuf）
 * @param <V> 编解码的值类型
 */
public interface StreamCodec<B, V> {

    /** 从缓冲区读出一个值 */
    V decode(B buf);

    /** 把一个值写进缓冲区 */
    void encode(B buf, V value);

    /** 由一对"写入 / 读取"函数组成编解码器（{@link ByteBufCodecs} 的常量都用它拼） */
    static <B, V> StreamCodec<B, V> of(BiConsumer<B, V> encoder, Function<B, V> decoder) {
        return new StreamCodec<>() {
            @Override
            public V decode(B buf) {
                return decoder.apply(buf);
            }

            @Override
            public void encode(B buf, V value) {
                encoder.accept(buf, value);
            }
        };
    }

    /**
     * 变换操作：把"单个值的编解码"换成"另一种值的编解码器"（{@link ByteBufCodecs#list} 返回的就是它
     * ——元素编解码器套上它，得到整个列表的编解码器）
     *
     * @param <B> 缓冲区类型
     * @param <S> 被包装的值类型
     * @param <T> 变换后的值类型
     */
    interface CodecOperation<B, S, T> {
        StreamCodec<B, T> apply(StreamCodec<B, S> codec);
    }

    /** 套上一个变换操作（见 {@link CodecOperation}） */
    default <T> StreamCodec<B, T> apply(CodecOperation<B, V, T> operation) {
        return operation.apply(this);
    }

    // ------------------------------------------------------------------
    // composite：按字段顺序逐个解码、逐个编码（顺序即线上格式，收发两端一致）
    // ------------------------------------------------------------------

    /** 1 个字段的 record 工厂 */
    static <B, C, T1> StreamCodec<B, C> composite(StreamCodec<? super B, T1> codec,
                                                  Function<C, T1> getter,
                                                  Function<T1, C> factory) {
        return new StreamCodec<>() {
            @Override
            public C decode(B buf) {
                return factory.apply(codec.decode(buf));
            }

            @Override
            public void encode(B buf, C value) {
                codec.encode(buf, getter.apply(value));
            }
        };
    }

    /** 2 个字段的 record 工厂 */
    static <B, C, T1, T2> StreamCodec<B, C> composite(StreamCodec<? super B, T1> codec1, Function<C, T1> getter1,
                                                      StreamCodec<? super B, T2> codec2, Function<C, T2> getter2,
                                                      BiFunction<T1, T2, C> factory) {
        return new StreamCodec<>() {
            @Override
            public C decode(B buf) {
                return factory.apply(codec1.decode(buf), codec2.decode(buf));
            }

            @Override
            public void encode(B buf, C value) {
                codec1.encode(buf, getter1.apply(value));
                codec2.encode(buf, getter2.apply(value));
            }
        };
    }

    /** 3 个参数的工厂函数（composite 用，原版同名的 Function3 在 1.20.1 没有） */
    @FunctionalInterface
    interface Function3<T1, T2, T3, R> {
        R apply(T1 t1, T2 t2, T3 t3);
    }

    /** 3 个字段的 record 工厂 */
    static <B, C, T1, T2, T3> StreamCodec<B, C> composite(StreamCodec<? super B, T1> codec1, Function<C, T1> getter1,
                                                          StreamCodec<? super B, T2> codec2, Function<C, T2> getter2,
                                                          StreamCodec<? super B, T3> codec3, Function<C, T3> getter3,
                                                          Function3<T1, T2, T3, C> factory) {
        return new StreamCodec<>() {
            @Override
            public C decode(B buf) {
                return factory.apply(codec1.decode(buf), codec2.decode(buf), codec3.decode(buf));
            }

            @Override
            public void encode(B buf, C value) {
                codec1.encode(buf, getter1.apply(value));
                codec2.encode(buf, getter2.apply(value));
                codec3.encode(buf, getter3.apply(value));
            }
        };
    }

    /** 4 个参数的工厂函数（composite 用） */
    @FunctionalInterface
    interface Function4<T1, T2, T3, T4, R> {
        R apply(T1 t1, T2 t2, T3 t3, T4 t4);
    }

    /** 4 个字段的 record 工厂 */
    static <B, C, T1, T2, T3, T4> StreamCodec<B, C> composite(StreamCodec<? super B, T1> codec1,
                                                              Function<C, T1> getter1,
                                                              StreamCodec<? super B, T2> codec2,
                                                              Function<C, T2> getter2,
                                                              StreamCodec<? super B, T3> codec3,
                                                              Function<C, T3> getter3,
                                                              StreamCodec<? super B, T4> codec4,
                                                              Function<C, T4> getter4,
                                                              Function4<T1, T2, T3, T4, C> factory) {
        return new StreamCodec<>() {
            @Override
            public C decode(B buf) {
                return factory.apply(codec1.decode(buf), codec2.decode(buf), codec3.decode(buf), codec4.decode(buf));
            }

            @Override
            public void encode(B buf, C value) {
                codec1.encode(buf, getter1.apply(value));
                codec2.encode(buf, getter2.apply(value));
                codec3.encode(buf, getter3.apply(value));
                codec4.encode(buf, getter4.apply(value));
            }
        };
    }

    /** 5 个参数的工厂函数（composite 用） */
    @FunctionalInterface
    interface Function5<T1, T2, T3, T4, T5, R> {
        R apply(T1 t1, T2 t2, T3 t3, T4 t4, T5 t5);
    }

    /** 5 个字段的 record 工厂 */
    static <B, C, T1, T2, T3, T4, T5> StreamCodec<B, C> composite(StreamCodec<? super B, T1> codec1,
                                                                  Function<C, T1> getter1,
                                                                  StreamCodec<? super B, T2> codec2,
                                                                  Function<C, T2> getter2,
                                                                  StreamCodec<? super B, T3> codec3,
                                                                  Function<C, T3> getter3,
                                                                  StreamCodec<? super B, T4> codec4,
                                                                  Function<C, T4> getter4,
                                                                  StreamCodec<? super B, T5> codec5,
                                                                  Function<C, T5> getter5,
                                                                  Function5<T1, T2, T3, T4, T5, C> factory) {
        return new StreamCodec<>() {
            @Override
            public C decode(B buf) {
                return factory.apply(codec1.decode(buf), codec2.decode(buf), codec3.decode(buf),
                        codec4.decode(buf), codec5.decode(buf));
            }

            @Override
            public void encode(B buf, C value) {
                codec1.encode(buf, getter1.apply(value));
                codec2.encode(buf, getter2.apply(value));
                codec3.encode(buf, getter3.apply(value));
                codec4.encode(buf, getter4.apply(value));
                codec5.encode(buf, getter5.apply(value));
            }
        };
    }

    /** 6 个参数的工厂函数（composite 用） */
    @FunctionalInterface
    interface Function6<T1, T2, T3, T4, T5, T6, R> {
        R apply(T1 t1, T2 t2, T3 t3, T4 t4, T5 t5, T6 t6);
    }

    /** 6 个字段的 record 工厂 */
    static <B, C, T1, T2, T3, T4, T5, T6> StreamCodec<B, C> composite(StreamCodec<? super B, T1> codec1,
                                                                      Function<C, T1> getter1,
                                                                      StreamCodec<? super B, T2> codec2,
                                                                      Function<C, T2> getter2,
                                                                      StreamCodec<? super B, T3> codec3,
                                                                      Function<C, T3> getter3,
                                                                      StreamCodec<? super B, T4> codec4,
                                                                      Function<C, T4> getter4,
                                                                      StreamCodec<? super B, T5> codec5,
                                                                      Function<C, T5> getter5,
                                                                      StreamCodec<? super B, T6> codec6,
                                                                      Function<C, T6> getter6,
                                                                      Function6<T1, T2, T3, T4, T5, T6, C> factory) {
        return new StreamCodec<>() {
            @Override
            public C decode(B buf) {
                return factory.apply(codec1.decode(buf), codec2.decode(buf), codec3.decode(buf),
                        codec4.decode(buf), codec5.decode(buf), codec6.decode(buf));
            }

            @Override
            public void encode(B buf, C value) {
                codec1.encode(buf, getter1.apply(value));
                codec2.encode(buf, getter2.apply(value));
                codec3.encode(buf, getter3.apply(value));
                codec4.encode(buf, getter4.apply(value));
                codec5.encode(buf, getter5.apply(value));
                codec6.encode(buf, getter6.apply(value));
            }
        };
    }
}

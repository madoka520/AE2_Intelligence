package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import java.util.List;
public record PatternDef(String typeId, String recipeId, String outputItemId, int outputAmount,
                         List<String> inputs) {
    /** 输入清单上限 = AE2 处理样板最大输入槽数（9×9=81）：去重后的物品 id 数不会
     *  超过它——曾经是 64，超 64 种输入的样板会在编码时抛异常踢连接 */
    private static final int MAX_INPUTS = 81;
    public static final StreamCodec<FriendlyByteBuf, PatternDef> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, PatternDef::typeId,
            ByteBufCodecs.STRING_UTF8, PatternDef::recipeId,
            ByteBufCodecs.STRING_UTF8, PatternDef::outputItemId,
            ByteBufCodecs.VAR_INT, PatternDef::outputAmount,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(MAX_INPUTS)), PatternDef::inputs,
            PatternDef::new);
}

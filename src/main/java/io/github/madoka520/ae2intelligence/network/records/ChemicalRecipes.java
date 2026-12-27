package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
import java.util.List;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;

/**
 * C2S 材料配方收割结果（材料链上溯——产出<b>流体</b>的机器配方；本分支 1.20.1
 * 不带化学品，化学品侧的键自然不再产生）。载荷名与类型 id 沿用主线（协议号不动），
 * 编解码用本分支的 codec 垫片（FriendlyByteBuf，非 main 的 RegistryFriendlyByteBuf）。
 */
public record ChemicalRecipes(TerminalAnchor anchor, List<MaterialRecipeDef> defs) implements CustomPacketPayload {
    public static final Type<ChemicalRecipes> TYPE = new Type<>(AE2Intelligence.id("smart_tree_chemical"));
    public static final StreamCodec<FriendlyByteBuf, ChemicalRecipes> CODEC = StreamCodec.composite(
            TerminalAnchor.STREAM_CODEC, ChemicalRecipes::anchor,
            MaterialRecipeDef.CODEC.apply(ByteBufCodecs.list(64)), ChemicalRecipes::defs,
            ChemicalRecipes::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package io.github.madoka520.ae2intelligence.crafting.records;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import io.github.madoka520.ae2intelligence.network.records.ExternalRecipes;
/**
 * 一条外部机器配方的<b>传输定义</b>（客户端经查看器 EMI/JEI 收割，C2S 上报）：
 * 产出物品 + 数量 + 输入材料 + 查看器分类 uid（客户端查机器名/图标用）
 * + 流体输入（每条 "流体id 毫桶数"——AE2 一等流体材料，树上挂流体叶子、样板可直接编码）
 * + 化学品输入（气体等，每条 "数量|键"——树上挂化学品叶子）。
 * <p>
 * 域记录（crafting 包，含编解码）；网络载荷 {@code ExternalRecipes} 只负责运输。
 * 服务端消费侧的域模型见 {@link RecipeTreeResolver.ExternalRecipe}。
 */
public record ExternalRecipeDef(String outputItemId, int outputCount, List<ItemStack> inputs, String category,
                                List<String> fluidInputs, List<String> chemicalInputs) {
    public static final StreamCodec<RegistryFriendlyByteBuf, ExternalRecipeDef> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, ExternalRecipeDef::outputItemId,
            ByteBufCodecs.VAR_INT, ExternalRecipeDef::outputCount,
            ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list(64)), ExternalRecipeDef::inputs,
            ByteBufCodecs.STRING_UTF8, ExternalRecipeDef::category,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(16)), ExternalRecipeDef::fluidInputs,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(16)), ExternalRecipeDef::chemicalInputs,
            ExternalRecipeDef::new);
}

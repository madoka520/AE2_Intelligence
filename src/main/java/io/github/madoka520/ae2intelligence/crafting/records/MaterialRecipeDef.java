package io.github.madoka520.ae2intelligence.crafting.records;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;
import io.github.madoka520.ae2intelligence.crafting.records.ExternalRecipeDef;

/**
 * 一条材料配方的<b>传输定义</b>（查看器收割的"产出材料"的机器配方，如 溶解室：矿石→脏浆液、
 * 洗矿机：脏浆液+水→纯净浆液）：键空间（{@link MaterialSpec#KINDS}）+ 材料键 + 产出量 +
 * 输入（物品/流体/化学品，格式同 {@link ExternalRecipeDef}）。
 * <p>
 * 域记录（crafting 包，含编解码）；树上的材料叶子据此上溯展开成完整材料链，
 * 服务端按 {@code part.materialRecipes}（键空间 → 材料键）分组暂存。
 * 7 个字段超出 StreamCodec.composite 的 6 参数上限，手写编解码。
 */
public record MaterialRecipeDef(String kind, String chemicalKey, int outputAmount, List<ItemStack> inputs,
                                String category, List<String> fluidInputs, List<String> chemicalInputs) {
    public static final StreamCodec<RegistryFriendlyByteBuf, MaterialRecipeDef> CODEC =
            new StreamCodec<>() {
                private final StreamCodec<RegistryFriendlyByteBuf, List<ItemStack>> inputsCodec =
                        ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list(64));

                @Override
                public MaterialRecipeDef decode(RegistryFriendlyByteBuf buf) {
                    return new MaterialRecipeDef(
                            ByteBufCodecs.STRING_UTF8.decode(buf),
                            ByteBufCodecs.STRING_UTF8.decode(buf),
                            ByteBufCodecs.VAR_INT.decode(buf),
                            this.inputsCodec.decode(buf),
                            ByteBufCodecs.STRING_UTF8.decode(buf),
                            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(16)).decode(buf),
                            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(16)).decode(buf));
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, MaterialRecipeDef def) {
                    ByteBufCodecs.STRING_UTF8.encode(buf, def.kind());
                    ByteBufCodecs.STRING_UTF8.encode(buf, def.chemicalKey());
                    ByteBufCodecs.VAR_INT.encode(buf, def.outputAmount());
                    this.inputsCodec.encode(buf, def.inputs());
                    ByteBufCodecs.STRING_UTF8.encode(buf, def.category());
                    ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(16)).encode(buf, def.fluidInputs());
                    ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(16)).encode(buf, def.chemicalInputs());
                }
            };

    /**
     * 内容稳定键（跨实例/跨会话恒等）：与 ExternalRecipeDef 的收割去重键同理——
     * 含 ItemStack 的 record <b>禁止</b>用 equals/hashCode（ItemStack 不覆写实例
     * hashCode，身份哈希参与 record 哈希，部件 NBT 重载/重启后实例全换）。
     * 化学品配方的合成 id（{@link ChemRecipeIds}）与服务端收割去重都以本键为源。
     */
    public String stableKey() {
        var inputs = new java.util.ArrayList<String>();
        for (ItemStack stack : this.inputs) {
            if (!stack.isEmpty()) {
                inputs.add(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem())
                        + "x" + stack.getCount());
            }
        }
        java.util.Collections.sort(inputs);
        return this.kind + ">" + this.chemicalKey + ">" + this.outputAmount + ">" + this.category
                + ">" + String.join("+", inputs)
                + ">" + String.join("+", this.fluidInputs) + ">" + String.join("+", this.chemicalInputs);
    }
}

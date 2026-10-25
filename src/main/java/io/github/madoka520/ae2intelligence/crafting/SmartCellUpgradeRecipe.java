package io.github.madoka520.ae2intelligence.crafting;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.item.SmartStorageCellItem;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/**
 * ME 智能存储元件的<b>升级链配方</b>（{@code ae2intelligence:smart_cell_upgrade}，
 * JSON 走原版无序配方格式——JEI/配方书原生展示；1.21.1 的 ShapelessRecipe.Serializer
 * 无工厂构造不能借道，子类自带 MapCodec/StreamCodec）。
 * <p>
 * 唯一增强：{@link #assemble} 把参与合成的<b>低档智能元件</b>的页数据
 * （{@code misc_cell_pages}，超出结果档页数防御性截断）与 Limit 原样搬进结果——
 * 原版配方会静默丢弃输入组件，满元件被升级吃掉内容是实打实的灾难；
 * 16k 基础配方（无元件输入）仍走原版 crafting_shapeless。
 */
public class SmartCellUpgradeRecipe extends ShapelessRecipe {

    public static final RecipeSerializer<SmartCellUpgradeRecipe> SERIALIZER = new Serializer();

    /** 序列化：字段与原版无序配方一致（group/category/result/ingredients） */
    public static final class Serializer implements RecipeSerializer<SmartCellUpgradeRecipe> {
        public static final MapCodec<SmartCellUpgradeRecipe> CODEC = RecordCodecBuilder.mapCodec(
                instance -> instance.group(
                        Codec.STRING.optionalFieldOf("group", "").forGetter(ShapelessRecipe::getGroup),
                        CraftingBookCategory.CODEC.optionalFieldOf("category", CraftingBookCategory.MISC)
                                .forGetter(ShapelessRecipe::category),
                        ItemStack.STRICT_CODEC.fieldOf("result").forGetter(SmartCellUpgradeRecipe::resultOf),
                        Ingredient.CODEC_NONEMPTY.listOf().fieldOf("ingredients")
                                .forGetter(ShapelessRecipe::getIngredients)
                ).apply(instance, (group, category, result, ingredients) -> {
                    var list = NonNullList.<Ingredient>create();
                    list.addAll(ingredients);
                    return new SmartCellUpgradeRecipe(group, category, result, list);
                }));

        @Override
        public MapCodec<SmartCellUpgradeRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, SmartCellUpgradeRecipe> streamCodec() {
            return StreamCodec.of(SmartCellUpgradeRecipe::encode, SmartCellUpgradeRecipe::decode);
        }
    }

    public SmartCellUpgradeRecipe(String group, CraftingBookCategory category, ItemStack result,
                                  NonNullList<Ingredient> ingredients) {
        super(group, category, result, ingredients);
    }

    /** 结果原件（codec 持久化/网络编码用；不复写 getResultItem 保持原版语义） */
    static ItemStack resultOf(SmartCellUpgradeRecipe recipe) {
        return recipe.getResultItem(RegistryAccess.EMPTY);
    }

    private static void encode(RegistryFriendlyByteBuf buf, SmartCellUpgradeRecipe recipe) {
        buf.writeUtf(recipe.getGroup());
        buf.writeEnum(recipe.category());
        ItemStack.STREAM_CODEC.encode(buf, resultOf(recipe));
        buf.writeVarInt(recipe.getIngredients().size());
        for (Ingredient ingredient : recipe.getIngredients()) {
            Ingredient.CONTENTS_STREAM_CODEC.encode(buf, ingredient);
        }
    }

    private static SmartCellUpgradeRecipe decode(RegistryFriendlyByteBuf buf) {
        String group = buf.readUtf();
        CraftingBookCategory category = buf.readEnum(CraftingBookCategory.class);
        ItemStack result = ItemStack.STREAM_CODEC.decode(buf);
        int count = buf.readVarInt();
        var ingredients = NonNullList.<Ingredient>create();
        for (int i = 0; i < count; i++) {
            ingredients.add(Ingredient.CONTENTS_STREAM_CODEC.decode(buf));
        }
        return new SmartCellUpgradeRecipe(group, category, result, ingredients);
    }

    /** 组装结果 = 原版结果 + 低档智能元件的页数据/Limit 原样保留（升级不吞内容） */
    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack result = super.assemble(input, registries);
        int resultPages = result.getItem() instanceof SmartStorageCellItem cell ? cell.pageCount() : 0;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (!(stack.getItem() instanceof SmartStorageCellItem)) {
                continue;
            }
            var pages = stack.get(AE2Intelligence.MISC_CELL_PAGES.get());
            if (pages != null && !pages.isEmpty() && resultPages > 0) {
                // 防御性截断到结果档页数（链路上输入页数恒小于结果，正常不会触发）
                var copy = new java.util.ArrayList<ItemStack>(
                        pages.subList(0, Math.min(pages.size(), resultPages)));
                result.set(AE2Intelligence.MISC_CELL_PAGES.get(), copy);
            }
            var limit = stack.get(AE2Intelligence.MISC_CELL_THRESHOLD.get());
            if (limit != null) {
                result.set(AE2Intelligence.MISC_CELL_THRESHOLD.get(), limit);
            }
            break;
        }
        return result;
    }
}

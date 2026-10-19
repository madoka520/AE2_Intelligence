package io.github.madoka520.ae2intelligence.crafting;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.compat.FusableTerminals;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/**
 * <b>终端融合配方</b>（特殊配方，任意合成格形状）：智能样板管理终端（<b>有线或无线</b>）
 * + 任意一个 {@link FusableTerminals 可融合样板终端} → 仍是同一台智能终端，对方被吸收、
 * 其界面追加进融合清单（{@link FusableTerminals#withFusedIdAdded}）——无线变体的融合
 * 清单存物品组件随身生效（见 {@code WirelessSmartAccessTerminals}）。
 * 已融合过的终端不可重复融合（清单内含其 id 则不匹配）；智能终端的全部既有组件
 * （自定义名/已有融合清单/无线对接状态）原样保留。同格放两台智能终端（含一有线一
 * 无线）/两个终端/多余物品不匹配。
 */
public class SmartTerminalFusionRecipe extends CustomRecipe {

    public static final SimpleCraftingRecipeSerializer<SmartTerminalFusionRecipe> SERIALIZER =
            new SimpleCraftingRecipeSerializer<>(SmartTerminalFusionRecipe::new);

    /** 简单序列器工厂构造（SimpleCraftingRecipeSerializer 反射调用） */
    public SmartTerminalFusionRecipe(CraftingBookCategory category) {
        super(category);
    }

    /** 匹配 = 配料定位成功（恰好一台智能终端 + 一个未融合过的可融合终端） */
    @Override
    public boolean matches(CraftingInput input, Level level) {
        return this.locate(input) != null;
    }

    /** 产物 = 智能终端本体 + 追加融合清单条目（存物品 CUSTOM_DATA 随堆走） */
    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        var pair = this.locate(input);
        return pair == null ? ItemStack.EMPTY
                : FusableTerminals.withFusedIdAdded(pair.smart(), pair.fusedId());
    }

    /** 特殊配方不限网格尺寸 */
    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return true;
    }

    /** 配方书展示用产物：智能样板管理终端 */
    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return new ItemStack(AE2Intelligence.SMART_PATTERN_ACCESS_TERMINAL.get());
    }

    /** 序列器（模组 RECIPE_SERIALIZERS 注册处引用） */
    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }

    /**
     * 配料定位：恰好一台智能终端（管理端=有线/无线管理终端；编码端=无线编码终端，
     * 2026-10-19 用户定稿"无线智能编码终端也可经合成添加同类编码终端"）+ 恰好一个
     * 未融合过的可融合终端——<b>按智能端类型分派注册表</b>：管理端配
     * {@link FusableTerminals}（管理侧），编码端配 {@code FusableEncodingTerminals}
     * （编码侧）。网格扫描顺序不定（对方可能先于智能端入格），两段收集后统一分派。
     */
    @Nullable
    private Fusion locate(CraftingInput input) {
        ItemStack smart = null;
        boolean encodingKind = false;
        ItemStack other = null;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            boolean accessSmart = stack.is(AE2Intelligence.SMART_PATTERN_ACCESS_TERMINAL)
                    || io.github.madoka520.ae2intelligence.item.WirelessSmartAccessTerminals
                            .isWirelessSmartAccess(stack);
            boolean encodingSmart = !accessSmart
                    && io.github.madoka520.ae2intelligence.item.WirelessSmartTerminals
                            .isWirelessSmartEncoding(stack);
            if (accessSmart || encodingSmart) {
                if (smart != null) {
                    return null;   // 两台智能终端（含一有线一无线）
                }
                smart = stack;
                encodingKind = encodingSmart;
            } else {
                if (other != null) {
                    return null;   // 多余物品 / 第二个终端
                }
                other = stack;
            }
        }
        if (smart == null || other == null) {
            return null;
        }
        String fusedId = encodingKind
                ? idOf(io.github.madoka520.ae2intelligence.compat.FusableEncodingTerminals.byItem(other))
                : idOf(FusableTerminals.byItem(other));
        if (fusedId == null) {
            return null;   // 非本类可融合终端（编码端只能融编码终端，管理端同理）
        }
        if (FusableTerminals.fusedIds(smart).contains(fusedId)) {
            return null;   // 该终端已融合过
        }
        return new Fusion(smart, fusedId);
    }

    @Nullable
    private static String idOf(@Nullable FusableTerminals.Entry entry) {
        return entry == null ? null : entry.id();
    }

    @Nullable
    private static String idOf(@Nullable io.github.madoka520.ae2intelligence.compat.FusableEncodingTerminals.Entry entry) {
        return entry == null ? null : entry.id();
    }

    private record Fusion(ItemStack smart, String fusedId) {
    }
}

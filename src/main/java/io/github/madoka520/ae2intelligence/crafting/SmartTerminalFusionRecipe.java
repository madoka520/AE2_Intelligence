package io.github.madoka520.ae2intelligence.crafting;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.compat.FusableTerminals;
import io.github.madoka520.ae2intelligence.core.ModIds;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import javax.annotation.Nullable;

/**
 * <b>终端融合配方</b>（特殊配方，任意合成格形状）：智能样板管理终端（<b>有线或无线</b>）
 * + 任意一个 {@link FusableTerminals 可融合样板终端} → 仍是同一台智能终端，对方被吸收、
 * 其界面追加进融合清单（{@link FusableTerminals#withFusedIdAdded}）——无线变体的融合
 * 清单存物品组件随身生效（见 {@code WirelessSmartAccessTerminals}）。
 * 已融合过的终端不可重复融合（清单内含其 id 则不匹配）；智能终端的全部既有组件
 * （自定义名/已有融合清单/无线对接状态）原样保留。同格放两台智能终端（含一有线一
 * 无线）/两个终端/多余物品不匹配。
 * <p>
 * 本类的序列器由本类自己登记（{@link #register}）：配方要读智能样板管理终端物品（在 registry 包），
 * 序列器若也放在 registry 包登记，crafting 与 registry 就互相依赖。
 */
public class SmartTerminalFusionRecipe extends CustomRecipe {

    public static final SimpleCraftingRecipeSerializer<SmartTerminalFusionRecipe> SERIALIZER =
            new SimpleCraftingRecipeSerializer<>(SmartTerminalFusionRecipe::new);

    /** 序列器注册表（配方类自己登记——见类注释末尾） */
    private static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, ModIds.MOD_ID);

    /** 登记本配方的序列器并挂到模组总线（主类构造器调用） */
    public static void register(IEventBus modEventBus) {
        RECIPE_SERIALIZERS.register("smart_terminal_fusion", () -> SmartTerminalFusionRecipe.SERIALIZER);
        RECIPE_SERIALIZERS.register(modEventBus);
    }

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
                : FusableTerminals.withFusedIdAdded(pair.smart(), pair.entry().id());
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

    /** 序列器（{@link #register} 登记的就是它） */
    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }

    /** 配料定位：恰好一台智能终端（有线/无线皆可）+ 恰好一个未融合过的可融合终端 */
    @Nullable
    private Fusion locate(CraftingInput input) {
        ItemStack smart = null;
        FusableTerminals.Entry entry = null;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.is(AE2Intelligence.SMART_PATTERN_ACCESS_TERMINAL)
                    || io.github.madoka520.ae2intelligence.item.WirelessSmartAccessTerminals
                            .isWirelessSmartAccess(stack)) {
                if (smart != null) {
                    return null;   // 两台智能终端（含一有线一无线）
                }
                smart = stack;
            } else {
                var found = FusableTerminals.byItem(stack);
                if (found == null || entry != null) {
                    return null;   // 非可融合终端 / 多余物品 / 第二个终端
                }
                entry = found;
            }
        }
        if (smart == null || entry == null) {
            return null;
        }
        if (FusableTerminals.fusedIds(smart).contains(entry.id())) {
            return null;   // 该终端已融合过
        }
        return new Fusion(smart, entry);
    }

    private record Fusion(ItemStack smart, FusableTerminals.Entry entry) {
    }
}

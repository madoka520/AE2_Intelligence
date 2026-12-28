package io.github.madoka520.ae2intelligence.client.gui.integration;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen;
import io.github.madoka520.ae2intelligence.compat.AmCompatibility;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapelessRecipe;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * JEI 集成入口（查看器二选一的 JEI 侧，见 client/gui/browser）：
 * 让 JEI 物品面板在界面右侧显示，支持从 JEI 拖拽物品/流体/化学品设为合成树目标
 * （三类成分与 EMI 侧 {@link SmartTreeEmiPlugin} 的拖放逐条对应）。
 * <p>
 * 同时捕获 {@link IJeiRuntime} 供 {@link io.github.madoka520.ae2intelligence.client.gui.browser.JeiBrowser}
 * 使用（收割/查询/流体渲染）。终端融合配方（特殊配方）的展示数据在
 * {@link FusionDisplays}——JEI 不自动收集 CustomRecipe，这里喂合成版无序配方
 * 进原版「合成」类别。JEI 通过 {@code @JeiPlugin} 注解扫描发现本类——未安装
 * JEI 时本类不会被加载（收割/查询实现也不会被实例化）。
 */
@JeiPlugin
public class SmartTreeJeiPlugin implements IModPlugin {

    @Nullable
    private static IJeiRuntime runtime;

    /** 本插件的唯一 id（JEI 区分各模组插件用） */
    @Override
    public ResourceLocation getPluginUid() {
        return AE2Intelligence.id("jei");
    }

    /** JEI runtime 就绪回调：持有引用供 JeiBrowser 使用（JEI 卸载重载时也会刷新，收割缓存按实例失效） */
    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
    }

    /** JEI 未加载或未就绪时返回 null */
    @Nullable
    public static IJeiRuntime runtime() {
        return runtime;
    }

    /** JEI runtime 是否就绪（收割/查询等所有 JEI 协作的统一入口检查） */
    public static boolean available() {
        return runtime != null;
    }

    /** 注册界面处理器：面板边界（JEI 物品书定位/避让）+ 目标格的 ghost ingredient 投放 */
    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        // 让 JEI 知道我们的界面存在，并在右侧显示物品面板
        registration.addGuiScreenHandler(SmartTreeScreen.class, screen -> {
            Rect2i bounds = screen.getGuiBounds();
            if (bounds == null || bounds.getWidth() <= 0 || bounds.getHeight() <= 0) {
                return null;
            }
            return new mezz.jei.api.gui.handlers.IGuiProperties() {
                @Override
                public Class<? extends net.minecraft.client.gui.screens.Screen> screenClass() {
                    return SmartTreeScreen.class;
                }

                @Override
                public int guiLeft() {
                    return bounds.getX();
                }

                @Override
                public int guiTop() {
                    return bounds.getY();
                }

                @Override
                public int guiXSize() {
                    return bounds.getWidth();
                }

                @Override
                public int guiYSize() {
                    return bounds.getHeight();
                }

                @Override
                public int screenWidth() {
                    return screen.width;
                }

                @Override
                public int screenHeight() {
                    return screen.height;
                }
            };
        });
        // 样板管理总览同款注册（曾漏——JEI 按空壳菜单的假想 176×166 盒子定位，
        // 物品栏直接叠进大面板，2026-09-14 用户实锤"JEI 界面侵入"）
        registration.addGuiScreenHandler(
                io.github.madoka520.ae2intelligence.client.gui.PatternManageScreen.class,
                screen -> guiProperties(screen, screen.getGuiBounds()));

        // 从 JEI 拖拽物品/流体/化学品到目标格 → 设为合成树目标
        registration.addGhostIngredientHandler(SmartTreeScreen.class, new GhostHandler());
    }

    /** 屏幕真实面板边界 → JEI 的 IGuiProperties（物品书贴真面板避让）；边界无效返回 null */
    @Nullable
    private static mezz.jei.api.gui.handlers.IGuiProperties guiProperties(
            net.minecraft.client.gui.screens.Screen screen, @Nullable Rect2i bounds) {
        if (bounds == null || bounds.getWidth() <= 0 || bounds.getHeight() <= 0) {
            return null;
        }
        return new mezz.jei.api.gui.handlers.IGuiProperties() {
            @Override
            public Class<? extends net.minecraft.client.gui.screens.Screen> screenClass() {
                return screen.getClass();
            }

            @Override
            public int guiLeft() {
                return bounds.getX();
            }

            @Override
            public int guiTop() {
                return bounds.getY();
            }

            @Override
            public int guiXSize() {
                return bounds.getWidth();
            }

            @Override
            public int guiYSize() {
                return bounds.getHeight();
            }

            @Override
            public int screenWidth() {
                return screen.width;
            }

            @Override
            public int screenHeight() {
                return screen.height;
            }
        };
    }

    /**
     * 手动喂融合展示配方（JEI 不自动收集 CustomRecipe 特殊配方）：以合成版
     * {@link ShapelessRecipe} 进原版「合成」类别（ae2wtlib 同款做法）。
     * 展示 id 与真实配方 JSON id 不同形（smart_terminal_fusion/&lt;终端id&gt;），
     * 与 JEI 自己收集的原版合成配方无判重冲突。
     */
    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        List<RecipeHolder<CraftingRecipe>> displays = new ArrayList<>();
        for (var display : FusionDisplays.all()) {
            displays.add(new RecipeHolder<>(display.id(), new ShapelessRecipe("",
                    CraftingBookCategory.MISC, display.smart(), NonNullList.of(Ingredient.EMPTY,
                    Ingredient.of(display.smart()), Ingredient.of(display.other())))));
        }
        registration.addRecipes(
                RecipeType.createFromVanilla(net.minecraft.world.item.crafting.RecipeType.CRAFTING),
                displays);
    }

    /**
     * Ghost ingredient 处理器：从 JEI 拖拽物品/流体/化学品到界面的目标格（与 EMI 版拖放等价）。
     * <p>
     * 成分按类型分流，照 AE2 的拖放做法（AE2 JEI Integration 的 GhostIngredientHandler：
     * 每种成分类型各有一个转换器，转换后才进统一的投放流程）——此前只认物品一种类型，
     * JEI 的流体原料类型（{@code NeoForgeTypes.FLUID_STACK}）拖过来直接没有投放目标
     * （2026-12-28 用户实锤"末影接口的液态阳光/液态黑暗无法从 JEI 拖拽到终端里"）。
     */
    private static class GhostHandler implements IGhostIngredientHandler<SmartTreeScreen> {
        /** JEI 拖拽目标：只注册目标格一个投放区，物品/流体/化学品三类成分都收 */
        @Override
        public <I> List<Target<I>> getTargetsTyped(SmartTreeScreen screen, ITypedIngredient<I> ingredient, boolean doStart) {
            Rect2i targetSlot = screen.getTargetSlotBounds();
            if (targetSlot == null) {
                return List.of();
            }
            // 物品：物品 id 作目标键
            var itemStack = ingredient.getIngredient(mezz.jei.api.constants.VanillaTypes.ITEM_STACK);
            if (itemStack.isPresent() && !itemStack.get().isEmpty()) {
                return List.of(dropTarget(targetSlot, ignored -> screen.setTargetFromBrowser(itemStack.get())));
            }
            // 流体堆：转自描述材料键（fluid:<id>）作顶级目标，与 EMI 版 dropStack 的流体分支等价
            var fluidStack = ingredient.getIngredient(mezz.jei.api.neoforge.NeoForgeTypes.FLUID_STACK);
            if (fluidStack.isPresent() && !fluidStack.get().isEmpty()) {
                var fluidId = BuiltInRegistries.FLUID.getKey(fluidStack.get().getFluid()).toString();
                return List.of(dropTarget(targetSlot,
                        ignored -> screen.setTargetFromMaterialKey(MaterialSpec.FLUID + ":" + fluidId)));
            }
            // 化学品（JEI 无公开的化学品原料类型：非物品非流体的成分经联动反查注册 id，
            // 与 JeiBrowser 收割侧同口径；缺联动时查不到 id，不投放）
            Object value = ingredient.getIngredient();
            if (value != null && !(value instanceof ItemStack)
                    && !(value instanceof net.neoforged.neoforge.fluids.FluidStack)) {
                var chemicalId = AmCompatibility.chemicalIdOf(value);
                if (chemicalId != null) {
                    return List.of(dropTarget(targetSlot,
                            ignored -> screen.setTargetFromMaterialKey(MaterialSpec.CHEMICAL + ":" + chemicalId)));
                }
            }
            return List.of();
        }

        /** 目标格的投放目标：投放区 = 目标格矩形，松手执行 action（三类成分共用） */
        private static <I> Target<I> dropTarget(Rect2i area, java.util.function.Consumer<I> action) {
            return new Target<>() {
                @Override
                public Rect2i getArea() {
                    return area;
                }

                @Override
                public void accept(I dragged) {
                    action.accept(dragged);
                }
            };
        }

        /** JEI 拖拽结束回调（目标已在 accept 里处理，无需额外动作） */
        @Override
        public void onComplete() {
        }
    }
}

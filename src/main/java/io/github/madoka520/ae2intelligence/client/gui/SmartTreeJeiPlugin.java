package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IScreenHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

/**
 * JEI 集成：让 JEI 物品面板在界面右侧显示，支持从 JEI 拖拽/点击物品设为合成树目标。
 * <p>
 * 同时捕获 {@link IJeiRuntime} 供配方收割器使用
 * （借助各模组自己的 JEI 插件，把任意模组的机器配方喂给服务端合成树）。
 */
@JeiPlugin
public class SmartTreeJeiPlugin implements IModPlugin {

    @Nullable
    private static IJeiRuntime runtime;

    /** 本插件的唯一 id（JEI 区分各模组插件用） */
    @Override
    public net.minecraft.resources.ResourceLocation getPluginUid() {
        return AE2Intelligence.id("jei");
    }

    /** JEI runtime 就绪回调：持有引用供收割器/查询器使用（JEI 卸载重载时也会刷新） */
    @Override
    public void onRuntimeAvailable(mezz.jei.api.runtime.IJeiRuntime jeiRuntime) {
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

    /** JEI 流体成分渲染器（树里「水」等流体节点用）；runtime 未就绪时返回 null（就绪前不缓存，可重试） */
    @Nullable
    private static mezz.jei.api.ingredients.IIngredientRenderer<net.neoforged.neoforge.fluids.FluidStack> fluidRenderer;

    /** 取流体成分渲染器（懒加载；runtime 未就绪时返回 null，调用方可稍后重试） */
    @Nullable
    public static mezz.jei.api.ingredients.IIngredientRenderer<net.neoforged.neoforge.fluids.FluidStack> fluidRenderer() {
        if (fluidRenderer == null) {
            var rt = runtime();
            if (rt == null) {
                return null;
            }
            try {
                fluidRenderer = rt.getIngredientManager()
                        .getIngredientRenderer(mezz.jei.api.neoforge.NeoForgeTypes.FLUID_STACK);
            } catch (Throwable ignored) {
                return null;   // JEI 未注册流体类型（理论上不会发生）
            }
        }
        return fluidRenderer;
    }

    /** 注册界面处理器：面板边界（JEI 物品书定位/避让）+ 目标格的 ghost ingredient 投放 */
    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        // 让 JEI 知道我们的界面存在，并在右侧显示物品面板
        registration.addGuiScreenHandler(SmartTreeScreen.class, screen -> {
            var bounds = screen.getGuiBounds();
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

        // 从 JEI 拖拽物品到目标格 → 设为合成树目标
        registration.addGhostIngredientHandler(SmartTreeScreen.class, new GhostHandler());
    }

    /**
     * Ghost ingredient 处理器：从 JEI 拖拽物品到界面的目标格。
     */
    private static class GhostHandler implements IGhostIngredientHandler<SmartTreeScreen> {
        /** JEI 拖拽目标：只注册目标格一个投放区（且仅接受物品类型成分） */
        @Override
        public <I> List<Target<I>> getTargetsTyped(SmartTreeScreen screen, ITypedIngredient<I> ingredient, boolean doStart) {
            var targetSlot = screen.getTargetSlotBounds();
            if (targetSlot == null) {
                return List.of();
            }
            // 只接受 ItemStack 类型的 ingredient
            var itemStack = ingredient.getIngredient(mezz.jei.api.constants.VanillaTypes.ITEM_STACK);
            if (itemStack.isPresent()) {
                return List.of(new Target<>() {
                    /** 投放区 = 界面上的目标格矩形 */
                    @Override
                    public Rect2i getArea() {
                        return targetSlot;
                    }

                    /** 松手：把拖入的物品设为合成树目标 */
                    @Override
                    public void accept(I item) {
                        if (item instanceof ItemStack stack) {
                            screen.setTargetFromJei(stack);
                        }
                    }
                });
            }
            return List.of();
        }

        /** JEI 拖拽结束回调（目标已在 accept 里处理，无需额外动作） */
        @Override
        public void onComplete() {
        }
    }
}

package io.github.madoka520.ae2intelligence.client.gui.integration;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

/**
 * JEI 集成入口（查看器二选一的 JEI 侧，见 client/gui/browser）：
 * 让 JEI 物品面板在界面右侧显示，支持从 JEI 拖拽物品设为合成树目标。
 * <p>
 * 同时捕获 {@link IJeiRuntime} 供 {@link io.github.madoka520.ae2intelligence.client.gui.browser.JeiBrowser}
 * 使用（收割/查询/流体渲染）。JEI 通过 {@code @JeiPlugin} 注解扫描发现本类——
 * 未安装 JEI 时本类不会被加载（收割/查询实现也不会被实例化）。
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

        // 从 JEI 拖拽物品到目标格 → 设为合成树目标
        registration.addGhostIngredientHandler(SmartTreeScreen.class, new GhostHandler());
    }

    /** Ghost ingredient 处理器：从 JEI 拖拽物品到界面的目标格（与 EMI 版拖放等价） */
    private static class GhostHandler implements IGhostIngredientHandler<SmartTreeScreen> {
        /** JEI 拖拽目标：只注册目标格一个投放区（且仅接受物品类型成分） */
        @Override
        public <I> List<Target<I>> getTargetsTyped(SmartTreeScreen screen, ITypedIngredient<I> ingredient, boolean doStart) {
            Rect2i targetSlot = screen.getTargetSlotBounds();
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
                            screen.setTargetFromBrowser(stack);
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

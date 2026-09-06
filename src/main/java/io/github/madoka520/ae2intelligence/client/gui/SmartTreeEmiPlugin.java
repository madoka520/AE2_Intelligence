package io.github.madoka520.ae2intelligence.client.gui;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.widget.Bounds;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;

/**
 * EMI 集成：让 EMI 物品面板避让本界面、支持从 EMI 拖拽物品设为合成树目标。
 * <p>
 * EMI 是 AE2 官方支持的配方查看器（AE2 只内置 EMI/REI 集成），收割/机器名查询
 * 也全部走 EMI 的烘焙索引（见 {@link EmiRecipeHarvester}/{@link EmiMethodLookup}），
 * 就绪检查的统一入口在本类 {@link #available}。
 * JEI 版本的完整实现见分支 backup/pre-emi-jei。
 */
@EmiEntrypoint
public class SmartTreeEmiPlugin implements EmiPlugin {

    /** EMI 是否就绪（配方索引已烘焙）——收割/机器名查询/流体渲染的统一入口检查 */
    public static boolean available() {
        try {
            EmiRecipeManager manager = EmiApi.getRecipeManager();
            return manager != null && !manager.getCategories().isEmpty();
        } catch (Throwable t) {
            return false;   // EMI 未初始化完成（客户端加载极早期）
        }
    }

    /** 注册界面集成：面板边界（EMI 面板避让）+ 目标格拖放 */
    @Override
    public void register(EmiRegistry registry) {
        registry.addScreenBoundsProvider(SmartTreeScreen.class, SmartTreeEmiPlugin::screenBounds);
        registry.addDragDropHandler(SmartTreeScreen.class, SmartTreeEmiPlugin::dropStack);
    }

    /** 界面面板的实际边界（EMI 用此定位物品面板，等价 JEI 版的 IGuiProperties） */
    private static Bounds screenBounds(SmartTreeScreen screen) {
        Rect2i bounds = screen.getGuiBounds();
        return bounds == null
                ? new Bounds(0, 0, 0, 0)
                : new Bounds(bounds.getX(), bounds.getY(), bounds.getWidth(), bounds.getHeight());
    }

    /** 从 EMI 拖拽物品到目标格：命中目标格则设为合成树目标（等价 JEI 版的 ghost ingredient） */
    private static boolean dropStack(SmartTreeScreen screen, EmiIngredient ingredient, int x, int y) {
        Rect2i slot = screen.getTargetSlotBounds();
        if (slot == null || ingredient.getEmiStacks().isEmpty()) {
            return false;
        }
        ItemStack stack = ingredient.getEmiStacks().get(0).getItemStack();
        if (stack.isEmpty()) {
            return false;   // 只接受物品类型（流体等忽略）
        }
        if (x >= slot.getX() && x < slot.getX() + slot.getWidth()
                && y >= slot.getY() && y < slot.getY() + slot.getHeight()) {
            screen.setTargetFromEmi(stack);
            return true;
        }
        return false;
    }
}

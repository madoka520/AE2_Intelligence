package io.github.madoka520.ae2intelligence.client.gui.integration;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.widget.Bounds;
import io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen;
import io.github.madoka520.ae2intelligence.client.gui.browser.EmiBrowser;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;

/**
 * EMI 集成入口（查看器二选一的 EMI 侧，见 client/gui/browser）：
 * 让 EMI 物品面板避让本界面、支持从 EMI 拖拽物品设为合成树目标。
 * <p>
 * 收割/分类查询/流体渲染在 {@link EmiBrowser}（就绪检查也在那）。
 * EMI 通过 {@code @EmiEntrypoint} 注解扫描发现本类——未安装 EMI 时本类不会被加载。
 */
@EmiEntrypoint
public class SmartTreeEmiPlugin implements EmiPlugin {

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
            screen.setTargetFromBrowser(stack);
            return true;
        }
        return false;
    }
}

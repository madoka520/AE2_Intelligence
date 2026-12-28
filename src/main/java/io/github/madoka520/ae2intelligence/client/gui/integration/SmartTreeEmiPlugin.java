package io.github.madoka520.ae2intelligence.client.gui.integration;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiCraftingRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.Bounds;
import io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * EMI 集成入口（查看器二选一的 EMI 侧，见 client/gui/browser）：
 * 让 EMI 物品面板避让本界面、支持从 EMI 拖拽物品设为合成树目标。
 * <p>
 * 收割/分类查询/流体渲染在 {@link EmiBrowser}（就绪检查也在那）。
 * 终端融合配方（特殊配方）的展示在 {@link FusionDisplays}——以原版无序合成形态
 * 进「合成」类别（EmiCraftingRecipe，ae2wtlib 同款）。EMI 通过
 * {@code @EmiEntrypoint} 注解扫描发现本类——未安装 EMI 时本类不会被加载。
 */
@EmiEntrypoint
public class SmartTreeEmiPlugin implements EmiPlugin {

    /** 注册界面集成 + 融合配方展示：面板边界（EMI 面板避让）+ 目标格拖放 */
    @Override
    public void register(EmiRegistry registry) {
        registry.addScreenBoundsProvider(SmartTreeScreen.class, SmartTreeEmiPlugin::screenBounds);
        registry.addScreenBoundsProvider(
                io.github.madoka520.ae2intelligence.client.gui.PatternManageScreen.class,
                SmartTreeEmiPlugin::managerBounds);
        registry.addDragDropHandler(SmartTreeScreen.class, SmartTreeEmiPlugin::dropStack);

        // 终端融合（特殊配方）展示：原版「合成」类别的无序合成观感——类别/工作台位
        // （合成台）由 EMI 原版合成类别自带，无需注册；每个在场可融合终端一条，
        // ae2wtlib 在场时另有无线智能端变体各一条
        for (var display : FusionDisplays.all()) {
            registry.addRecipe(new EmiCraftingRecipe(
                    List.of(EmiStack.of(display.smart()), EmiStack.of(display.other())),
                    EmiStack.of(display.smart()),
                    display.id(), true));
        }
    }

    /** 界面面板的实际边界（EMI 用此定位物品面板，等价 JEI 版的 IGuiProperties） */
    private static Bounds screenBounds(SmartTreeScreen screen) {
        Rect2i bounds = screen.getGuiBounds();
        return bounds == null
                ? new Bounds(0, 0, 0, 0)
                : new Bounds(bounds.getX(), bounds.getY(), bounds.getWidth(), bounds.getHeight());
    }

    /** 样板管理总览的面板边界（EMI 侧栏避让，与树屏同款） */
    private static Bounds managerBounds(
            io.github.madoka520.ae2intelligence.client.gui.PatternManageScreen screen) {
        Rect2i bounds = screen.getGuiBounds();
        return bounds == null
                ? new Bounds(0, 0, 0, 0)
                : new Bounds(bounds.getX(), bounds.getY(), bounds.getWidth(), bounds.getHeight());
    }

    /** 从 EMI 拖拽到目标格：物品/流体/化学品都可设为合成树目标（流体/化学品 = 材料键
     *  顶级目标，2026-10-23/25 用户定稿"液体、化学品可作顶级合成物品"；JEI 版的
     *  ghost ingredient 同样三类成分都收，见 SmartTreeJeiPlugin） */
    private static boolean dropStack(SmartTreeScreen screen, EmiIngredient ingredient, int x, int y) {
        Rect2i slot = screen.getTargetSlotBounds();
        if (slot == null || ingredient.getEmiStacks().isEmpty()) {
            return false;
        }
        if (x < slot.getX() || x >= slot.getX() + slot.getWidth()
                || y < slot.getY() || y >= slot.getY() + slot.getHeight()) {
            return false;
        }
        var emi = ingredient.getEmiStacks().get(0);
        ItemStack stack = emi.getItemStack();
        if (!stack.isEmpty()) {
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug("[目标拖放] 物品 {}", stack);
            screen.setTargetFromBrowser(stack);
            return true;
        }
        // 流体堆（getItemStack 为空）：转自描述材料键（fluid:<id>）作顶级目标
        if (emi instanceof dev.emi.emi.api.stack.FluidEmiStack fluid) {
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug("[目标拖放] 流体 {}", fluid.getId());
            screen.setTargetFromMaterialKey("fluid:" + fluid.getId());
            return true;
        }
        // 化学品堆（气体/浆液/锭粉等，Mekanism ChemicalEmiStack 一族）：键空间 chem
        //（渲染经 MaterialKinds 的化学品描述符/AE 键注册表反查；id 须为合法资源地址）
        String id = emi.getId().toString();
        if (net.minecraft.resources.ResourceLocation.tryParse(id) != null) {
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug("[目标拖放] 化学品 {}", id);
            screen.setTargetFromMaterialKey("chem:" + id);
            return true;
        }
        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug("[目标拖放] 未识别的堆类型 {}", id);
        return false;
    }
}

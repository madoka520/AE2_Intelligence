package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.gui.browser.RecipeBrowsers;
import io.github.madoka520.ae2intelligence.client.gui.widget.TreeGraph;
import io.github.madoka520.ae2intelligence.crafting.MaterialSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import io.wispforest.owo.ui.core.OwoUIDrawContext;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 业务 → 通用树组件 的呈现分派（{@link TreeGraph.Presenter} 实现，无状态单例）：
 * 物品/材料/机器行怎么画、什么节点可双击、点击身份怎么算，全部收敛在这里——
 * 通用组件零业务知识。
 */
final class SmartTreePresenter implements TreeGraph.Presenter<SmartNodeData> {

    static final SmartTreePresenter INSTANCE = new SmartTreePresenter();

    /** 工具类只放静态成员，禁止实例化 */
    private SmartTreePresenter() {
    }

    // ---------- 快照类回调（节点构建时一次取值） ----------

    @Override
    public ItemStack icon(SmartNodeData data) {
        return data.stack();
    }

    @Override
    public String text(SmartNodeData data) {
        return data.label();
    }

    @Override
    public boolean customPaint(SmartNodeData data) {
        return !data.material().isEmpty();
    }

    @Override
    public int badge(SmartNodeData data) {
        // 配方/伪材料节点不显示数量（原判定：label 空 = 物品节点才画角标）
        return data.label().isEmpty() ? data.amount() : 0;
    }

    @Override
    public int color(SmartNodeData data) {
        return data.kind().color;
    }

    @Override
    public List<TreeGraph.NodeOption> options(SmartNodeData data) {
        var options = new ArrayList<TreeGraph.NodeOption>(data.machines().size());
        for (MachineSlot slot : data.machines()) {
            options.add(new TreeGraph.NodeOption(slot.icon(), slot.selected(), slot));
        }
        return options;
    }

    @Override
    public Object branchGroup(SmartNodeData data) {
        return data.branchRecipe();
    }

    // ---------- 实时回调（每次交互调用） ----------

    @Override
    public void paint(OwoUIDrawContext context, SmartNodeData data, int sx, int sy, int size, float zoom) {
        var spec = MaterialSpec.parse(data.material());
        if (spec == null) {
            this.paintItem(context, data.stack(), sx, sy, size, zoom);
            return;
        }
        var browsers = RecipeBrowsers.get();
        var pose = context.pose();
        pose.pushPose();
        pose.translate(sx + iconPad(size, zoom), sy + iconPad(size, zoom), 0);
        pose.scale(zoom, zoom, 1);
        boolean rendered = false;
        switch (spec.kind()) {
            case MaterialSpec.FLUID -> {
                var fluidId = ResourceLocation.tryParse(spec.id());
                var fluid = fluidId == null ? null
                        : BuiltInRegistries.FLUID.get(fluidId);
                rendered = fluid != null && fluid != net.minecraft.world.level.material.Fluids.EMPTY
                        && browsers.renderFluid(context, 0, 0, fluid, (int) Math.max(1, spec.amount()));
            }
            case MaterialSpec.CHEMICAL ->
                    rendered = browsers.renderChemical(context, 0, 0, spec.id(), spec.amount());
            default -> {
                // 未知键空间：直接走兜底色块
            }
        }
        pose.popPose();
        if (rendered) {
            return;
        }
        // 手绘兜底：流体 = tint 色块 + 静置贴图（色块保证贴图万一被管线丢弃仍可辨识）；
        // 化学品/未知键空间 = 紫色块（气体语义色）
        int x = (int) Math.round(sx + iconPad(size, zoom));
        int y = (int) Math.round(sy + iconPad(size, zoom));
        int side = Math.max(1, size - 2);
        if (MaterialSpec.FLUID.equals(spec.kind())) {
            var fluidId = ResourceLocation.tryParse(spec.id());
            var fluid = fluidId == null ? null
                    : BuiltInRegistries.FLUID.get(fluidId);
            if (fluid != null && fluid != net.minecraft.world.level.material.Fluids.EMPTY) {
                var stack = new FluidStack(fluid, FluidType.BUCKET_VOLUME);
                var ext = IClientFluidTypeExtensions.of(fluid);
                var sprite = net.minecraft.client.Minecraft.getInstance()
                        .getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)
                        .apply(ext.getStillTexture(stack));
                int tint = ext.getTintColor(stack);
                float r = (tint >> 16 & 0xFF) / 255.0F;
                float g = (tint >> 8 & 0xFF) / 255.0F;
                float b = (tint & 0xFF) / 255.0F;
                context.fill(x, y, x + side, y + side, 0xFF000000 | (tint & 0xFFFFFF));
                context.blit(x, y, side, side, 0, sprite, r, g, b, 1.0F);
                return;
            }
        }
        context.fill(x, y, x + side, y + side, 0xFF9C6FD8);
    }

    @Override
    public List<net.minecraft.network.chat.Component> tooltip(SmartNodeData data,
                                                              @Nullable TreeGraph.NodeOption hoveredOption) {
        return NodeTooltip.build(data, hoveredOption != null ? (MachineSlot) hoveredOption.tag() : null);
    }

    @Override
    public boolean doubleClickCapable(SmartNodeData data) {
        // 双击进样板编辑：任意物品节点（hub/样板覆盖态也行——配方由服务端按
        // "选择记忆 > 首条收割配方 > 原版兜底"解析）；带配方的材料节点与化学品配方机器行同享。
        // 机器图标、分支节点（label 节点）永远不构成双击
        boolean labelNode = !data.label().isEmpty();
        return !labelNode
                || (!data.material().isEmpty() && data.recipeId() != null)
                || isChemicalRecipe(data.recipeId());
    }

    @Override
    public String nodeId(SmartNodeData data) {
        return BuiltInRegistries.ITEM.getKey(data.stack().getItem()).toString();
    }

    // ---------- 辅助 ----------

    /** 是否化学品配方的合成 id（ae2intelligence:chem/<hash>，收割的"产出化学品"配方） */
    static boolean isChemicalRecipe(@Nullable ResourceLocation recipeId) {
        return recipeId != null && "ae2intelligence".equals(recipeId.getNamespace())
                && recipeId.getPath().startsWith("chem/");
    }

    /** 图标在方框内沿的居中内边距（16px 图标 × zoom，内沿宽 = size-1） */
    private static float iconPad(int size, float zoom) {
        return (float) ((size - 1 - 16 * zoom) / 2.0);
    }

    /** 物品图标的自绘兜底（材料规格解析失败时按物品画），与通用组件的物品路径同几何 */
    private static void paintItem(OwoUIDrawContext context, ItemStack stack, int sx, int sy, int size, float zoom) {
        var pose = context.pose();
        pose.pushPose();
        pose.translate(sx + iconPad(size, zoom), sy + iconPad(size, zoom), 0);
        pose.scale(zoom, zoom, 1);
        context.renderItem(stack, 0, 0);
        pose.popPose();
    }
}

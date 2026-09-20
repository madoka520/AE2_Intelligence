package io.github.madoka520.ae2intelligence.client.gui.browser;

import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;

import javax.annotation.Nullable;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 材料键空间的客户端描述符注册表：每种键空间（{@link MaterialSpec#FLUID} 流体 /
 * {@link MaterialSpec#CHEMICAL} 化学品）在此声明自己的
 * 标题 / 图标绘制（查看器渲染 + 手绘兜底）/ tooltip 附加行 / 是否有可上溯收割的生产配方源。
 * <p>
 * 图标渲染、悬停提示、收割判定全部经 {@link #of} 分派——<b>新增键空间 = 注册一个
 * 描述符 + {@link MaterialSpec#toGenericStack} 加一支编码逻辑</b>，事件路由/布局/命中零改动。
 */
public final class MaterialKinds {

    /** 一种键空间的客户端行为描述 */
    public interface Descriptor {

        /** 键空间标识（与 {@link MaterialSpec} 的 kind 常量对应） */
        String kind();

        /** 悬停标题行（fallbackLabel = 服务端随树带来的展示层标签，注册表查不到时用） */
        Component title(MaterialSpec spec, String fallbackLabel);

        /**
         * 悬停附加行（数量等，跟在标题后）。
         *
         * @param patternEditable 该节点<b>当前</b>双击是否能进样板编码（NodeGestures
         *                        双击资格，由调用方传入）——材料类型若需随双击资格
         *                        出现/隐藏动作提示，必须以此标记为准（防 tooltip 承诺
         *                        做不到的动作）。当前流/化学品的双击提示统一走
         *                        NodeTooltip 的 [双击] 行，本方法只给数量与状态事实
         */
        List<Component> tooltipExtras(MaterialSpec spec, boolean patternEditable);

        /** 图标绘制：查看器渲染器（16px 逻辑基准 + pose 缩放）+ 手绘兜底 */
        void paint(OwoUIDrawContext context, MaterialSpec spec, int sx, int sy, int size, float zoom);

        /** 是否有生产配方源可上溯收割（化学品：溶解室/洗矿机等；流体：热力膨胀熔融体系等
         *  有机器配方的流体，经查看器产出索引反查；无配方源的流体自然保持终端叶子） */
        boolean harvestUpstream();
    }

    private static final Map<String, Descriptor> REGISTRY = Map.of(
            MaterialSpec.FLUID, new FluidKind(),
            MaterialSpec.CHEMICAL, new ChemicalKind());

    /** 兜底色块（气体语义紫——查看器渲染不可用时的保底可见） */
    private static final int FALLBACK_PURPLE = 0xFF9C6FD8;

    /** 工具类只放静态成员，禁止实例化 */
    private MaterialKinds() {
    }

    /** 按键空间取描述符；未注册的键空间走 UNKNOWN 兜底（紫块 + 裸 id 标题） */
    public static Descriptor of(String kind) {
        return REGISTRY.getOrDefault(kind, UNKNOWN);
    }

    // ---------- 流体 ----------

    /** AE2 一等流体：标题 = 流体名，渲染走查看器流体渲染器，手绘兜底 = tint 色块 + 静置贴图 */
    private static final class FluidKind implements Descriptor {

        @Override
        public String kind() {
            return MaterialSpec.FLUID;
        }

        @Override
        public Component title(MaterialSpec spec, String fallbackLabel) {
            var fluid = fluidOf(spec.id());
            return fluid != null
                    ? new FluidStack(fluid, FluidType.BUCKET_VOLUME).getHoverName()
                    : Component.literal(fallbackLabel);
        }

        @Override
        public List<Component> tooltipExtras(MaterialSpec spec, boolean patternEditable) {
            var lines = new ArrayList<Component>();
            if (spec.amount() > 0) {
                lines.add(Component.translatable("tooltip.ae2intelligence.material.amount", spec.amount())
                        .withStyle(ChatFormatting.GRAY));
            }
            // 双击动作提示由 NodeTooltip 的 [双击] 行统一给（随 patternEditable 出现），
            // 此处不再重复机制说明文案（2026-09-18 用户定稿：废话全删，最简语言）
            return lines;
        }

        @Override
        public void paint(OwoUIDrawContext context, MaterialSpec spec, int sx, int sy, int size, float zoom) {
            var fluid = fluidOf(spec.id());
            // 查看器渲染器：translate 到图标内沿后按 16px 逻辑基准缩放（观感与查看器界面一致）
            var pose = context.pose();
            pose.pushPose();
            pose.translate(sx + iconPad(size, zoom), sy + iconPad(size, zoom), 0);
            pose.scale(zoom, zoom, 1);
            boolean rendered = fluid != null && RecipeBrowsers.get().renderFluid(
                    context, 0, 0, fluid, (int) Math.max(1, spec.amount()));
            pose.popPose();
            if (rendered) {
                return;
            }
            // 手绘兜底：tint 色块 + 静置贴图（色块保证贴图万一被 owo 管线丢弃仍可辨识）
            if (fluid == null) {
                return;
            }
            int x = (int) Math.round(sx + iconPad(size, zoom));
            int y = (int) Math.round(sy + iconPad(size, zoom));
            int side = Math.max(1, size - 2);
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
        }

        @Override
        public boolean harvestUpstream() {
            // 流体也可能有机器配方（热力膨胀熔融末影等）：同样上溯收割 + 函数折叠；
            // 查无配方的流体（纯环境水等）收割不到东西，自然保持终端叶子
            return true;
        }
    }

    // ---------- 化学品 ----------

    /**
     * Mekanism 化学品：<b>图标走 AE2 键渲染注册表，取名走 AEKey 实例方法</b>（2026-09-19 用户
     * 定稿"只要是化学品就应该能看到"——经 AmCompatibility.chemicalKey 从注册表全量
     * 还原 AEKey，任何已注册化学品天然可用，与查看器收割索引无关；缺 AM 时注册表
     * 反查不可用，回退注册 id 文字 + 紫块兜底）；有上溯配方源
     */
    private static final class ChemicalKind implements Descriptor {

        @Override
        public String kind() {
            return MaterialSpec.CHEMICAL;
        }

        @Override
        public Component title(MaterialSpec spec, String fallbackLabel) {
            var key = chemicalKey(spec);
            // 取名走 AEKey 实例方法（AE2 接口管理终端同款，自带缓存，任何键空间天然
            // 可用——不依赖渲染 handler 注册，无 AEKeyRendering.getOrThrow 异常路径）
            if (key != null) {
                return key.getDisplayName().copy().withStyle(ChatFormatting.WHITE);
            }
            return Component.literal(spec.id()).withStyle(ChatFormatting.WHITE);
        }

        /** 化学品 id → AEKey（AM 注册表全量反查；缺 AM/未注册返回 null） */
        @Nullable
        private static appeng.api.stacks.AEKey chemicalKey(MaterialSpec spec) {
            var id = net.minecraft.resources.ResourceLocation.tryParse(spec.id());
            return id == null ? null
                    : io.github.madoka520.ae2intelligence.compat.AmCompatibility.chemicalKey(id);
        }

        @Override
        public List<Component> tooltipExtras(MaterialSpec spec, boolean patternEditable) {
            var lines = new ArrayList<Component>();
            if (spec.amount() > 0) {
                lines.add(Component.translatable("tooltip.ae2intelligence.material.amount", spec.amount())
                        .withStyle(ChatFormatting.GRAY));
            }
            if (!io.github.madoka520.ae2intelligence.compat.AmCompatibility.enabled()) {
                // 状态事实一行说清（最简语言，2026-09-18 用户定稿）；可编码时不再
                // 重复动作提示——NodeTooltip 的 [双击] 行统一给（随 patternEditable）
                lines.add(Component.translatable("tooltip.ae2intelligence.material.chem_not_encodable")
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
            return lines;
        }

        @Override
        public void paint(OwoUIDrawContext context, MaterialSpec spec, int sx, int sy, int size, float zoom) {
            // AE2 键渲染注册表（AM 注册的化学品渲染器 = AE2 终端同款）：translate 到
            // 图标内沿后按 16px 逻辑基准缩放（先框后画，不存在被框盖住的问题）
            var key = chemicalKey(spec);
            if (key != null) {
                var pose = context.pose();
                pose.pushPose();
                pose.translate(sx + iconPad(size, zoom), sy + iconPad(size, zoom), 0);
                pose.scale(zoom, zoom, 1);
                try {
                    appeng.api.client.AEKeyRendering.drawInGui(
                            net.minecraft.client.Minecraft.getInstance(), context, 0, 0, key);
                    pose.popPose();
                    return;
                } catch (IllegalArgumentException noRenderer) {
                    pose.popPose();
                    // 该键空间无渲染器：落紫块兜底（下方 fallbackBlock）
                }
            }
            fallbackBlock(context, sx, sy, size, zoom);
        }

        @Override
        public boolean harvestUpstream() {
            return true;
        }
    }

    // ---------- 未知键空间兜底 ----------

    private static final Descriptor UNKNOWN = new Descriptor() {
        @Override
        public String kind() {
            return "";
        }

        @Override
        public Component title(MaterialSpec spec, String fallbackLabel) {
            return Component.literal(spec.id());
        }

        @Override
        public List<Component> tooltipExtras(MaterialSpec spec, boolean patternEditable) {
            var lines = new ArrayList<Component>();
            if (spec.amount() > 0) {
                lines.add(Component.translatable("tooltip.ae2intelligence.material.amount", spec.amount())
                        .withStyle(ChatFormatting.GRAY));
            }
            return lines;
        }

        @Override
        public void paint(OwoUIDrawContext context, MaterialSpec spec, int sx, int sy, int size, float zoom) {
            fallbackBlock(context, sx, sy, size, zoom);
        }

        @Override
        public boolean harvestUpstream() {
            return false;
        }
    };

    // ---------- 共享辅助 ----------

    /** 未注册/缺失的流体解析（null = 查不到） */
    private static net.minecraft.world.level.material.Fluid fluidOf(String id) {
        var fluidId = ResourceLocation.tryParse(id);
        var fluid = fluidId == null ? null : BuiltInRegistries.FLUID.get(fluidId);
        return fluid != null && fluid != net.minecraft.world.level.material.Fluids.EMPTY ? fluid : null;
    }

    /** 手绘兜底色块（气体语义紫），填满方框内沿 */
    private static void fallbackBlock(OwoUIDrawContext context, int sx, int sy, int size, float zoom) {
        int x = (int) Math.round(sx + iconPad(size, zoom));
        int y = (int) Math.round(sy + iconPad(size, zoom));
        int side = Math.max(1, size - 1);
        context.fill(x, y, x + side, y + side, FALLBACK_PURPLE);
    }

    /** 图标在方框内沿的居中内边距（16px 图标 × zoom，内沿宽 = size-1）。
     *  floor 取整：调用方传入量化 zoom（16×zoom = 整数像素），原点也落整数像素，
     *  分数原点会让贴图采样外溢 1px 压到边框描边 */
    private static float iconPad(int size, float zoom) {
        return (int) ((size - 1 - 16 * zoom) / 2.0);
    }
}

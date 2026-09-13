package io.github.madoka520.ae2intelligence.crafting.records;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.GenericStack;
import io.github.madoka520.ae2intelligence.compat.AmCompatibility;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/**
 * 非物品材料的统一表示（材料键）：<b>键空间 + id + 数量</b>。
 * <p>
 * 物品走原本的 ItemStack 路径；流体/化学品（以及未来的新键空间，如其它模组的
 * 自定义材料）一律用本类贯穿全链路——树上叶子、序列化列、渲染分派、tooltip、
 * 截断键、样板编码全部消费同一个规格字符串 {@code "键空间:id 数量"}，
 * 新增键空间只需：在 {@link #KINDS} 登记键空间 + 实现 {@link #toGenericStack} 的
 * 编码逻辑 + 客户端 MaterialKinds 注册一个描述符，事件路由/handler/记忆零改动。
 * <p>
 * 键空间：{@link #FLUID}（AE2 一等流体，AEFluidKey 可直接进样板）、
 * {@link #CHEMICAL}（Mekanism 化学品，装 Applied Mekanistics 时经
 * {@link AmCompatibility} 以 MekanismKey 进样板）。
 */
public record MaterialSpec(String kind, String id, long amount) {

    /** AE2 一等流体（GenericStack(AEFluidKey, mB)） */
    public static final String FLUID = "fluid";
    /** Mekanism 化学品（Applied Mekanistics 的 MekanismKey） */
    public static final String CHEMICAL = "chem";
    /** 已注册的全部键空间（自描述键路由用；新增键空间在此登记） */
    public static final java.util.Set<String> KINDS = java.util.Set.of(FLUID, CHEMICAL);

    /** 序列化规格："键空间:id 数量"（数量 0 = 未知的省略态，渲染不受影响） */
    public String format() {
        return this.kind + ":" + this.id + (this.amount > 0 ? " " + this.amount : "");
    }

    /**
     * 解析规格字符串（树数据列 / 收割条目）；格式异常返回 null（调用方按缺材料处理）。
     */
    public static MaterialSpec parse(String spec) {
        if (spec == null || spec.isBlank()) {
            return null;
        }
        int colon = spec.indexOf(':');
        int space = spec.indexOf(' ');
        String kind = colon > 0 ? spec.substring(0, colon) : "";
        String id = spec.substring(colon + 1, space > colon ? space : spec.length());
        long amount = 0;
        if (space > colon) {
            try {
                amount = Long.parseLong(spec.substring(space + 1));
            } catch (NumberFormatException ignored) {
                // 数量段异常：按未知（0）处理
            }
        }
        if (kind.isEmpty() || id.isEmpty()) {
            return null;
        }
        return new MaterialSpec(kind, id, amount);
    }

    /**
     * 截断/选择/记忆键：<b>自描述前缀形态 {@code "键空间:id"}</b>（如 "chem:mekanism:hydrogen"）。
     * 物品键恒为 "命名空间:路径"（单冒号），材料键至少两个冒号——服务端凭形态路由
     * 物品/材料通道（{@link #isMaterialKey}），不靠注册表嗅探（材料 id 撞物品 id 会误路由）。
     */
    public String truncationKey() {
        return this.kind + ":" + this.id;
    }

    /**
     * 是否材料键（自描述形态：至少两个冒号且首段为已注册键空间）。
     * 旧存档里未加前缀的化学品键（单冒号）不满足形态 → 按未注册物品丢弃，一次性作废。
     */
    public static boolean isMaterialKey(String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        int first = key.indexOf(':');
        return first > 0 && key.indexOf(':', first + 1) > 0
                && KINDS.contains(key.substring(0, first));
    }

    /**
     * 服务端：构造可直接进处理样板的 {@link GenericStack}。
     * 流体 → AEFluidKey；化学品 → Applied Mekanistics 的 MekanismKey（未装/未注册返回 null）。
     * 数量为 0（未知，JEI 化学品）时化学品按 1mB 兜底、流体按 1000mB（一桶）兜底。
     */
    public GenericStack toGenericStack() {
        if (FLUID.equals(this.kind)) {
            var fluidId = ResourceLocation.tryParse(this.id);
            Fluid fluid = fluidId == null ? Fluids.EMPTY : BuiltInRegistries.FLUID.get(fluidId);
            if (fluid == Fluids.EMPTY) {
                return null;
            }
            long mb = this.amount > 0 ? this.amount : 1000;
            return new GenericStack(AEFluidKey.of(fluid), (int) Math.min(Integer.MAX_VALUE, mb));
        }
        if (CHEMICAL.equals(this.kind)) {
            var chemicalId = ResourceLocation.tryParse(this.id);
            return chemicalId == null ? null
                    : AmCompatibility.chemicalStack(chemicalId, Math.max(1, this.amount));
        }
        return null;   // 未知键空间：无法编码（未来键空间在此扩展）
    }
}

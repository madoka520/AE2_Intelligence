package io.github.madoka520.ae2intelligence.compat;

import io.github.madoka520.ae2intelligence.core.ModLog;
import appeng.api.stacks.GenericStack;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

/**
 * Applied Mekanistics 联动桥（optional，未安装自动降级）：
 * <p>
 * AM（modid {@code appmek}，包名 me.ramidzkh.mekae2）把 Mekanism 化学品注册成 AE2 的
 * 第三键空间（{@code MekanismKey extends AEKey}），样板因此可编码气体——树上的化学品
 * 材料叶子（"数量|注册id" 规格）由此升级为可直接编码的样板输入。
 * <p>
 * 类加载隔离：Mekanism/AM 的类只在 {@link Holder} 内部被触碰，两个模组任一缺失时
 * Holder 不会被加载（同 client/gui/browser 的 holder 手法），玩家侧无崩溃风险。
 */
public final class AmCompatibility {

    /** 检测一次、终身使用（模组列表不会运行时变化） */
    private static final boolean ENABLED = detect();

    /** 工具类只放静态成员，禁止实例化 */
    private AmCompatibility() {
    }

    /** AM 联动是否可用（mekanism + mekae2 都已安装且类可加载） */
    public static boolean enabled() {
        return ENABLED;
    }

    /** 检测：模组在场才触碰 Holder（类加载失败按降级处理，不挡主流程） */
    private static boolean detect() {
        try {
            if (!ModList.get().isLoaded("mekanism") || !ModList.get().isLoaded("appmek")) {
                return false;
            }
            return Holder.PROBE;
        } catch (Throwable t) {
            ModLog.LOGGER.warn("Applied Mekanistics 联动不可用，气体材料降级为标注-only", t);
            return false;
        }
    }

    /**
     * JEI 材料值 → 化学品注册 id（非化学品或联动不可用返回 null）。
     * 化学品键统一走注册 id（与 EMI 一致），JEI 显示名只在降级时作键。
     */
    public static ResourceLocation chemicalIdOf(Object ingredientValue) {
        if (!ENABLED) {
            return null;
        }
        try {
            return Holder.chemicalIdOf(ingredientValue);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * JEI 材料值 → 化学品数量（非化学品/联动不可用返回 0 = 未知，调用方按 1 兜底）。
     * 化学品链上溯收割的输出量提取用。
     */
    public static long chemicalAmountOf(Object ingredientValue) {
        if (!ENABLED) {
            return 0;
        }
        try {
            return Holder.chemicalAmountOf(ingredientValue);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /**
     * 化学品注册 id → AM 键（{@code MekanismKey extends AEKey}；联动不可用/未注册返回
     *  null）。树上的化学品叶子经它还原成 AEKey 后直接走 AE2 的键渲染注册表
     *  （AEKeyRendering）绘制/取名——不再依赖查看器收割索引（2026-09-19 用户定稿
     *  "只要是样板/化学品就应该能看到"，注册表全量、与收割无关）
     */
    public static appeng.api.stacks.AEKey chemicalKey(ResourceLocation chemicalId) {
        if (!ENABLED) {
            return null;
        }
        try {
            return Holder.chemicalKey(chemicalId);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 化学品注册 id + 数量 → AM 键的 {@link GenericStack}（可直接进处理样板输入格）。
     * 联动不可用/注册表查不到（化学品未注册）返回 null，调用方按标注-only 降级。
     */
    public static GenericStack chemicalStack(ResourceLocation chemicalId, long amount) {
        if (!ENABLED || amount <= 0) {
            return null;
        }
        try {
            return Holder.chemicalStack(chemicalId, amount);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * AE2 键 → 化学品注册 id：键是 appmek 的 MekanismKey 时给出它的注册 id，否则（含联动不可用）
     * 返回 null。树 / 收割侧要把 AE2 键翻译成材料键时用它：流体键不需要联动，化学品键经这里取 id
     * 后由调用方构造材料键（本桥只向上提供 id，不依赖材料键的类型）。
     * 当前无调用方——API 保留备树/收割侧将来用（2026-09-19 定稿，见 AGENTS）。
     */
    public static ResourceLocation chemicalIdOfKey(appeng.api.stacks.AEKey key) {
        if (!ENABLED) {
            return null;
        }
        try {
            return Holder.chemicalIdOfKey(key);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** AM/Mekanism 类的隔离加载点：只在两个模组都已加载时被触碰 */
    private static final class Holder {
        static final boolean PROBE = true;

        static ResourceLocation chemicalIdOfKey(appeng.api.stacks.AEKey key) {
            if (key instanceof me.ramidzkh.mekae2.ae2.MekanismKey chemical) {
                return chemical.getId();
            }
            return null;
        }

        static ResourceLocation chemicalIdOf(Object value) {
            // Mekanism 10.5+ 化学品类已去泛型（ChemicalStack 不再带类型参数）；
            // 10.7.11+ 注册名取 Holder 的 ResourceKey（getTypeRegistryName 已弃用待移除）
            if (value instanceof mekanism.api.chemical.ChemicalStack stack && !stack.isEmpty()) {
                var key = stack.getChemicalHolder().getKey();
                return key != null ? key.location() : null;
            }
            return null;
        }

        static long chemicalAmountOf(Object value) {
            if (value instanceof mekanism.api.chemical.ChemicalStack stack && !stack.isEmpty()) {
                return stack.getAmount();
            }
            return 0;
        }

        static appeng.api.stacks.AEKey chemicalKey(ResourceLocation id) {
            // 注册表全量反查（不落 DefaultedRegistry 默认回退）——与收割索引无关
            var holder = mekanism.api.MekanismAPI.CHEMICAL_REGISTRY.getHolder(id);
            if (holder.isEmpty()) {
                return null;
            }
            return me.ramidzkh.mekae2.ae2.MekanismKey.of(
                    new mekanism.api.chemical.ChemicalStack(holder.get(), 1));
        }

        static GenericStack chemicalStack(ResourceLocation id, long amount) {
            // 10.7.11+ 构造走 Holder 形态（ChemicalStack(Chemical, long) 与 Chemical.getAsHolder()
            // 均已弃用待移除）；未注册 id 经 getHolder 显式判空（不落 DefaultedRegistry 的默认回退）
            var holder = mekanism.api.MekanismAPI.CHEMICAL_REGISTRY.getHolder(id);
            if (holder.isEmpty()) {
                return null;
            }
            var chemicalStack = new mekanism.api.chemical.ChemicalStack(holder.get(), amount);
            if (chemicalStack.isEmpty()) {
                return null;
            }
            return new GenericStack(
                    me.ramidzkh.mekae2.ae2.MekanismKey.of(chemicalStack), amount);
        }
    }
}

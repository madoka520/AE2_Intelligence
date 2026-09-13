package io.github.madoka520.ae2intelligence.client.gui.browser;

import io.github.madoka520.ae2intelligence.crafting.records.ExternalRecipeDef;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;

/**
 * 配方查看器集成接口：统一 EMI / JEI 两套实现的能力
 * （就绪检查、按产出收割外部配方、分类查询、工作台位图标）。
 * <p>
 * 实现选择见 {@link RecipeBrowsers}（EMI 优先，其次 JEI）；
 * 屏幕集成（面板避让、拖拽设目标）不走本接口——各查看器用自己的插件入口注册
 * （{@code SmartTreeEmiPlugin} / {@code SmartTreeJeiPlugin}），回调都汇到
 * {@code SmartTreeScreen} 的同三个方法（只含 MC 类型，无查看器类型）。
 * <p>
 * 返回的 {@link ExternalRecipeDef} 与分类 uid（typeUid）是客户端-服务端
 * 协议契约：服务端只把 category 当不透明字符串原样传回，由客户端实现负责解释。
 */
public interface RecipeBrowser {

    /** 分类显示信息：标题（已本地化的机器/方式名）+ 图标（工作台位/催化剂物品，可能为 null） */
    record MethodInfo(String title, @Nullable ItemStack icon) {
    }

    /** 查看器是否就绪（配方索引已构建）——收割/查询的统一前置检查；加载极早期可能未就绪 */
    boolean available();

    /**
     * 收集查看器中产出指定物品集合的全部机器配方（外部配方）。
     * 跳过 minecraft 命名空间（服务端原版索引已精确覆盖，避免重复与失真）。
     */
    List<ExternalRecipeDef> harvest(Set<Item> targets);

    /** 按配方查分类显示信息：先经配方 id 反查分类，失败用 typeUid（外部配方自带的分类 uid）直查；未就绪/查不到返回 null */
    @Nullable
    MethodInfo byRecipe(ResourceLocation recipeId, String typeUid);

    /** 解析配方所属的分类 id（树数据里机器槽按它并查全部类别的工作台位）；未就绪返回 null */
    @Nullable
    ResourceLocation categoryIdOf(ResourceLocation recipeId, String typeUid);

    /** 分类的工作台位图标（"什么机器能做这类配方"，如熔炼类别的高炉/其它模组熔炉） */
    List<ItemStack> workstationIcons(ResourceLocation categoryId);

    /**
     * 用查看器自己的渲染器画流体图标（与 EMI/JEI 界面里完全一致的观感）。
     * 16px 基准绘制，缩放由调用方的 pose 负责；查看器未就绪返回 false，调用方走手绘兜底。
     */
    default boolean renderFluid(net.minecraft.client.gui.GuiGraphics context, int x, int y,
                                net.minecraft.world.level.material.Fluid fluid, int amountMb) {
        return false;
    }

    /**
     * 画气体等化学品图标（查看器收割时索引的化学品，观感与其界面一致）。
     * key = EMI 注册 id / JEI 显示名（收割时的原键）；16px 基准，缩放由调用方 pose 负责；
     * 索引里查不到（收割缓存已失效等）返回 false，调用方走兜底色块。
     */
    default boolean renderChemical(net.minecraft.client.gui.GuiGraphics context, int x, int y,
                                   String key, long amount) {
        return false;
    }

    /** 化学品的显示名（tooltip 用）；查不到返回 null（调用方直接展示键） */
    @Nullable
    default String chemicalName(String key) {
        return null;
    }

    /**
     * 收集查看器中"产出指定化学品"的机器配方（化学品链上溯：溶解室 矿石→脏浆液、
     * 洗矿机 脏浆液+水→纯净浆液…）。跳过 minecraft 命名空间；JEI 侧暂未实现（返回空）。
     */
    default List<MaterialRecipeDef> harvestChemicals(Set<String> chemicalKeys) {
        return List.of();
    }

    /** 服务端配方同步（进世界 / /reload）后失效实现侧缓存（如 JEI 的收割全量缓存）；默认无操作 */
    default void invalidateCaches() {
    }
}

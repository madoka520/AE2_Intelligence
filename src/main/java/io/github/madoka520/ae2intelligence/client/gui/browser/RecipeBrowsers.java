package io.github.madoka520.ae2intelligence.client.gui.browser;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.crafting.records.ExternalRecipeDef;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;

/**
 * 配方查看器门面：按玩家安装的查看器选定实现并转发调用（调用方保持静态风格）。
 * <p>
 * 优先级 <b>EMI &gt; JEI</b>（都装用 EMI——AE2 只内置 EMI/REI 集成，且 EMI 官方
 * 在与 JEI 同装时会自动协同并隐藏 JEI 面板，与生态行为一致）。
 * <p>
 * 类加载隔离：{@link EmiBrowser}/{@link JeiBrowser} 只在对应模组已加载后才经
 * holder 内部类触碰（缺谁不加载谁的类，防 NoClassDefFoundError——NEI/EMI 混装
 * 集成崩模组的前车之鉴）。前置二选一的强制检查在模组构造器
 * （{@code AE2Intelligence}），此处 Noop 只是防御性兜底。
 */
public final class RecipeBrowsers {

    /** 检测一次、终身使用；就绪与否由各实现的 available() 动态判断（索引构建晚于加载） */
    private static final RecipeBrowser ACTIVE = detect();

    /** 工具类只放静态成员，禁止实例化 */
    private RecipeBrowsers() {
    }

    /** 按安装情况选定实现：EMI → JEI → Noop（防御兜底，正常走不到） */
    private static RecipeBrowser detect() {
        try {
            if (ModList.get().isLoaded("emi")) {
                AE2Intelligence.LOGGER.info("配方查看器：EMI");
                return EmiHolder.BROWSER;
            }
            if (ModList.get().isLoaded("jei")) {
                AE2Intelligence.LOGGER.info("配方查看器：JEI");
                return JeiHolder.BROWSER;
            }
            AE2Intelligence.LOGGER.warn("配方查看器：未检测到 EMI/JEI，机器增强与外部配方收割不可用");
        } catch (Throwable t) {
            // 检测本身异常（极早期类加载问题等）：退 Noop，不挡主流程
            AE2Intelligence.LOGGER.warn("配方查看器检测异常，功能降级", t);
        }
        return new NoopBrowser();
    }

    /** 当前激活的查看器实现 */
    public static RecipeBrowser get() {
        return ACTIVE;
    }

    /** 查看器是否就绪（收割/查询/流体渲染的前置检查） */
    public static boolean available() {
        return ACTIVE.available();
    }

    /** 收割产出指定物品集合的全部机器配方（外部配方） */
    public static List<ExternalRecipeDef> harvest(
            Set<Item> targets) {
        return ACTIVE.harvest(targets);
    }

    /** 按配方查分类显示信息（标题+图标）；未就绪/查不到返回 null */
    @Nullable
    public static RecipeBrowser.MethodInfo byRecipe(ResourceLocation recipeId, String typeUid) {
        return ACTIVE.byRecipe(recipeId, typeUid);
    }

    /** 解析配方所属分类 id；未就绪返回 null */
    @Nullable
    public static ResourceLocation categoryIdOf(ResourceLocation recipeId, String typeUid) {
        return ACTIVE.categoryIdOf(recipeId, typeUid);
    }

    /** 分类的全部工作台位图标 */
    public static List<ItemStack> workstationIcons(ResourceLocation categoryId) {
        return ACTIVE.workstationIcons(categoryId);
    }

    /** 用查看器自己的渲染器画流体图标（观感与 EMI/JEI 界面一致）；未就绪返回 false */
    public static boolean renderFluid(net.minecraft.client.gui.GuiGraphics context, int x, int y,
                                      net.minecraft.world.level.material.Fluid fluid, int amountMb) {
        return ACTIVE.renderFluid(context, x, y, fluid, amountMb);
    }

    /** 服务端配方同步（进世界 / /reload）后失效实现侧缓存（由 ClientSetup 的 RecipesUpdatedEvent 调） */
    public static void invalidateCaches() {
        ACTIVE.invalidateCaches();
    }

    /** EMI 实现的类加载隔离点：本类只在 "emi" 已加载时被触碰 */
    private static final class EmiHolder {
        static final RecipeBrowser BROWSER = new EmiBrowser();
    }

    /** JEI 实现的类加载隔离点：本类只在 "jei" 已加载时被触碰 */
    private static final class JeiHolder {
        static final RecipeBrowser BROWSER = new JeiBrowser();
    }
}

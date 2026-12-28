package io.github.madoka520.ae2intelligence.client.gui.integration;

import io.github.madoka520.ae2intelligence.core.ModIds;
import io.github.madoka520.ae2intelligence.core.ModLog;
import appeng.recipes.AERecipeTypes;
import appeng.recipes.handlers.ChargerRecipe;
import appeng.recipes.handlers.InscriberRecipe;
import appeng.recipes.transform.TransformRecipe;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;

import javax.annotation.Nullable;

/**
 * AE2→JEI 桥接补丁：AE2 在 1.21.1 只内置 EMI/REI 集成，纯 JEI 环境下其机器配方
 * （压印/充电/水晶转化）在 JEI 里完全不可见。本插件把这三个分类注册进 JEI，
 * 使 JEI 侧的收割、机器名/工作台位查询与 EMI 侧等价，玩家也能在 JEI 里浏览 AE2 配方。
 * <p>
 * 让位门槛（{@link #shouldBridge}）：装了 <b>AE2 JEI Integration</b>
 * （modid {@code ae2jeiintegration}，JEI 作者 mezz 参与维护的第三方 AE2↔JEI 桥）
 * 或 EMI 时由它们接管，本桥不注册分类，只补它们管不到的部分——
 * ExtendedAE 的扩展压印器/充能器在工作台位上的并列（ExtendedAE 只带 EMI 插件）。
 * <p>
 * 分类 uid 必须用 AE2 的<b>配方类型</b> id（ae2:inscriber/charger/transform）：
 * 树数据的 typeUid 按原版 RECIPE_TYPE 映射（见 JeiBrowser.categoryIdOf），且
 * JEI {@code RecipeType.equals} 比较 uid+recipeClass——统一走 {@code createFromVanilla}
 * 才能与 AE2 JEI Integration 的分类值相等（催化剂才能跨插件挂到它的分类上）。
 * EMI 侧的分类 id 与此不同（transform 在 EMI 是 ae2:item_transformation）。
 */
@JeiPlugin
public class Ae2JeiBridgePlugin implements IModPlugin {

    private static final ResourceLocation PLUGIN_UID = ModIds.id("jei/ae2_bridge");

    /** 第三方 AE2↔JEI 桥的 modid（它在场时本桥让位，只补 ExtendedAE 并列机器） */
    private static final String AE2_JEI_INTEGRATION_MODID = "ae2jeiintegration";

    /** 插件 uid（见 PLUGIN_UID） */
    @Override
    public ResourceLocation getPluginUid() {
        return PLUGIN_UID;
    }

    /** 分类注册门槛：EMI（本模组走 EMI，JEI 面板被隐藏）与 AE2 JEI Integration 都不在场 */
    private static boolean shouldBridge() {
        return !ModList.get().isLoaded("emi")
                && !ModList.get().isLoaded(AE2_JEI_INTEGRATION_MODID);
    }

    /** 注册补桥的三类配方分类：仅 EMI 与 AE2 JEI Integration 都不在场时（shouldBridge 门控） */
    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        if (!shouldBridge()) {
            return;
        }
        IGuiHelper guiHelper = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(
                new InscriberCategory(guiHelper),
                new ChargerCategory(guiHelper),
                new TransformCategory(guiHelper));
        ModLog.LOGGER.info("AE2→JEI 桥接：已注册压印/充电/水晶转化分类（AE2 本体不带 JEI 集成）");
    }

    /**
     * 催化剂（工作台位）：本桥激活时补基础机器；无论谁提供分类，都把 ExtendedAE 的
     * 扩展压印器/充能器挂上——ExtendedAE 只带 EMI 插件，JEI 侧没人登记它们
     * （EMI 模式下它登记为 AE2 压印/充电类别的工作台位，机器行并列由此而来）。
     * 物品注册表探测代替模组加载检查：未装 ExtendedAE 时物品不存在自然跳过。
     */
    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        if (ModList.get().isLoaded("emi")) {
            return;   // EMI 模式：JEI 面板被隐藏，注册无意义
        }
        if (shouldBridge()) {
            registration.addRecipeCatalyst(item("ae2", "inscriber"), InscriberCategory.TYPE);
            registration.addRecipeCatalyst(item("ae2", "charger"), ChargerCategory.TYPE);
        }
        registerExtendedAeCatalysts(registration);
    }

    /** ExtendedAE 扩展机器 → AE2 压印/充电类别的工作台位（与 EMI 模式的并列行为对齐） */
    private static void registerExtendedAeCatalysts(IRecipeCatalystRegistration registration) {
        Item exInscriber = item("extendedae", "ex_inscriber");
        if (exInscriber != net.minecraft.world.item.Items.AIR) {
            registration.addRecipeCatalyst(exInscriber,
                    RecipeType.createFromVanilla(AERecipeTypes.INSCRIBER));
        }
        Item exCharger = item("extendedae", "ex_charger");
        if (exCharger != net.minecraft.world.item.Items.AIR) {
            registration.addRecipeCatalyst(exCharger,
                    RecipeType.createFromVanilla(AERecipeTypes.CHARGER));
        }
    }

    /**
     * 手动喂配方（JEI 19 对 Recipe 子类分类<b>不会</b>自动从配方管理器收集）。
     * 主菜单阶段客户端配方管理器尚未同步（Connection 为空）直接跳过——
     * 进世界后配方同步会触发 JEI 重新加载、再次回调本方法拿到数据。
     */
    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        if (!shouldBridge()) {
            return;
        }
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return;   // 主菜单阶段：等进世界后 JEI reload 再注册
        }
        var recipeManager = connection.getRecipeManager();
        var inscriber = recipeManager.getAllRecipesFor(AERecipeTypes.INSCRIBER);
        var charger = recipeManager.getAllRecipesFor(AERecipeTypes.CHARGER);
        var transform = recipeManager.getAllRecipesFor(AERecipeTypes.TRANSFORM);
        registration.addRecipes(InscriberCategory.TYPE, inscriber);
        registration.addRecipes(ChargerCategory.TYPE, charger);
        registration.addRecipes(TransformCategory.TYPE, transform);
        ModLog.LOGGER.info(
                "AE2→JEI 桥接配方注册：压印 {} / 充电 {} / 转化 {}", inscriber.size(), charger.size(), transform.size());
    }

    /** 按命名空间+路径取物品（缺失时返回 AIR，调用方按需跳过） */
    @Nullable
    private static Item item(String namespace, String path) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(namespace, path));
    }

    /** 压印分类：上/中/下三个输入槽（中键必填、上下可选，见 InscriberRecipe）+ 输出。
     * 槽位坐标镜像 AE2 自带 EMI 集成（EmiInscriberRecipe）的布局 */
    private static class InscriberCategory implements IRecipeCategory<RecipeHolder<InscriberRecipe>> {

        /** createFromVanilla：uid=配方类型 id、recipeClass=RecipeHolder，与 AE2 JEI Integration 同构 */
        static final RecipeType<RecipeHolder<InscriberRecipe>> TYPE =
                RecipeType.createFromVanilla(AERecipeTypes.INSCRIBER);

        private final IDrawable icon;

        InscriberCategory(IGuiHelper guiHelper) {
            this.icon = guiHelper.createDrawableItemLike(item("ae2", "inscriber"));
        }

        @Override
        public RecipeType<RecipeHolder<InscriberRecipe>> getRecipeType() {
            return TYPE;
        }

        @Override
        public Component getTitle() {
            return new ItemStack(item("ae2", "inscriber")).getHoverName();
        }

        @Override
        public int getWidth() {
            return 105;
        }

        @Override
        public int getHeight() {
            return 54;
        }

        @Override
        public IDrawable getIcon() {
            return this.icon;
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, RecipeHolder<InscriberRecipe> holder, IFocusGroup focuses) {
            InscriberRecipe recipe = holder.value();
            // 可选槽为空 Ingredient 时不画空槽（与 AE2 的 EMI 集成一致）
            if (!recipe.getTopOptional().isEmpty()) {
                builder.addSlot(RecipeIngredientRole.INPUT, 2, 2).addIngredients(recipe.getTopOptional());
            }
            builder.addSlot(RecipeIngredientRole.INPUT, 26, 18).addIngredients(recipe.getMiddleInput());
            if (!recipe.getBottomOptional().isEmpty()) {
                builder.addSlot(RecipeIngredientRole.INPUT, 2, 34).addIngredients(recipe.getBottomOptional());
            }
            builder.addSlot(RecipeIngredientRole.OUTPUT, 76, 19).addItemStack(recipe.getResultItem());
        }
    }

    /** 充电分类：单输入 → 单输出（镜像 AE2 的 EMI 集成布局，省略手摇曲柄装饰槽） */
    private static class ChargerCategory implements IRecipeCategory<RecipeHolder<ChargerRecipe>> {

        static final RecipeType<RecipeHolder<ChargerRecipe>> TYPE =
                RecipeType.createFromVanilla(AERecipeTypes.CHARGER);

        private final IDrawable icon;

        ChargerCategory(IGuiHelper guiHelper) {
            this.icon = guiHelper.createDrawableItemLike(item("ae2", "charger"));
        }

        @Override
        public RecipeType<RecipeHolder<ChargerRecipe>> getRecipeType() {
            return TYPE;
        }

        @Override
        public Component getTitle() {
            return new ItemStack(item("ae2", "charger")).getHoverName();
        }

        @Override
        public int getWidth() {
            return 64;
        }

        @Override
        public int getHeight() {
            return 36;
        }

        @Override
        public IDrawable getIcon() {
            return this.icon;
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, RecipeHolder<ChargerRecipe> holder, IFocusGroup focuses) {
            ChargerRecipe recipe = holder.value();
            builder.addSlot(RecipeIngredientRole.INPUT, 6, 9).addIngredients(recipe.getIngredient());
            builder.addSlot(RecipeIngredientRole.OUTPUT, 40, 9).addItemStack(recipe.getResultItem());
        }
    }

    /** 水晶转化分类（世界交互）：材料列 → 流体环境（水等）→ 产物。
     * 标题复用 AE2 自带的 REI/JEI 集成词条（中文"世界交互"）。 */
    private static class TransformCategory implements IRecipeCategory<RecipeHolder<TransformRecipe>> {

        static final RecipeType<RecipeHolder<TransformRecipe>> TYPE =
                RecipeType.createFromVanilla(AERecipeTypes.TRANSFORM);

        private final IDrawable icon;

        TransformCategory(IGuiHelper guiHelper) {
            // 图标与 AE2 的 EMI 集成一致：充能赛特斯石英水晶
            this.icon = guiHelper.createDrawableItemLike(item("ae2", "charged_certus_quartz_crystal"));
        }

        @Override
        public RecipeType<RecipeHolder<TransformRecipe>> getRecipeType() {
            return TYPE;
        }

        @Override
        public Component getTitle() {
            return Component.translatable("ae2.rei_jei_integration.transform_category");
        }

        @Override
        public int getWidth() {
            return 116;
        }

        @Override
        public int getHeight() {
            return 58;
        }

        @Override
        public IDrawable getIcon() {
            return this.icon;
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, RecipeHolder<TransformRecipe> holder, IFocusGroup focuses) {
            TransformRecipe recipe = holder.value();
            // 材料纵向排列（最多三行），超出换列
            int x = 2;
            int y = 2;
            for (Ingredient ingredient : recipe.getIngredients()) {
                if (ingredient.isEmpty()) {
                    continue;
                }
                builder.addSlot(RecipeIngredientRole.INPUT, x, y).addIngredients(ingredient);
                y += 18;
                if (y >= 56) {
                    y = 2;
                    x += 18;
                }
            }
            // 流体环境槽（收割时非物品自动跳过）。爆炸环境刻意不画 TNT 槽：
            // 会把 TNT 卷进收割材料、与服务端原版候选的 dedupeKey 不一致 → 机器行双份
            // （AE2 JEI Integration 的同款分类用 CATALYST 角色画 TNT，同样不进收割材料）
            if (recipe.circumstance.isFluid()) {
                var fluids = new java.util.ArrayList<FluidStack>();
                for (Fluid fluid : recipe.circumstance.getFluidsForRendering()) {
                    fluids.add(new FluidStack(fluid, 1000));
                }
                if (!fluids.isEmpty()) {
                    builder.addSlot(RecipeIngredientRole.INPUT, 62, 20)
                            .addIngredients(mezz.jei.api.neoforge.NeoForgeTypes.FLUID_STACK, fluids);
                }
            }
            builder.addSlot(RecipeIngredientRole.OUTPUT, 96, 20).addItemStack(recipe.getResultItem());
        }
    }
}

package io.github.madoka520.ae2intelligence.client.gui.browser;

import io.github.madoka520.ae2intelligence.crafting.ExternalRecipeDef;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;

/**
 * 空实现兜底：EMI/JEI 都未安装时使用（正常流程被模组构造器的前置检查拦住，
 * 这里只防检测异常等边角情况下的 NPE）。所有查询返回"不可用"，调用方各自走静态兜底。
 */
public class NoopBrowser implements RecipeBrowser {

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public List<ExternalRecipeDef> harvest(Set<Item> targets) {
        return List.of();
    }

    @Override
    @Nullable
    public MethodInfo byRecipe(ResourceLocation recipeId, String typeUid) {
        return null;
    }

    @Override
    @Nullable
    public ResourceLocation categoryIdOf(ResourceLocation recipeId, String typeUid) {
        return null;
    }

    @Override
    public List<ItemStack> workstationIcons(ResourceLocation categoryId) {
        return List.of();
    }
}

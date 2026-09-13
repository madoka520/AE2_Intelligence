package io.github.madoka520.ae2intelligence.crafting;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 样板类型推断（样板管理终端用）：处理样板只存输入/输出、不存配方 id——
 * 按"产物 + 输入物品集合"在原版配方索引里反查同构配方，命中即得配方类型
 * （压印/熔炼/合成…，即执行这条样板的机器类别）与配方 id。
 * <p>
 * 匹配忽略数量（配方索引提取的成分就是每成分一份的代表），同产物同输入集合
 * 有多个命中时<b>优先非合成类</b>（处理样板喂进工作台配方纯属物品集合巧合）。
 * 共享 {@link RecipeSource} 的静态索引缓存——全量索引只在首次/数据包重载时构建。
 */
public final class PatternTypeInference {

    /** 工具类只放静态成员，禁止实例化 */
    private PatternTypeInference() {
    }

    /** 推断结果：typeId = 配方类型 id（分组键/客户端查查看器分类），recipeId = 命中的配方 id（可空） */
    public record Match(String typeId, @Nullable String recipeId) {
    }

    /** 处理样板不存配方 id：按产物 + 输入物品集合在 RecipeSource 反查配方与类型（类型只进 tooltip） */
    @Nullable
    public static Match infer(Level level, Item output, Set<Item> inputItems) {
        if (level.getServer() == null) {
            return null;
        }
        var source = new RecipeSource(level.getRecipeManager(), level.registryAccess(), Map.of());
        Match fallback = null;
        for (var candidate : source.candidates(output)) {
            if (!inputSet(candidate.inputs()).equals(inputItems)) {
                continue;
            }
            var match = new Match(candidate.typeUid(), candidate.recipeId().toString());
            if (!"minecraft:crafting".equals(match.typeId())) {
                return match;
            }
            if (fallback == null) {
                fallback = match;
            }
        }
        return fallback;
    }

    /** 配方输入 → 物品集合（忽略数量；与样板输入提取同口径） */
    private static Set<Item> inputSet(java.util.List<ItemStack> inputs) {
        var set = new LinkedHashSet<Item>();
        for (ItemStack stack : inputs) {
            if (!stack.isEmpty()) {
                set.add(stack.getItem());
            }
        }
        return set;
    }
}

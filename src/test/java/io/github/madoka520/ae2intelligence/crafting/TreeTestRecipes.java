package io.github.madoka520.ae2intelligence.crafting;

import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SmeltingRecipe;

import java.util.ArrayList;
import java.util.List;

/**
 * 树解析测试的配方夹具：直接构造原版配方对象喂给 RecipeManager（不经数据包），
 * 每个测试拿到一个只含自己那几条配方的管理器——原版配方不在里面，树里出现什么全由测试说了算。
 * 测试跑在 FML 的 JUnit 启动器里（build.gradle 的 neoForge.unitTest），注册表已引导。
 */
final class TreeTestRecipes {

    static final RegistryAccess REGISTRIES = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);

    private TreeTestRecipes() {
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.parse(path);
    }

    /** 无序合成：output × count ← inputs（同一物品出现几次就是几个合成格） */
    static RecipeHolder<?> shapeless(String id, Item output, int count, Item... inputs) {
        var ingredients = NonNullList.<Ingredient>create();
        for (Item input : inputs) {
            ingredients.add(Ingredient.of(input));
        }
        return new RecipeHolder<>(id(id), new ShapelessRecipe("", CraftingBookCategory.MISC,
                new ItemStack(output, count), ingredients));
    }

    /** 烧炼：单输入的机器配方（配方类型 minecraft:smelting） */
    static RecipeHolder<?> smelting(String id, Item input, Item output) {
        return new RecipeHolder<>(id(id), new SmeltingRecipe("", CookingBookCategory.MISC,
                Ingredient.of(input), new ItemStack(output), 0.0F, 200));
    }

    static RecipeManager manager(RecipeHolder<?>... holders) {
        var manager = new RecipeManager(REGISTRIES);
        manager.replaceRecipes(List.of(holders));
        return manager;
    }

    static String key(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    static boolean is(RecipeNode node, Item item) {
        return !node.output.isEmpty() && node.output.getItem() == item;
    }

    /** 先序遍历的全部节点 */
    static List<RecipeNode> flatten(RecipeNode root) {
        var out = new ArrayList<RecipeNode>();
        walk(root, out);
        return out;
    }

    private static void walk(RecipeNode node, List<RecipeNode> out) {
        out.add(node);
        for (RecipeNode child : node.children) {
            walk(child, out);
        }
    }

    /** 先序里第一个该物品的节点 */
    static RecipeNode find(RecipeNode root, Item item) {
        for (RecipeNode node : flatten(root)) {
            if (is(node, item)) {
                return node;
            }
        }
        return null;
    }

    static long count(RecipeNode root, Item item) {
        return flatten(root).stream().filter(n -> is(n, item)).count();
    }

    /** 失败信息用：树的缩进文本（物品 id / 配方行标签 / fn 标记 / 子节点数） */
    static String dump(RecipeNode root) {
        var sb = new StringBuilder();
        render(root, 0, sb);
        return sb.toString();
    }

    private static void render(RecipeNode node, int indent, StringBuilder sb) {
        sb.append("  ".repeat(indent));
        if (!node.output.isEmpty()) {
            sb.append(key(node.output.getItem())).append(" x").append(node.amount);
        } else {
            sb.append('[').append(node.label.isEmpty() ? node.recipeId : node.label).append(']');
        }
        if (node.recipeId != null) {
            sb.append(" recipe=").append(node.recipeId);
        }
        if (!node.fn.isEmpty()) {
            sb.append(" fn=").append(node.fn);
        }
        if (node.truncated) {
            sb.append(" 截断");
        }
        if (node.cycle) {
            sb.append(" 环");
        }
        if (node.patternCollapsed) {
            sb.append(" 样板折叠");
        }
        sb.append(" groups=").append(node.branchGroups).append('\n');
        for (RecipeNode child : node.children) {
            render(child, indent + 1, sb);
        }
    }
}

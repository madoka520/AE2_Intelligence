package io.github.madoka520.ae2intelligence.crafting;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 倒空容器规则（S-59）在真物品上的判定：用原版物品验两条识别特征各自认得谁。
 * 判定表本身（各特征的组合）在 {@link CandidateFiltersTest}；这里验的是"探针"对真物品的结果。
 */
class CandidateFiltersItemsTest {

    private static Candidate candidate(Item output, int outputCount, Item... inputs) {
        var stacks = new ArrayList<ItemStack>();
        for (Item input : inputs) {
            stacks.add(new ItemStack(input));
        }
        return new Candidate(ResourceLocation.parse("test:candidate"), new ItemStack(output, outputCount),
                stacks, true, 0, "crafting", "", null, List.of(), "minecraft:crafting");
    }

    @Test
    void 装着东西的桶倒空得到桶_算倒空() {
        assertTrue(CandidateFilters.isEmptyingContainer(candidate(Items.BUCKET, 1, Items.WATER_BUCKET)));
        assertTrue(CandidateFilters.isEmptyingContainer(candidate(Items.BUCKET, 1, Items.MILK_BUCKET)));
        // 细雪桶不在内：原版没给它合成剩余物品，它也不是标准的 BucketItem（NeoForge 只给恰好是
        // BucketItem 的类挂流体容器能力），两条特征都不认得——Create 同样倒不了它
        assertFalse(CandidateFilters.isEmptyingContainer(candidate(Items.BUCKET, 1, Items.POWDER_SNOW_BUCKET)));
    }

    @Test
    void 容器倒空后还是自己_也算倒空() {
        // 空桶全新副本是流体容器：装水再放空，剩下的还是桶——储罐类"同一个物品装满/倒空"的同款形态
        assertTrue(CandidateFilters.isEmptyingContainer(candidate(Items.BUCKET, 1, Items.BUCKET)));
    }

    @Test
    void 同一个物品进同一个物品出_但不是流体容器_不算() {
        assertFalse(CandidateFilters.isEmptyingContainer(candidate(Items.DIAMOND, 1, Items.DIAMOND)));
    }

    @Test
    void 多于一个物品输入的配方不受影响() {
        assertFalse(CandidateFilters.isEmptyingContainer(
                candidate(Items.BUCKET, 1, Items.IRON_INGOT, Items.IRON_INGOT, Items.IRON_INGOT)));
    }

    @Test
    void 普通的单输入配方不受影响() {
        assertFalse(CandidateFilters.isEmptyingContainer(candidate(Items.IRON_INGOT, 1, Items.RAW_IRON)));
        assertFalse(CandidateFilters.isEmptyingContainer(candidate(Items.BUCKET, 1, Items.IRON_INGOT)));
    }
}

package io.github.madoka520.ae2intelligence;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测试环境探针：这些测试跑在 FML 的 JUnit 启动器里（build.gradle 的 neoForge.unitTest）——
 * 注册表已引导、被测模组连同必需依赖被当作模组加载。这个环境成立，树解析一类的核心逻辑
 * 才能有真正的自动化测试；哪天它红了，先修环境再看别的测试。
 */
class TestEnvironmentTest {

    @Test
    void 注册表已引导() {
        assertSame(Items.BUCKET, BuiltInRegistries.ITEM.get(ResourceLocation.parse("minecraft:bucket")));
        // 合成剩余物品 = 引擎自带的"容器用完后变成什么"，S-59 的结构特征靠它
        assertSame(Items.BUCKET, Items.WATER_BUCKET.getCraftingRemainingItem());
    }

    @Test
    void 被测模组与必需依赖已加载() {
        var mods = ModList.get();
        assertTrue(mods.isLoaded("ae2intelligence"), "被测模组没被加载");
        assertTrue(mods.isLoaded("ae2"), "AE2 没被加载");
    }
}

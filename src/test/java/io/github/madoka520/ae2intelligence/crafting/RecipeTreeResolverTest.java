package io.github.madoka520.ae2intelligence.crafting;

import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver.ExternalRecipe;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver.PatternState;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;
import io.github.madoka520.ae2intelligence.crafting.records.ResolverResult;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeManager;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.github.madoka520.ae2intelligence.crafting.TreeTestRecipes.count;
import static io.github.madoka520.ae2intelligence.crafting.TreeTestRecipes.dump;
import static io.github.madoka520.ae2intelligence.crafting.TreeTestRecipes.id;
import static io.github.madoka520.ae2intelligence.crafting.TreeTestRecipes.is;
import static io.github.madoka520.ae2intelligence.crafting.TreeTestRecipes.manager;
import static io.github.madoka520.ae2intelligence.crafting.TreeTestRecipes.shapeless;
import static io.github.madoka520.ae2intelligence.crafting.TreeTestRecipes.smelting;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 树解析引擎（{@link RecipeTreeResolver.resolveSubject} 策略链）的行为测试：
 * 喂几条手写的配方，断言树的形状。跑在 FML 的 JUnit 启动器里，用的是真注册表。
 * 策略次序见 TREE_SPEC §2.4c/§2.4d 与 S-42 / S-54 / S-58 / S-59。
 */
class RecipeTreeResolverTest {

    private static final Item A = Items.DIAMOND;
    private static final Item B = Items.IRON_INGOT;
    private static final Item C = Items.COAL;
    private static final Item D = Items.REDSTONE;
    private static final Item E = Items.STICK;

    /** 完整入口的测试包装：只暴露用得到的几组参数，其余取空 */
    private static ResolverResult resolve(RecipeManager recipes, Item target,
                                          Set<Item> truncations, Set<Item> blacklist,
                                          Set<String> machineBlacklist,
                                          Map<Item, ResourceLocation> selections,
                                          Map<Item, List<ExternalRecipe>> external,
                                          PatternState patterns, int autoDepth, Set<String> expansions) {
        return RecipeTreeResolver.resolve(recipes, TreeTestRecipes.REGISTRIES, TreeTestRecipes.key(target),
                truncations, Set.of(), blacklist, machineBlacklist, Set.of(), selections, Map.of(),
                external, Map.of(), patterns, autoDepth, expansions);
    }

    private static ResolverResult resolve(RecipeManager recipes, Item target) {
        return resolve(recipes, target, Set.of(), Set.of(), Set.of(), Map.of(), Map.of(),
                PatternState.EMPTY, RecipeTreeResolver.MAX_DEPTH, Set.of());
    }

    // ---------- 形状 ----------

    @Test
    void 链式展开_每层是_物品节点_配方行_材料() {
        // A ← 2×B，B ← C（C 是原料，没有配方）
        var recipes = manager(shapeless("test:a", A, 1, B, B), shapeless("test:b", B, 1, C));
        ResolverResult result = resolve(recipes, A);

        var root = result.root();
        assertTrue(is(root, A));
        assertEquals(id("test:a"), root.recipeId, "单配方物品直接携带配方 id");
        assertEquals(1, root.branchGroups);
        assertTrue(result.definitions().isEmpty());

        var rowA = root.children.get(0);
        assertTrue(rowA.output.isEmpty(), "配方行没有物品图标");
        assertEquals(id("test:a"), rowA.recipeId);
        assertEquals(List.of("test:a@minecraft:crafting@"), rowA.machines, "机器引用 = 配方id@类型uid@兜底图标");

        var b = rowA.children.get(0);
        assertTrue(is(b, B));
        assertEquals(2, b.amount, "数量 = 父配方用掉几个");
        assertEquals(id("test:a"), b.branchRecipe, "记录挂在父物品的哪条配方下");
        assertEquals(id("test:b"), b.recipeId);

        var c = b.children.get(0).children.get(0);
        assertTrue(is(c, C));
        assertNull(c.recipeId, "没有配方的原料是终端叶子");
        assertTrue(c.children.isEmpty());
        assertEquals("", c.fn);
        assertFalse(c.truncated);
        assertFalse(c.cycle);
    }

    @Test
    void 多配方物品是_hub_原版配方排最前() {
        var recipes = manager(shapeless("test:a_from_b", A, 1, B), shapeless("minecraft:a_from_d", A, 1, D));
        var root = resolve(recipes, A).root();

        assertNull(root.recipeId, "hub 不绑定配方");
        assertEquals(2, root.branchGroups, "配方组数随节点下发（书签竖条）");
        assertEquals(2, root.children.size());
        assertEquals(id("minecraft:a_from_d"), root.children.get(0).recipeId, "S-54：原版配方 2000 级排前");
        assertEquals(id("test:a_from_b"), root.children.get(1).recipeId);
    }

    // ---------- 选择 ----------

    @Test
    void 选择把_hub_收拢到指定配方() {
        var recipes = manager(shapeless("test:a_from_b", A, 1, B), shapeless("minecraft:a_from_d", A, 1, D));
        var root = resolve(recipes, A, Set.of(), Set.of(), Set.of(),
                Map.of(A, id("test:a_from_b")), Map.of(), PatternState.EMPTY,
                RecipeTreeResolver.MAX_DEPTH, Set.of()).root();

        assertEquals(id("test:a_from_b"), root.recipeId);
        assertEquals(1, root.children.size());
        assertEquals(2, root.branchGroups, "收拢后它仍是个多配方物品");
    }

    @Test
    void 选择指向不存在的配方时按未选择全展开() {
        var recipes = manager(shapeless("test:a_from_b", A, 1, B), shapeless("minecraft:a_from_d", A, 1, D));
        var root = resolve(recipes, A, Set.of(), Set.of(), Set.of(),
                Map.of(A, id("test:gone")), Map.of(), PatternState.EMPTY,
                RecipeTreeResolver.MAX_DEPTH, Set.of()).root();

        assertNull(root.recipeId);
        assertEquals(2, root.children.size(), "失配自愈：不收拢成空分支");
    }

    // ---------- 截断 / 环 / 折叠 ----------

    @Test
    void 截断的物品是不展开的叶子_子树整个不出现() {
        var recipes = manager(shapeless("test:a", A, 1, B), shapeless("test:b", B, 1, C));
        var root = resolve(recipes, A, Set.of(B), Set.of(), Set.of(), Map.of(), Map.of(),
                PatternState.EMPTY, RecipeTreeResolver.MAX_DEPTH, Set.of()).root();

        var b = root.children.get(0).children.get(0);
        assertTrue(is(b, B));
        assertTrue(b.truncated);
        assertTrue(b.children.isEmpty());
        assertEquals(0, count(root, C), "截断下面的东西不进树\n" + dump(root));
    }

    @Test
    void 祖先路径上重复的材料是环叶子_不再展开() {
        // A ← B，B ← A
        var recipes = manager(shapeless("test:a", A, 1, B), shapeless("test:b", B, 1, A));
        var root = resolve(recipes, A).root();

        assertEquals(2, count(root, A));
        assertFalse(root.cycle);
        var loop = root.children.get(0).children.get(0).children.get(0).children.get(0);
        assertTrue(is(loop, A));
        assertTrue(loop.cycle);
        assertTrue(loop.children.isEmpty(), "环叶子不继续展开\n" + dump(root));
    }

    @Test
    void 同一物品第二次出现是引用_它的定义独立成组() {
        // A ← B + C；B ← D；C ← D；D ← E。D 出现两次
        var recipes = manager(shapeless("test:a", A, 1, B, C), shapeless("test:b", B, 1, D),
                shapeless("test:c", C, 1, D), shapeless("test:d", D, 1, E));
        ResolverResult result = resolve(recipes, A);

        var refs = TreeTestRecipes.flatten(result.root()).stream().filter(n -> is(n, D)).toList();
        assertEquals(2, refs.size());
        assertTrue(refs.stream().allMatch(n -> "r".equals(n.fn)), "主树上它的全部出现都是引用\n" + dump(result.root()));
        assertTrue(refs.stream().allMatch(n -> n.children.isEmpty()));

        assertEquals(1, result.definitions().size());
        var definition = result.definitions().get(0);
        assertTrue(is(definition, D));
        assertEquals("d", definition.fn);
        assertEquals(id("test:d"), definition.recipeId);
        assertEquals(1, definition.children.size(), "定义框里保留它的配方行");
        assertEquals(0, count(result.root(), E), "共享的子树只在定义框里出现一次");
    }

    // ---------- 未加载（S-58） ----------

    @Test
    void 自动深度到线的物品落未加载节点_展开名单豁免() {
        // A ← B ← C ← D
        var recipes = manager(shapeless("test:a", A, 1, B), shapeless("test:b", B, 1, C),
                shapeless("test:c", C, 1, D));

        var lazy = resolve(recipes, A, Set.of(), Set.of(), Set.of(), Map.of(), Map.of(),
                PatternState.EMPTY, 2, Set.of()).root();
        var b = lazy.children.get(0).children.get(0);
        assertTrue(is(b, B));
        assertEquals("f", b.fn, "一层（深度 2）到线：B 没算\n" + dump(lazy));
        assertTrue(b.children.isEmpty());
        assertFalse(b.truncated);
        assertFalse(b.cycle);
        assertEquals(1, lazy.children.size());

        var expanded = resolve(recipes, A, Set.of(), Set.of(), Set.of(), Map.of(), Map.of(),
                PatternState.EMPTY, 2, Set.of(TreeTestRecipes.key(B))).root();
        var b2 = expanded.children.get(0).children.get(0);
        assertEquals("", b2.fn, "名单里的键豁免深度到线");
        assertEquals(id("test:b"), b2.recipeId);
        var c2 = b2.children.get(0).children.get(0);
        assertEquals("f", c2.fn, "它下面的子节点各自照常判定\n" + dump(expanded));

        var full = resolve(recipes, A).root();
        assertEquals(0, TreeTestRecipes.flatten(full).stream().filter(n -> "f".equals(n.fn)).count(),
                "默认入口不自动折叠");
    }

    @Test
    void 没有配方的叶子优先于未加载() {
        // A ← B（B 是原料）；自动深度 1 层正好到 B
        var recipes = manager(shapeless("test:a", A, 1, B));
        var root = resolve(recipes, A, Set.of(), Set.of(), Set.of(), Map.of(), Map.of(),
                PatternState.EMPTY, 2, Set.of()).root();

        var b = root.children.get(0).children.get(0);
        assertEquals("", b.fn, "未加载只表示'其实有配方只是没算'——真没配方照常是无配方叶子\n" + dump(root));
        assertNull(b.recipeId);
    }

    // ---------- 候选（S-59 / §8 两条排除线 / S-54） ----------

    @Test
    void 倒空容器的配方不作为获得容器的途径() {
        // 桶的三条来源：倒空牛奶桶、倒空水桶、三个铁锭合成
        var withCrafting = manager(shapeless("test:bucket_from_milk", Items.BUCKET, 1, Items.MILK_BUCKET),
                shapeless("test:bucket_from_water", Items.BUCKET, 1, Items.WATER_BUCKET),
                shapeless("minecraft:bucket", Items.BUCKET, 1, Items.IRON_INGOT, Items.IRON_INGOT, Items.IRON_INGOT));
        var root = resolve(withCrafting, Items.BUCKET).root();
        assertEquals(id("minecraft:bucket"), root.recipeId, "只剩真正做桶的那条\n" + dump(root));
        assertEquals(1, root.branchGroups);

        // 把合成配方拿掉：桶没有来源——绝不能退回去用"倒空某个桶"当来源
        var onlyEmptying = manager(shapeless("test:bucket_from_milk", Items.BUCKET, 1, Items.MILK_BUCKET),
                shapeless("test:bucket_from_water", Items.BUCKET, 1, Items.WATER_BUCKET));
        var leaf = resolve(onlyEmptying, Items.BUCKET).root();
        assertTrue(leaf.children.isEmpty(), dump(leaf));
    }

    @Test
    void 外部配方只补缺口_同源副本与合成行的外部条目剔除_跨模组机器并入同组() {
        Item ingot = Items.IRON_INGOT;
        Item raw = Items.RAW_IRON;
        var smelt = smelting("minecraft:iron_from_smelting", raw, ingot);
        var craft = shapeless("test:iron_from_nuggets", ingot, 1, Items.IRON_NUGGET, Items.IRON_NUGGET, Items.IRON_NUGGET);
        var sameSource = external(ingot, "minecraft:smelting", raw);      // 与烧炼配方同源 → 剔除
        var otherMachine = external(ingot, "test:crushing", raw);         // 另一台机器 → 保留，并入烧炼那一组
        var craftingTwin = external(ingot, "test:press", Items.IRON_NUGGET, Items.IRON_NUGGET, Items.IRON_NUGGET); // 与工作台配方同材料 → 剔除（S-45）
        var external = Map.of(ingot, List.of(sameSource, otherMachine, craftingTwin));

        var recipes = manager(smelt, craft);
        assertEquals(2, RecipeSource.groupCount(recipes, TreeTestRecipes.REGISTRIES, external, ingot),
                "烧炼组（烧炼 + 粉碎机）+ 工作台组");

        var root = resolve(recipes, ingot, Set.of(), Set.of(), Set.of(), Map.of(), external,
                PatternState.EMPTY, RecipeTreeResolver.MAX_DEPTH, Set.of()).root();
        assertEquals(2, root.children.size(), dump(root));
        var smeltGroup = root.children.get(0);
        assertEquals(2, smeltGroup.machines.size(), "同材料的两台机器并列在同一行");
        assertTrue(smeltGroup.machines.get(0).startsWith("minecraft:iron_from_smelting@"));
        assertTrue(smeltGroup.machines.get(1).startsWith("ae2intelligence:jei/"), "外部配方的合成 id 前缀");
        var craftRow = root.children.get(1);
        assertEquals(1, craftRow.machines.size(), "合成行恒唯一工作台");
        assertTrue(craftRow.machines.get(0).startsWith("test:iron_from_nuggets@"));
    }

    private static ExternalRecipe external(Item output, String category, Item... inputs) {
        var stacks = new java.util.ArrayList<net.minecraft.world.item.ItemStack>();
        for (Item input : inputs) {
            stacks.add(new net.minecraft.world.item.ItemStack(input));
        }
        return new ExternalRecipe(TreeTestRecipes.key(output), 1, stacks, category, List.of(), List.of());
    }

    // ---------- 黑名单 / 样板 ----------

    @Test
    void 含被拉黑材料的配方整条不进树() {
        var recipes = manager(shapeless("test:a", A, 1, B), shapeless("test:b", B, 1, C));
        var root = resolve(recipes, A, Set.of(), Set.of(B), Set.of(), Map.of(), Map.of(),
                PatternState.EMPTY, RecipeTreeResolver.MAX_DEPTH, Set.of()).root();

        assertEquals(0, count(root, B), dump(root));
        assertEquals(0, count(root, C));
        assertTrue(root.children.isEmpty(), "A 唯一的配方用了被拉黑的 B，A 自己成了没有来源的叶子");
    }

    @Test
    void 机器黑名单按配方_id_剔除候选() {
        var recipes = manager(shapeless("test:a_from_b", A, 1, B), shapeless("test:a_from_d", A, 1, D));
        var root = resolve(recipes, A, Set.of(), Set.of(), Set.of(id("test:a_from_b").toString()),
                Map.of(), Map.of(), PatternState.EMPTY, RecipeTreeResolver.MAX_DEPTH, Set.of()).root();

        assertEquals(id("test:a_from_d"), root.recipeId, "被拉黑的那台消失后只剩一条，不再是 hub\n" + dump(root));
        assertEquals(0, count(root, B));
    }

    @Test
    void 网络样板覆盖的物品默认折叠_手动展开后照常展开且带覆盖标记() {
        var recipes = manager(shapeless("test:a", A, 1, B), shapeless("test:b", B, 1, C));

        var collapsed = resolve(recipes, A, Set.of(), Set.of(), Set.of(), Map.of(), Map.of(),
                new PatternState(Set.of(B), Set.of()), RecipeTreeResolver.MAX_DEPTH, Set.of()).root();
        var b = collapsed.children.get(0).children.get(0);
        assertTrue(b.patternCollapsed, "有样板覆盖且未手动展开 → 绿色折叠节点\n" + dump(collapsed));
        assertTrue(b.children.isEmpty());
        assertEquals(0, count(collapsed, C));

        var expanded = resolve(recipes, A, Set.of(), Set.of(), Set.of(), Map.of(), Map.of(),
                new PatternState(Set.of(B), Set.of(B)), RecipeTreeResolver.MAX_DEPTH, Set.of()).root();
        var b2 = expanded.children.get(0).children.get(0);
        assertFalse(b2.patternCollapsed);
        assertTrue(b2.patternCovered, "展开后仍带'已有样板'标记");
        assertEquals(1, count(expanded, C));
    }

    // ---------- 材料（流体 / 化学品）主体 ----------

    @Test
    void 流体作顶级目标_没有材料配方是终端叶子_有则长出机器行() {
        var recipes = manager(shapeless("test:unused", A, 1, E));

        var bare = RecipeTreeResolver.resolve(recipes, TreeTestRecipes.REGISTRIES, "fluid:minecraft:water",
                Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Map.of(), Map.of(), Map.of(), Map.of(),
                PatternState.EMPTY, RecipeTreeResolver.MAX_DEPTH, Set.of()).root();
        assertEquals("minecraft:water", bare.label);
        assertEquals("fluid", bare.material.kind());
        assertTrue(bare.children.isEmpty(), "收割还没到 → 终端叶子");

        var melt = new MaterialRecipeDef("fluid", "minecraft:water", 1000,
                List.of(new net.minecraft.world.item.ItemStack(Items.ICE)), "test:melting", List.of(), List.of());
        var materialRecipes = Map.of("fluid", Map.of("minecraft:water", List.of(melt)));
        var grown = RecipeTreeResolver.resolve(recipes, TreeTestRecipes.REGISTRIES, "fluid:minecraft:water",
                Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Map.of(), Map.of(), Map.of(), materialRecipes,
                PatternState.EMPTY, RecipeTreeResolver.MAX_DEPTH, Set.of()).root();

        assertEquals(1, grown.children.size(), dump(grown));
        var row = grown.children.get(0);
        assertEquals(1, row.machines.size());
        assertTrue(row.machines.get(0).endsWith("@test:melting@minecraft:dispenser"));
        var ice = row.children.get(0);
        assertTrue(is(ice, Items.ICE), "机器行的物品材料进统一引擎");
        assertTrue(ice.children.isEmpty());
    }
}

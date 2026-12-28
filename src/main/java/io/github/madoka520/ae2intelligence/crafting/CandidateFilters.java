package io.github.madoka520.ae2intelligence.crafting;

import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;

import static io.github.madoka520.ae2intelligence.crafting.RecipeSource.EXTERNAL_NAMESPACE;
import static io.github.madoka520.ae2intelligence.crafting.RecipeSource.dedupeKey;

/**
 * 候选剔除 / 去重规则的唯一入口（顺序即规范，TREE_SPEC §2.4c）。{@link RecipeSource#candidates} 只管收集
 * （原版索引 + 收割条目），收集完一律交给这里。三步顺序不能换：
 * ① 倒空容器自指（S-59）——必须先于空候选过滤：倒空配方的材料（装着流体的桶）提得出来，
 *   留到后面会冒充"真材料"撑起 hasReal；
 * ② 空候选过滤——"有材料"按物品 / 流体 / 化学品三类一起判；
 * ③ 外部同源去重——必须最后：它拿幸存下来的原版候选的键去比对。
 * 加一条规则 = 在 {@link #apply} 里加一步（各自一个小方法 + 规范条目），不要写回 candidates() 里内联。
 */
final class CandidateFilters {

    private CandidateFilters() {
    }

    /** 收集完的原始候选 → 剔除/去重后的候选（原地修改并返回同一个列表） */
    static List<Candidate> apply(List<Candidate> raw) {
        raw.removeIf(CandidateFilters::isEmptyingContainer);   // 1. 倒空容器自指（S-59）
        dropEmptyCandidates(raw);                              // 2. 空候选过滤
        dropExternalDuplicates(raw);                           // 3. 外部同源去重
        return raw;
    }

    /**
     * 倒空容器自指配方（S-59）：唯一的物品输入是个容器，产物就是它倒空后的样子——这不是获得该容器的方式
     * （先有它才谈得上倒空），不进树。典型来源是 Create 物品排液器给每种装了流体的桶 / 储罐运行时生成的机器配方。
     * 识别特征必须通用，不按模组名 / 分类名写死：
     * ① 能力特征：输入带流体容器能力，倒空后 getContainer() 得到的容器就是产物（与 Create 的 GenericItemEmptying
     *   同一调用序列，凡是它能倒空的这里都认得）；
     * ② 结构特征：产物 = 输入的合成剩余物（经验瓶 → 玻璃瓶这类不是流体容器、但有标准"空瓶"定义的），或产物 = 输入本身
     *   （储罐装没装流体都是同一个物品，收割条目分不出空满）。
     * "产物 = 输入本身"必须同时满足输入是流体容器且不增产（产物数 ≤ 输入数）——否则清空过滤器这类"同物品进同物品出"的
     * 工具配方和"1 进 2 出"的增殖配方会被误杀。已知不覆盖药水（既无流体能力也无合成剩余物）。
     * 流体方向（水桶 → 水）是材料配方，走材料索引，不受影响。
     */
    static boolean isEmptyingContainer(Candidate candidate) {
        if (candidate.inputs().size() != 1) {
            return false;
        }
        ItemStack input = candidate.inputs().get(0);
        Item inputItem = input.getItem();
        Item outputItem = candidate.output().getItem();
        Item drained = probe(inputItem).drained();
        return isEmptyingContainer(inputItem == outputItem, drained != null, input.getCount(),
                candidate.output().getCount(),
                input.getItem().getCraftingRemainingItem() == outputItem, drained == outputItem);
    }

    /** {@link #isEmptyingContainer(Candidate)} 的纯判定（单测入口，不碰注册表） */
    static boolean isEmptyingContainer(boolean sameItem, boolean fluidContainer, int inputCount,
                                       int outputCount, boolean remainderIsOutput,
                                       boolean drainedIsOutput) {
        if (sameItem) {
            return fluidContainer && outputCount <= inputCount;
        }
        return remainderIsOutput || drainedIsOutput;
    }

    /** 倒空探针结果：倒空后剩下的容器物品（不是流体容器为 null） */
    private record EmptyProbe(Item drained) {
        private static final EmptyProbe NONE = new EmptyProbe(null);
    }

    /** 倒空探针缓存（按物品；物品行为不随数据包重载变化，常驻即可） */
    private static final ConcurrentMap<Item, EmptyProbe> PROBES = new ConcurrentHashMap<>();

    /**
     * 倒空探针：取物品的全新副本，经流体容器能力先装满水再放空，取剩下的容器（全新副本可能是空的，所以先装）。
     * 没有流体容器能力 / 能力实现抛异常 → NONE（按"不是容器"处理，不连累整棵树）。
     */
    private static EmptyProbe probe(Item item) {
        return PROBES.computeIfAbsent(item, key -> {
            ItemStack stack = new ItemStack(key, 1);
            try {
                IFluidHandlerItem handler = FluidUtil.getFluidHandler(stack).orElse(null);
                if (handler == null) {
                    return EmptyProbe.NONE;
                }
                handler.fill(new FluidStack(Fluids.WATER, FluidType.BUCKET_VOLUME),
                        IFluidHandler.FluidAction.EXECUTE);
                handler.drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);
                return new EmptyProbe(handler.getContainer().getItem());
            } catch (RuntimeException e) {
                return EmptyProbe.NONE;
            }
        });
    }

    private static void dropEmptyCandidates(List<Candidate> candidates) {
        // 只要存在提得出材料的候选（物品 / 流体 / 化学品任一），就丢弃全空的条目（getIngredients 为空的不规范配方，
        // 留着只会成为树上的死分支）。"有材料"必须三类一起判：化学结晶器这类配方只有化学品输入——只看物品，
        // 原版空候选会挤掉带浆液信息的外部候选。
        boolean hasReal = candidates.stream().anyMatch(c -> !c.inputs().isEmpty()
                || c.fluid() != null || !c.materials().isEmpty());
        if (hasReal) {
            candidates.removeIf(c -> c.inputs().isEmpty() && c.materials().isEmpty());
        }
    }

    private static void dropExternalDuplicates(List<Candidate> candidates) {
        // 外部配方只补缺口，两条排除线：
        // ① 同源副本：与原版候选同 dedupeKey 且分类 id == 原版配方类型 id（真配方的 typeUid 装配方类型 id、收割条目装
        //    查看器分类 id）的收割条目剔除——否则同一条配方会在机器行出现两个入口。只比材料 + 产物会误杀跨模组真机器：
        //    材料产物雷同的配方（Mek 富集仓与 AE2 压印器）撞键但分类对不上，那是另一台机器，必须保留并入同材料分组。
        // ② 合成配方行恒唯一机器（S-45）：存在同键的真实合成候选时，该键的一切外部条目剔除——否则工作台行会多出机器。
        // 仅合成行如此，机器配方行的跨模组机器照常保留。
        var realKeyTypes = new HashSet<String>();
        var craftingKeys = new HashSet<String>();
        for (Candidate c : candidates) {
            if (!c.inputs().isEmpty() && !EXTERNAL_NAMESPACE.equals(c.recipeId().getNamespace())) {
                if (!c.typeUid().isEmpty()) {
                    realKeyTypes.add(dedupeKey(c) + "@" + c.typeUid());
                }
                if (c.crafting()) {
                    craftingKeys.add(dedupeKey(c));
                }
            }
        }
        if (!realKeyTypes.isEmpty() || !craftingKeys.isEmpty()) {
            candidates.removeIf(c -> {
                if (!EXTERNAL_NAMESPACE.equals(c.recipeId().getNamespace())) {
                    return false;
                }
                if (craftingKeys.contains(dedupeKey(c))) {
                    return true;   // 合成配方行：外部机器条目不进（S-45）
                }
                return !c.typeUid().isEmpty()
                        && realKeyTypes.contains(dedupeKey(c) + "@" + c.typeUid());
            });
        }
    }
}

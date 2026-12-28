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
 * 候选<b>剔除 / 去重</b>规则的唯一入口（顺序即规范）。{@link RecipeSource#candidates} 只管收集
 * （原版索引 + 收割条目 → 原始候选），收集完一律交给这里。三步顺序 MUST 不变：
 * <ol>
 *   <li>倒空容器自指（逐条，§2.4c / S-59）——先于第 2 步：倒空配方的材料（装着流体的桶）提得出来，
 *       留到后面会冒充"真材料"撑起 hasReal；</li>
 *   <li>空候选过滤（整表，§8 hasReal 三类材料一起判）；</li>
 *   <li>外部配方同源去重（整表，§8 两条排除线）——必须最后：它拿幸存的原版候选的键去比对。</li>
 * </ol>
 * <b>加一条规则 = 在 {@link #apply} 里加一步</b>（各自一个小方法 + 规范条目），NEVER 回
 * candidates() 里内联。本类由 candidates() 内联的两段规则原样抽出（行为零变更）——
 * 2026-12-28 小圆："我担心这样不断打补丁会不会有架构混乱的问题"，此前两段规则挤在一条
 * 近百行的方法里，先后顺序只靠注释交代。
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

    // ---------- 1. 倒空容器自指（§2.4c，S-59） ----------

    /**
     * 倒空容器自指配方（2026-12-28 用户实锤"有大量桶的配方是把各种桶装液体取出液体获取的桶
     * … mek 的罐子同理"，定稿"①②都要"）：唯一的物品输入是个容器，产物就是它倒空后的样子——
     * 这不是获得该容器的方式（先有它才谈得上倒空），不进树。典型来源 = Create 物品排液器
     * 给每种装了流体的桶 / 储罐运行时生成的机器配方（收割分类 create:draining，用户实例 776 条；
     * 不是数据包文件，没有可按的配方 id）。
     * <p>
     * <b>识别特征必须是通用的，NEVER 按模组名 / 分类名写死</b>（用户："我要求通用的"）：
     * <ul>
     *   <li>① 能力特征：输入带流体容器能力 → 倒空后 {@code getContainer()} 得到的容器 == 产物。
     *       与 Create 自家 {@code GenericItemEmptying} 同一调用序列（取 FluidHandler.ITEM 能力 →
     *       drain → getContainer），凡是它能倒空的本规则必然认得，与模组无关；</li>
     *   <li>② 结构特征：产物 = 输入的合成剩余物（经验瓶 → 玻璃瓶这类不是流体容器、但有标准
     *       "空瓶"定义的），或产物 = 输入本身（储罐这类装没装流体都是同一个物品——收割条目只按
     *       物品记，无法区分空满）。</li>
     * </ul>
     * "产物 = 输入本身"MUST 同时满足：输入是流体容器、且不增产（产物数 ≤ 输入数）——否则清空
     * 过滤器 / 模式切换这类"同物品进同物品出"的工具配方与"1 进 2 出"的增殖配方会被误杀。
     * 已知不覆盖：药水（Create 走自家的药水处理，既无流体能力也无合成剩余物）。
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
     * 倒空探针：取物品的全新副本，经流体容器能力先装满水再放空，取剩下的容器。
     * 全新副本可能是空的（储罐），所以先装；已装满的（水桶）装不进也无妨。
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

    // ---------- 2. 空候选过滤（§8） ----------

    private static void dropEmptyCandidates(List<Candidate> candidates) {
        // 只要存在提得出材料的候选（物品/流体/化学品任一），就丢弃全空的条目
        // （不规范实现的模组配方 getIngredients 为空，留着只会成为树上的死分支）。
        // 注意"有材料"必须三类一起判：化学结晶器这类配方只有浆液（化学品）输入、
        // 一个物品都没有——只看物品会让原版空候选挤掉带浆液信息的外部候选
        // （铀晶体树丢失纯净铀浆液、样板填不进浆液的根因）
        boolean hasReal = candidates.stream().anyMatch(c -> !c.inputs().isEmpty()
                || c.fluid() != null || !c.materials().isEmpty());
        if (hasReal) {
            candidates.removeIf(c -> c.inputs().isEmpty() && c.materials().isEmpty());
        }
    }

    // ---------- 3. 外部配方同源去重（§8） ----------

    private static void dropExternalDuplicates(List<Candidate> candidates) {
        // 外部配方只补缺口，两条排除线：
        // ①同源副本：与原版候选同 dedupeKey 且分类 id == 原版配方类型 id（真配方的
        //   typeUid 装配方类型 id、收割条目装查看器分类 id，同一条配方两处登记的 id
        //   相同）的收割条目剔除——否则同一条配方会在机器行出现两个入口（真配方 id +
        //   收割合成 id，如 AE2 压印器配方被 EMI 收割后与原版索引并列）。
        //   **只比材料+产物的一刀切版本会误杀跨模组真机器**（2026-10-18 用户实锤
        //   "福鲁伊克斯石英磨粉只检测到 AE 系机器"）：磨粉场景全模组圈材料产物高度
        //   雷同，Mek 富集仓（mekanism:enriching）与 AE2 压印器（ae2:inscriber）撞键
        //   但分类对不上——那是另一台机器，必须保留并入同材料分组（methodNode 机器
        //   并列，熔炼+高炉同款机制）。
        // ②合成配方行恒唯一机器（S-45）：存在同键的真实**合成**候选时，该键的一切
        //   外部条目剔除——工作台人人都有，材料相同的机器版配方（扩展装配器等）并进
        //   合成行只会造成"工作台类型却多台机器"（2026-10-18 用户重申 S-45；
        //   同源判定收紧后这些条目从一刀切挡板里漏了进来，此线补上）。仅合成行如此：
        //   机器配方行的跨模组机器照常保留（①线的产出）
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

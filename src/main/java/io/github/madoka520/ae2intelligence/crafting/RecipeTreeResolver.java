package io.github.madoka520.ae2intelligence.crafting;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeManager;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import io.github.madoka520.ae2intelligence.core.ModLog;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;

/**
 * 合成树引擎：多配方展开 + 可选的配方手动指定。
 * <p>
 * 统一遍历引擎：节点不论键空间（物品 / 材料 = 流体与化学品）都走同一条解析路径 {@link #resolveSubject}——
 * 各套策略（截断 / 环 / 配方选择 / 函数折叠 / 预算与自动深度）各只实现一份，只消费统一节点键；键空间差异
 * （叶子与节点形态、候选来源、分支发射）收敛在 {@link Subject}（主体适配器）与 {@link Branch}（分支适配器）
 * 两个注入点。新增键空间 = 各加一个 Subject / Branch 实现，引擎与策略零改动。
 * <p>
 * 物品有多条可用配方时，每条配方各成一条分支同时出现在树上（子节点携带 branchRecipe 标记其所属分支）。
 * 带节点 / 行预算与自动深度防止组合爆炸——到线的节点落成未加载节点（TREE_SPEC S-58：先不算，左键再加载；
 * 所有配方都必须能显示，不能因为超预算就不显示）。
 * <p>
 * {@code selections} 指定了某节点的配方时，该节点只按指定配方展开（单分支）。
 */
public final class RecipeTreeResolver {

    /** 整棵树的节点预算 */
    private static final int NODE_BUDGET = 2000;
    /**
     * 整棵树的行预算（TREE_SPEC S-57）：序列化出去的每个节点（主体 / 机器行 / 各类叶子）各计一行，
     * 与客户端保险丝 SmartTreeScreen.MAX_TREE_ROWS=10000 同口径，余量留给预算耗尽瞬间的少量溢出。
     * 节点预算不数物品的机器行——配方密集的整合包里一个常见物品底下几十上百条机器配方全部照发，
     * 2000 个节点能摊成 12000+ 行，超过客户端上限后整棵被拒、之后每次交互都重发同样超限的树。
     * 预算耗尽不是"这些配方没有了"：到线的节点落成未加载节点（S-58，fn="f"，可点开继续加载），
     * NEVER 落成与"无配方"无法区分的普通叶子。
     */
    private static final int ROW_BUDGET = 9000;
    /** 递归深度硬上限（也是"依次截断"的满展开值）。会话展开名单里的键不受它约束（S-58） */
    public static final int MAX_DEPTH = 16;

    /**
     * 外部配方（客户端经查看器 EMI / JEI 收割的任意模组机器配方）。category = 查看器分类 uid（客户端查机器名 / 图标用）；
     * fluidInputs 每条 "流体id 毫桶数"（AE2 一等流体材料，树上挂流体叶子，处理样板可直接编码）；
     * chemicalInputs 每条 "键 数量"（键 = EMI 注册 id / JEI 显示名，树上挂化学品叶子作诚实标注，AE2 样板无法编码）
     */
    public record ExternalRecipe(String outputItemId, int outputCount, List<ItemStack> inputs, String category,
                                 List<String> fluidInputs, List<String> chemicalInputs) {
    }

    // ---------- 节点工厂：各创建场景的自描述入口（代替十二个参数的裸构造器） ----------
    // 工厂同时是行预算的计数点（S-57）：节点只在这里创建，每个节点 = 协议里的一行，
    // 所以"创建过几个节点"就是"序列化出去几行"（函数折叠收尾换上的引用节点同样经工厂）。

    /** 展开节点：配方已确定（单组或 hub），无截断/环/黑名单标记 */
    private RecipeNode node(ItemStack output, @Nullable ResourceLocation recipeId, ResourceLocation branchRecipe,
                            int amount, boolean processing, boolean patternCovered) {
        this.rowCount++;
        return new RecipeNode(output, recipeId, branchRecipe, amount, processing, false, false, false,
                patternCovered, false, "", "");
    }

    /** 配方/方式节点（带机器列表）或伪材料叶子（「水」）：按文字标签渲染 */
    private RecipeNode labelled(ItemStack icon, @Nullable ResourceLocation recipeId, ResourceLocation branchRecipe,
                                String label, String inputsSummary) {
        this.rowCount++;
        return new RecipeNode(icon, recipeId, branchRecipe, 1, false, false, false, false,
                false, false, label, inputsSummary);
    }

    // 分支分页（S-52）在客户端做（TreeEntries 行级过滤 + 本地合成展开节点）；服务端只管预算防爆、全量发送

    /** 截断的非物品材料叶子（金色，label=键 门控展示层；material 字段由调用方补上） */
    private RecipeNode truncatedMaterial(String key) {
        this.rowCount++;
        return new RecipeNode(ItemStack.EMPTY, null, null, 1, false, true, false, false,
                false, false, key, "");
    }

    /** 网络已有样板而折叠的绿色节点（不展开子树） */
    private RecipeNode collapsed(ItemStack stack, ResourceLocation branchRecipe, int amount) {
        this.rowCount++;
        return new RecipeNode(stack, null, branchRecipe, amount, false, false, false, false,
                true, true, "", "");
    }

    /** 终止叶子：截断 / 环 / 黑名单 / 无配方原料 / 未加载（fn="f" 由引擎补，S-58） */
    private RecipeNode leaf(ItemStack stack, ResourceLocation branchRecipe, int amount,
                            boolean truncated, boolean cycle, boolean blacklisted) {
        this.rowCount++;
        return new RecipeNode(stack, null, branchRecipe, amount, false, truncated, cycle, blacklisted,
                false, false, "", "");
    }

    /** 物品 → 统一节点键（注册 id 字符串）。与材料自描述键形态互斥（物品恒单冒号、
     *  材料 ≥2 冒号，见 {@link MaterialSpec#isMaterialKey}），合并进同一张策略表不会互撞 */
    private static String itemKey(Item item) {
        return item.builtInRegistryHolder().key().location().toString();
    }

    /**
     * 一次解析内不变的用户决策与递归状态。全部策略表在入口一次性转成统一节点键（物品 = 注册 id，恒单冒号；
     * 材料 = 自描述键，至少两个冒号——形态互斥不撞），每套策略只写一份、按键查一张表。
     * 配方数据本身不在其中——{@link RecipeSource} 已在解析器构造时捕获。
     */
    private static final class Params {
        /** 截断键（物品 id + 材料自描述键合并——本就是同一记忆集合的两个入口视图） */
        final Set<String> truncations;
        /** 物品黑名单（物品 id 形态；部件 + 全局配置合并后的生效集合） */
        final Set<String> blacklist;
        /** 机器黑名单（机器键 = 配方 id 或工作台位物品 id，TREE_SPEC S-20）：命中的候选不进树 */
        final Set<String> machineBlacklist;
        /** 模组屏蔽（命名空间集合：输入或产物属屏蔽模组的候选直接剔除） */
        final Set<String> bannedMods;
        /** 配方选择（统一键 → 选中配方；命中收拢到该分支，失配自愈全展开） */
        final Map<String, ResourceLocation> selections;
        /** 递归路径上的节点键（环检测；进入时加入、离开时移除） */
        final LinkedHashSet<String> visiting = new LinkedHashSet<>();

        Params(Set<Item> itemTruncations, Set<String> materialTruncations,
               Set<Item> blacklist, Set<String> machineBlacklist, Set<String> bannedMods,
               Map<Item, ResourceLocation> itemSelections,
               Map<String, ResourceLocation> materialSelections) {
            var trunc = new LinkedHashSet<String>(materialTruncations);
            for (Item item : itemTruncations) {
                trunc.add(itemKey(item));
            }
            this.truncations = trunc;
            var bannedItems = new LinkedHashSet<String>(blacklist.size());
            for (Item item : blacklist) {
                bannedItems.add(itemKey(item));
            }
            this.blacklist = bannedItems;
            this.machineBlacklist = machineBlacklist;
            this.bannedMods = bannedMods;
            var selections = new LinkedHashMap<String, ResourceLocation>(materialSelections);
            for (var entry : itemSelections.entrySet()) {
                selections.put(itemKey(entry.getKey()), entry.getValue());
            }
            this.selections = selections;
        }
    }

    private int nodeCount = 0;
    /** 行预算计数（S-57）：本棵树经节点工厂创建过的节点数 = 序列化行数，见 {@link #ROW_BUDGET} */
    private int rowCount = 0;
    /** 自动深度（TREE_SPEC S-58）：深度到线的节点不展开、落成未加载节点——"打开终端时先看这么多"，不是上限
     *  （会话展开名单里的键豁免）。取值见 {@link #autoDepthOf}；{@link #MAX_DEPTH} = 不自动折叠（指令打印树用） */
    private int autoDepth = MAX_DEPTH;
    /** 会话展开名单（S-58）：用户左键加载过的节点键（统一键空间），到线也照常展开 */
    private final Set<String> expansions = new HashSet<>();
    /**
     * 函数折叠（S-42）：本棵树已完整展开过的节点键（第二次及以后的出现 → 引用节点）、出现过引用的键（收尾回填
     * 定义框标记）、键 → 定义节点（回填用）。两张登记顺序表是它的撤销点：节点发射中途预算耗尽要整体降级为
     * 未加载节点时，它发射期间登记过的首展 / 引用一并撤销（见 {@link #rollbackFolding}）——否则被丢弃的子树里的键
     * 会让之后同键的出现落成"指向不存在定义"的引用节点
     */
    private final Set<String> expandedKeys = new HashSet<>();
    private final Set<String> refKeys = new HashSet<>();
    private final Map<String, RecipeNode> defNodes = new HashMap<>();
    private final List<String> expandedOrder = new ArrayList<>();
    private final List<String> refOrder = new ArrayList<>();
    /** 候选配方溯源（原版索引 + EMI 外部配方 + 机器/标签代表选择） */
    private RecipeSource source;
    /** 材料配方（客户端收割的"产出材料"的机器配方），键空间 → 材料键 → 配方列表；材料叶子上溯展开用 */
    private Map<String, Map<String, List<MaterialRecipeDef>>>
            materialRecipes = Map.of();
    /** 网络样板状态：covered = 网络已有样板产出的物品；expanded = 用户手动展开的覆盖 */
    private PatternState patterns = PatternState.EMPTY;

    /**
     * 网络样板状态。covered 中的物品默认折叠为绿色节点（不展开子树），
     * expanded 中的物品虽被样板覆盖但按用户要求正常展开（右键可再收起）。
     */
    public record PatternState(Set<Item> covered, Set<Item> expanded) {
        public static final PatternState EMPTY = new PatternState(Set.of(), Set.of());

        /** 该物品是否应折叠为绿色节点（有样板覆盖且未被手动展开） */
        public boolean collapses(Item item) {
            return this.covered.contains(item) && !this.expanded.contains(item);
        }

        /** 网络是否已有该物品的样板（节点语义与展开与否无关） */
        public boolean isCovered(Item item) {
            return this.covered.contains(item);
        }
    }

    /** 便捷重载：满深度展开、不自动折叠、不考虑网络样板状态（/ae2int tree 指令打印树用） */
    public static ResolverResult resolve(RecipeManager recipes, RegistryAccess registryAccess, Item target,
                                 Set<Item> truncations, Set<Item> blacklist, Set<String> bannedMods,
                                 Map<Item, ResourceLocation> selections,
                                 Map<Item, List<ExternalRecipe>> externalRecipes) {
        return resolve(recipes, registryAccess, BuiltInRegistries.ITEM.getKey(target).toString(),
                truncations, Set.of(), blacklist, Set.of(),
                bannedMods, selections, Map.of(), externalRecipes, Map.of(),
                PatternState.EMPTY, MAX_DEPTH, Set.of());
    }

    /**
     * 自动深度换算（TREE_SPEC S-58）：配置的"自动展开层数"→ 引擎的深度口径。一层 = 一个物品 / 材料节点连同
     * 它的配方行；物品层每级消耗 2 深度（主体一层 + 配方行一层，见 {@link Branch#emit}），所以 N 层 = 2N 深度。
     * 材料层每级只消耗 1 深度，同一到线下纯材料链能多走几级——与 MAX_DEPTH 的既有口径一致
     */
    public static int autoDepthOf(int layers) {
        return layers * 2;
    }

    /**
     * 完整入口：构建独立解析器（每次调用互不影响）并解析目标键的合成树——物品 id（单冒号）走物品主体，
     * 自描述材料键（{@code fluid:…} / {@code chem:…}，见 {@link MaterialSpec#isMaterialKey}）走材料主体
     * （流体可作顶级合成目标：流体目标 = 材料根，收割上溯 / 分支 / 折叠与嵌套材料同构；暂无配方数据的流体根
     * 先落终端叶子，客户端收割种子含根行，下一轮自然展开）。
     * 一次解析的结果 = 主树根 + 独立的函数定义组：definitions = 被引用过的物品 / 材料的定义子树（fn="d"，
     * 不挂在主树上——主树里其所有出现都是引用节点 fn="r"，定义组独立渲染，见 TREE_SPEC S-42）。
     *
     * @param targetKey            目标键：物品 id 或材料键（自描述形态）
     * @param truncations          按物品的手动截断集合（命中即金色截断叶子）
     * @param materialTruncations  按材料键（自描述形态）的手动截断集合（与物品截断同一记忆存储）
     * @param blacklist            物品黑名单（部件 + 全局配置合并后的生效集合）
     * @param machineBlacklist     机器黑名单（机器键集合，TREE_SPEC S-20：命中的候选不进树）
     * @param bannedMods           模组屏蔽集合（输入或产物属屏蔽模组的候选直接剔除）
     * @param selections           物品 → 手动指定的配方（多配方物品收拢到该配方所在材料组）
     * @param materialSelections   材料（自描述键）→ 手动指定的配方（多配方材料收拢，与物品选择同构）
     * @param externalRecipes      客户端经查看器收割的外部机器配方（按产出物品分组）
     * @param materialRecipes      客户端收割的材料配方（键空间 → 材料键分组，材料叶子上溯展开用）
     * @param patterns             网络样板状态（covered 折叠为绿色节点 / expanded 手动展开）
     * @param autoDepth            自动深度（S-58）：取值经 {@link #autoDepthOf}；{@link #MAX_DEPTH} = 不自动折叠
     * @param expansions           会话展开名单（S-58）：用户左键加载过的节点键——名单内的键不受自动深度与深度硬上限
     *                             约束，预算仍然有效
     */
    public static ResolverResult resolve(RecipeManager recipes, RegistryAccess registryAccess, String targetKey,
                               Set<Item> truncations, Set<String> materialTruncations,
                               Set<Item> blacklist, Set<String> machineBlacklist,
                               Set<String> bannedMods,
                               Map<Item, ResourceLocation> selections,
                               Map<String, ResourceLocation> materialSelections,
                               Map<Item, List<ExternalRecipe>> externalRecipes,
                               Map<String, Map<String, List<MaterialRecipeDef>>> materialRecipes,
                               PatternState patterns, int autoDepth, Set<String> expansions) {
        var resolver = new RecipeTreeResolver();
        resolver.source = new RecipeSource(recipes, registryAccess, externalRecipes);
        resolver.materialRecipes = materialRecipes;
        resolver.patterns = patterns;
        resolver.autoDepth = autoDepth;
        resolver.expansions.addAll(expansions);
        var params = new Params(truncations, materialTruncations, blacklist, machineBlacklist,
                bannedMods, selections, materialSelections);
        RecipeNode root;
        if (MaterialSpec.isMaterialKey(targetKey)) {
            MaterialSpec spec = MaterialSpec.parse(targetKey);
            root = resolver.resolveMaterial(params, spec, 0);
        } else {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(targetKey));
            root = resolver.resolveItem(params, item, null, 1, 0);
        }
        // 收尾：出现过引用的物品/材料 → 定义节点标记 "d" 并从主树上摘下成为独立组
        //（原位换成引用节点——同类型物品的全部出现都是引用，定义独立于主树，S-42）
        for (String key : resolver.refKeys) {
            RecipeNode def = resolver.defNodes.get(key);
            if (def != null) {
                def.fn = "d";
            }
        }
        var definitions = new ArrayList<RecipeNode>();
        resolver.detachDefinitions(root, definitions);
        return new ResolverResult(root, definitions);
    }

    /**
     * 把 fn="d" 的定义节点从主树上摘下（搬进 definitions，原位换成引用节点）。
     * 嵌套定义先深入处理再摘外层——定义子树里的定义同样独立。
     * 材料定义的引用节点保留材料形态（material 字段 + label=材料键），
     * 客户端照常按化学品/流体渲染。
     */
    private void detachDefinitions(RecipeNode node, List<RecipeNode> definitions) {
        for (int i = 0; i < node.children.size(); i++) {
            RecipeNode child = node.children.get(i);
            this.detachDefinitions(child, definitions);
            if ("d".equals(child.fn)) {
                RecipeNode ref;
                if (child.material != null) {
                    ref = labelled(ItemStack.EMPTY, null, null, child.material.id(), "");
                    ref.material = child.material;
                } else {
                    ref = leaf(child.output, child.branchRecipe, child.amount, false, false, false);
                }
                ref.fn = "r";
                node.children.set(i, ref);
                definitions.add(child);
            }
        }
    }

    // ---------- 键空间适配器：统一引擎的全部注入点 ----------

    /**
     * 遍历主体适配器：统一引擎里"物品"与"材料"两种节点的全部键空间差异。
     * 引擎只消费 {@link #key()}（各套策略的唯一索引）与下列形态工厂 / 数据源；
     * 策略本体（截断 / 环 / 选择 / 折叠 / 预算的判定次序与语义）写在这之外、只此一份。
     */
    private abstract class Subject {
        /** 统一节点键：物品 = 注册 id（恒单冒号）；材料 = 自描述键（≥2 冒号）——形态互斥不撞 */
        abstract String key();

        /** 手动截断叶子（金色不展开；物品 / 材料同一记忆集合） */
        abstract RecipeNode truncatedLeaf(ResourceLocation branchRecipe, int amount);

        /** 网络样板折叠的绿色节点；材料无样板语义返回 null（引擎跳过该判定） */
        @Nullable
        abstract RecipeNode patternCollapsedNode(ResourceLocation branchRecipe, int amount);

        /** 环叶子：物品 = 蓝色环标记；材料 = 朴素叶子（无环标记） */
        abstract RecipeNode cycleLeaf(ResourceLocation branchRecipe, int amount);

        /** 未加载叶子（S-58：自动深度 / 预算到线，子树没算；fn="f" 由引擎补） */
        abstract RecipeNode unloadedLeaf(ResourceLocation branchRecipe, int amount);

        /** 无可用配方（全部被过滤 / 尚未收割到）的终端叶子 */
        abstract RecipeNode emptyLeaf(Params p, ResourceLocation branchRecipe, int amount);

        /** 函数引用叶子（fn="r" 由引擎补；材料形态保留 material 字段照常渲染） */
        abstract RecipeNode refLeaf(ResourceLocation branchRecipe, int amount);

        /** 单分支快捷节点（携带分支主配方 id 与 processing 标志） */
        abstract RecipeNode singleNode(ResourceLocation recipeId, boolean processing,
                                       ResourceLocation branchRecipe, int amount);

        /** 多分支 hub 节点（recipeId = null，分支并列） */
        abstract RecipeNode hubNode(ResourceLocation branchRecipe, int amount);

        /** 分支清单（候选源）：空 = 终端叶子 */
        abstract List<Branch> branches(Params p);

        /** 选择 id 失配（旧记忆 / 配方已变）通知：材料通道记 debug 日志，物品通道静默 */
        void onStaleSelection(ResourceLocation stored) {
        }
    }

    /**
     * 物品主体：叶 / 节点形态带物品图标与 branchRecipe / amount；候选源 = 合格候选按材料组聚簇
     * （同材料多机合为一个分支，组内机器并列）。
     */
    private final class ItemSubject extends Subject {
        private final Item item;

        ItemSubject(Item item) {
            this.item = item;
        }

        @Override
        String key() {
            return itemKey(this.item);
        }

        @Override
        RecipeNode truncatedLeaf(ResourceLocation branchRecipe, int amount) {
            return leaf(new ItemStack(this.item), branchRecipe, amount, true, false, false);
        }

        @Override
        RecipeNode patternCollapsedNode(ResourceLocation branchRecipe, int amount) {
            return RecipeTreeResolver.this.patterns.collapses(this.item)
                    ? collapsed(new ItemStack(this.item), branchRecipe, amount)
                    : null;
        }

        @Override
        RecipeNode cycleLeaf(ResourceLocation branchRecipe, int amount) {
            return leaf(new ItemStack(this.item), branchRecipe, amount, false, true, false);
        }

        @Override
        RecipeNode unloadedLeaf(ResourceLocation branchRecipe, int amount) {
            return leaf(new ItemStack(this.item), branchRecipe, amount, false, false, false);
        }

        @Override
        RecipeNode emptyLeaf(Params p, ResourceLocation branchRecipe, int amount) {
            // 无合格候选分两种：曾有配方但全被拉黑（蓝色环标记）与真无配方；物品自身在黑名单 / 屏蔽模组时再叠加黑名单标记
            boolean had = !RecipeTreeResolver.this.source.candidates(this.item).isEmpty();
            return leaf(new ItemStack(this.item), branchRecipe, amount, false, had,
                    p.blacklist.contains(this.key())
                            || p.bannedMods.contains(this.item.builtInRegistryHolder().key().location().getNamespace()));
        }

        @Override
        RecipeNode refLeaf(ResourceLocation branchRecipe, int amount) {
            return leaf(new ItemStack(this.item), branchRecipe, amount, false, false, false);
        }

        @Override
        RecipeNode singleNode(ResourceLocation recipeId, boolean processing,
                              ResourceLocation branchRecipe, int amount) {
            return node(new ItemStack(this.item), recipeId, branchRecipe, amount,
                    processing, RecipeTreeResolver.this.patterns.isCovered(this.item));
        }

        @Override
        RecipeNode hubNode(ResourceLocation branchRecipe, int amount) {
            return node(new ItemStack(this.item), null, branchRecipe, amount, false,
                    RecipeTreeResolver.this.patterns.isCovered(this.item));
        }

        @Override
        List<Branch> branches(Params p) {
            List<Candidate> eligible = RecipeTreeResolver.this.eligibleCandidates(p, this.item);
            if (eligible.isEmpty()) {
                return List.of();
            }
            // 同材料分组：输入 / 输出 / 数量完全一致的候选（如 打粉机 / 磨粉机 / 粉碎机 都能把赛特斯石英磨成粉）
            // 合为一个分支——分支内并列显示全部可用机器，玩家点击机器图标选用，而不是展开成多条看起来一样的分支
            var groups = new LinkedHashMap<String, List<Candidate>>();
            for (Candidate c : eligible) {
                groups.computeIfAbsent(RecipeSource.dedupeKey(c), k -> new ArrayList<>()).add(c);
            }
            var result = new ArrayList<Branch>();
            for (var group : groups.values()) {
                result.add(new ItemBranch(group));
            }
            return result;
        }
    }

    /**
     * 材料主体（流体 / 化学品）：全部形态统一为带 material 字段的标签节点（无物品图标），不携带 branchRecipe / amount
     * （行恒 recipeId 分支内定、amount = 1）。候选源 = 链上溯配方表（化学品有溶解室 / 洗矿机等配方源；流体暂无 → 终端叶子）。
     */
    private final class MaterialSubject extends Subject {
        private final MaterialSpec spec;

        MaterialSubject(MaterialSpec spec) {
            this.spec = spec;
        }

        @Override
        String key() {
            return this.spec.truncationKey();
        }

        @Override
        RecipeNode truncatedLeaf(ResourceLocation branchRecipe, int amount) {
            RecipeNode truncated = truncatedMaterial(this.spec.id());
            truncated.material = this.spec;
            return truncated;
        }

        @Override
        RecipeNode patternCollapsedNode(ResourceLocation branchRecipe, int amount) {
            return null;   // 材料无网络样板语义（样板只按物品产出判覆盖）
        }

        @Override
        RecipeNode cycleLeaf(ResourceLocation branchRecipe, int amount) {
            return this.plainLeaf();
        }

        @Override
        RecipeNode unloadedLeaf(ResourceLocation branchRecipe, int amount) {
            return this.plainLeaf();
        }

        @Override
        RecipeNode emptyLeaf(Params p, ResourceLocation branchRecipe, int amount) {
            return this.plainLeaf();   // 终端叶子：配方还没收割到（TreeHarvest 下一轮会补）
        }

        @Override
        RecipeNode refLeaf(ResourceLocation branchRecipe, int amount) {
            return this.plainLeaf();   // fn="r" 引擎补
        }

        @Override
        RecipeNode singleNode(ResourceLocation recipeId, boolean processing,
                              ResourceLocation branchRecipe, int amount) {
            RecipeNode node = labelled(ItemStack.EMPTY, recipeId, null, this.spec.id(), "");
            node.material = this.spec;
            return node;
        }

        @Override
        RecipeNode hubNode(ResourceLocation branchRecipe, int amount) {
            return this.plainLeaf();   // 材料多分支节点与朴素叶子同形态（recipeId=null），客户端按键空间渲染
        }

        @Override
        List<Branch> branches(Params p) {
            // 机器黑名单过滤（机器键 = 化学品配方的合成 id），全部被拉黑 = 终端叶子
            var all = RecipeTreeResolver.this.materialRecipes.getOrDefault(this.spec.kind(), Map.of())
                    .get(this.spec.id());
            var result = new ArrayList<Branch>();
            if (all != null) {
                // 按内容哈希 id 去重（暂存里可能有重复条目，同一机器行会画两遍）
                var seenRecipeIds = new HashSet<ResourceLocation>();
                for (var recipe : all) {
                    var id = chemicalRecipeId(recipe);
                    if (!p.machineBlacklist.contains(id.toString()) && seenRecipeIds.add(id)) {
                        result.add(new ChemBranch(recipe));
                    }
                }
            }
            return result;
        }

        @Override
        void onStaleSelection(ResourceLocation stored) {
            ModLog.LOGGER.debug(
                    "[材料] 配方选择 id 失配（旧数据/配方已变），按未选择全展开: {} 的 {}",
                    this.key(), stored);
        }

        /** 朴素材料叶子（环/未加载/未收割终端/hub 共用形态：material + label=材料 id） */
        private RecipeNode plainLeaf() {
            RecipeNode node = labelled(ItemStack.EMPTY, null, null, this.spec.id(), "");
            node.material = this.spec;
            return node;
        }
    }

    /** 分支主配方信息（单分支快捷节点的 recipeId / processing 标志来源） */
    private record BranchHead(ResourceLocation recipeId, boolean processing) {
    }

    /**
     * 统一分支适配器：一条可展开的配方路线——选择收拢 / 单分支快捷的公共单元。
     * 物品键空间 = 同材料候选组（组内多台机器并列）；材料键空间 = 一条机器配方（一行一机）。
     */
    private interface Branch {
        /** 选择是否命中本分支（物品 = 组内任一候选 id；材料 = 配方 id） */
        boolean matches(ResourceLocation selected);

        /** 分支主配方（选择命中时取被选候选，否则组首选候选）——单分支节点 recipeId / processing 与配方节点图标标签的来源 */
        BranchHead head(@Nullable ResourceLocation selected);

        /**
         * 发射分支子树（配方节点 / 机器行 + 其下输入递归）；预算（S-57）耗尽返回 null——调用方把整个节点
         * 降级为未加载节点（S-58）。depth = 父主体所在深度，各键空间按自家口径换算：物品配方层在父下一层
         * （depth+1，物品层每级消耗 2 深度）；材料机器行与材料节点同层（depth，材料层每级只消耗 1 深度，
         * MAX_DEPTH 对纯化学品链相应更长——口径有意保留）。
         */
        @Nullable
        RecipeNode emit(Params p, @Nullable ResourceLocation selected, int depth);
    }

    /** 物品分支 = 同材料候选组（dedupeKey 聚簇；发射 = {@link #methodNode} 配方节点） */
    private final class ItemBranch implements Branch {
        private final List<Candidate> group;

        ItemBranch(List<Candidate> group) {
            this.group = group;
        }

        @Override
        public boolean matches(ResourceLocation selected) {
            return this.group.stream().anyMatch(c -> selected.equals(c.recipeId()));
        }

        @Override
        public BranchHead head(@Nullable ResourceLocation selected) {
            Candidate primary = this.primaryOf(selected);
            return new BranchHead(primary.recipeId(), !primary.crafting());
        }

        @Override
        public RecipeNode emit(Params p, @Nullable ResourceLocation selected, int depth) {
            return RecipeTreeResolver.this.methodNode(p, this.group, this.primaryOf(selected), depth + 1);
        }

        /** 首选候选：选择命中组内候选时取被选者（影响节点 recipeId/processing 与配方节点图标标签） */
        private Candidate primaryOf(@Nullable ResourceLocation selected) {
            Candidate first = this.group.get(0);
            if (selected == null) {
                return first;
            }
            return this.group.stream().filter(c -> selected.equals(c.recipeId()))
                    .findFirst().orElse(first);
        }
    }

    /** 材料分支 = 一条机器配方（一行一机；发射 = {@link #chemicalMethodRow} 机器行） */
    private final class ChemBranch implements Branch {
        private final MaterialRecipeDef recipe;

        ChemBranch(MaterialRecipeDef recipe) {
            this.recipe = recipe;
        }

        @Override
        public boolean matches(ResourceLocation selected) {
            return chemicalRecipeId(this.recipe).equals(selected);
        }

        @Override
        public BranchHead head(@Nullable ResourceLocation selected) {
            return new BranchHead(chemicalRecipeId(this.recipe), false);
        }

        @Override
        public RecipeNode emit(Params p, @Nullable ResourceLocation selected, int depth) {
            return RecipeTreeResolver.this.chemicalMethodRow(p, this.recipe, depth);
        }
    }

    // ---------- 统一遍历引擎 ----------

    /** 物品主体入口 */
    private RecipeNode resolveItem(Params p, Item item, ResourceLocation branchRecipe, int amount, int depth) {
        return this.resolveSubject(p, new ItemSubject(item), branchRecipe, amount, depth);
    }

    /** 材料主体入口（材料叶子不携带 branchRecipe / amount） */
    private RecipeNode resolveMaterial(Params p, MaterialSpec spec, int depth) {
        return this.resolveSubject(p, new MaterialSubject(spec), null, 1, depth);
    }

    /**
     * 统一遍历引擎：一个节点（物品或材料）的完整策略链，按优先级依次为
     * 手动截断 → 样板折叠（物品专属）→ 环 → 空候选（终端叶子）→ 函数折叠引用（S-42）→
     * 未加载（S-58：自动深度 / 预算到线）→ 选择收拢（失配自愈）→ 计数 / visiting / 首展登记 →
     * 单分支快捷节点或 hub。
     * 无配方与函数引用排在未加载之前：未加载只表示"其实有配方只是没算"——真没配方的节点照常是
     * 无配方叶子，别处已展开的键照常是引用节点。
     * 策略本体与键空间无关（只消费 {@link Subject#key()}）；键空间差异全部经 Subject（形态 / 候选源）
     * 与 Branch（分支发射）注入。
     *
     * @param branchRecipe 本节点挂在父物品的哪条配方分支下（根节点为 null；材料叶子不携带）
     * @param amount       父配方消耗本物品的数量（根节点 = 1；材料叶子恒 1）
     * @param depth        当前递归深度（根 = 0；层级口径见 {@link Branch#emit}）
     */
    private RecipeNode resolveSubject(Params p, Subject s, ResourceLocation branchRecipe, int amount, int depth) {
        // 候选源（键空间注入）提前算一次：物品 = 合格候选按材料组聚簇；材料 = 机器黑名单
        // 过滤 + 内容哈希去重后的配方列表。空 = 终端叶子。除主路径外，多配方标记
        //（书签竖条）也要用它——任何形态（截断/环/样板折叠/引用叶子）都得知道
        // "这物品/材料有几条配方组"，branches() 纯查询提前无害
        List<Branch> branches = s.branches(p);
        int branchGroups = branches.size();
        // 手动截断（金色叶子不展开；物品 id 与材料自描述键同一记忆集合）
        if (p.truncations.contains(s.key())) {
            return marked(s.truncatedLeaf(branchRecipe, amount), branchGroups);
        }
        // 网络样板折叠（物品专属；材料恒 null 跳过）
        RecipeNode collapsedByPattern = s.patternCollapsedNode(branchRecipe, amount);
        if (collapsedByPattern != null) {
            return marked(collapsedByPattern, branchGroups);
        }
        // 环：祖先路径重复按环处理，优先于函数折叠判定（S-42：环优先）
        if (p.visiting.contains(s.key())) {
            return marked(s.cycleLeaf(branchRecipe, amount), branchGroups);
        }
        // 无配方 / 函数引用优先于未加载（S-58）：未加载只表示"其实有配方只是没算"
        if (branches.isEmpty()) {
            return marked(s.emptyLeaf(p, branchRecipe, amount), branchGroups);
        }
        // 函数折叠（S-42）：同类型节点的子树只在首次出现处完整展开（定义框），
        // 后续出现一律引用节点——共享子树不再复制（深层重复材料不再把树撑爆）。
        // 祖先路径上的重复已在上方环判定优先处理，不会到这里
        if (this.expandedKeys.contains(s.key())) {
            RecipeNode ref = s.refLeaf(branchRecipe, amount);
            ref.fn = "r";
            if (this.refKeys.add(s.key())) {
                this.refOrder.add(s.key());
                // 这个键首次被引用：收尾时它的定义节点会被摘成独立定义组、原位换上一个
                // 新的引用节点——那一行现在就计入行预算，计数才等于最终序列化的行数
                this.rowCount++;
            }
            return marked(ref, branchGroups);
        }
        // 未加载（S-58）：自动深度到线 / 节点预算 / 行预算 / 深度硬上限——四个出口同一形态
        if (this.isUnloaded(s.key(), depth)) {
            return marked(this.unloadedNode(s, branchRecipe, amount), branchGroups);
        }
        // 手动指定的配方优先：收拢到所选配方所在分支（分支内机器仍全部显示，
        // 由客户端按选择记忆高亮被选中的那台机器）。失配自愈：选择的 id 在当前
        // 候选里找不到（旧哈希存量记忆/配方内容已变/候选被拉黑）时按未选择处理
        // （全展开可重选），不收拢成空分支（那会看起来像配方丢了）
        ResourceLocation selected = p.selections.get(s.key());
        List<Branch> visible = branches;
        if (selected != null) {
            Branch kept = null;
            for (Branch branch : branches) {
                if (branch.matches(selected)) {
                    kept = branch;
                    break;
                }
            }
            if (kept != null) {
                // 选择收拢：只保留选中分支（不挂分页按钮——选择语义优先，只此一条）
                visible = List.of(kept);
            } else {
                s.onStaleSelection(selected);
            }
        }
        p.visiting.add(s.key());
        // 节点预算：物品 / 材料节点在此计数；物品配方行不单独计数（口径有意保留，行数由行预算 S-57 兜底：
        // 机器行创建时同样在工厂里计行）；化学品机器行在各自发射器里计数——否则纯化学品链
        // （材料 → 机器行 → 材料…，不含物品节点）不受节点预算约束，会把树撑爆
        this.nodeCount++;
        FoldingMark mark = new FoldingMark(this.expandedOrder.size(), this.refOrder.size());
        this.expandedKeys.add(s.key());
        this.expandedOrder.add(s.key());
        try {
            if (visible.size() == 1) {
                // 单分支快捷：节点直接携带配方 id（客户端单配方组点机器 = 机器级选择、
                // 双击可进处理样板编辑）；物品的 processing 标志随首选候选
                BranchHead head = visible.get(0).head(selected);
                RecipeNode single = s.singleNode(head.recipeId(), head.processing(), branchRecipe, amount);
                RecipeNode child = visible.get(0).emit(p, selected, depth);
                if (child == null) {
                    // 行预算恰在发射机器行前耗尽（S-57）：整个节点降级为未加载节点（S-58），
                    // 不留下"配方已定却没有配方行"的空壳。首展登记一并撤销：同键的后续
                    // 出现在入口照旧落未加载节点，不会变成指向不存在定义的引用节点
                    this.rollbackFolding(mark);
                    return marked(this.unloadedNode(s, branchRecipe, amount), branchGroups);
                }
                this.defNodes.put(s.key(), single);
                single.children.add(child);
                return marked(single, branchGroups);
            }
            // 多分支 hub：每组一个"配方节点"，材料各自完整列在配方节点下
            // （不同材料组允许同名材料重复出现——每组材料归属一目了然），
            // 点击配方节点/机器图标可为该物品选用配方（锁定后 hub 收拢为该组）
            RecipeNode hub = s.hubNode(branchRecipe, amount);
            boolean complete = true;
            for (Branch branch : visible) {
                RecipeNode emitted = branch.emit(p, selected, depth);
                if (emitted == null) {
                    // 分支发到一半预算耗尽：hub 不留缺了几条配方的半截（那几条配方会像是
                    // 没有了一样）——连同已发出的分支整体降级为未加载节点（S-58）
                    complete = false;
                    break;
                }
                hub.children.add(emitted);
            }
            if (!complete) {
                this.rollbackFolding(mark);
                return marked(this.unloadedNode(s, branchRecipe, amount), branchGroups);
            }
            this.defNodes.put(s.key(), hub);
            return marked(hub, branchGroups);
        } finally {
            p.visiting.remove(s.key());
        }
    }

    /**
     * 未加载判定（TREE_SPEC S-58）——四个出口同一形态：节点预算 / 行预算 / 自动深度到线 /
     * 深度硬上限。会话展开名单里的键豁免两个深度出口（用户点了就给它算，它下面的子节点
     * 各自照常判定），预算不豁免——预算耗尽时它照旧是未加载节点，截断/拉黑腾出预算后
     * 自动展开
     */
    private boolean isUnloaded(String key, int depth) {
        if (this.nodeCount >= NODE_BUDGET || this.rowCount >= ROW_BUDGET) {
            return true;
        }
        return !this.expansions.contains(key) && (depth >= this.autoDepth || depth >= MAX_DEPTH);
    }

    /** 未加载节点（S-58）：主体的未加载形态 + fn="f"（客户端据此给独立状态色与"左键加载"） */
    private RecipeNode unloadedNode(Subject s, ResourceLocation branchRecipe, int amount) {
        RecipeNode node = s.unloadedLeaf(branchRecipe, amount);
        node.fn = "f";
        return node;
    }

    /** 函数折叠登记的撤销点（见 {@link #rollbackFolding}） */
    private record FoldingMark(int expanded, int refs) {
    }

    /**
     * 撤销某个节点发射期间登记过的首展与引用（S-58）：节点因预算耗尽整体降级为未加载节点
     * 时，它刚发射出去的那部分子树连同 hub 一起丢弃——里面的键若还留在首展/引用表里，
     * 之后同键的出现会落成引用节点，而它的定义已不在树上（左键跳转落空）
     */
    private void rollbackFolding(FoldingMark mark) {
        while (this.expandedOrder.size() > mark.expanded()) {
            String key = this.expandedOrder.remove(this.expandedOrder.size() - 1);
            this.expandedKeys.remove(key);
            this.defNodes.remove(key);
        }
        while (this.refOrder.size() > mark.refs()) {
            this.refKeys.remove(this.refOrder.remove(this.refOrder.size() - 1));
        }
    }

    /** 多配方标记落点：配方组数写进节点随行下发（>1 客户端画书签竖条，协议第 17 列） */
    private static RecipeNode marked(RecipeNode node, int branchGroups) {
        node.branchGroups = branchGroups;
        return node;
    }

    // ---------- 分支发射器：配方节点/机器行及其输入递归 ----------

    /**
     * 配方 / 方式节点：产物与材料之间的一层。一个节点代表一种材料组合；组内材料完全一致的多台机器
     * （打粉机 / 磨粉机 / 粉碎机…）记入 {@link RecipeNode#machines}，由客户端并列渲染、玩家点选，不再拆成多条重复分支。
     * 节点图标 / 标签取 primary（首选机器，客户端会按 machines 逐个解析图标），该组的全部材料挂在它下面；
     * 转化配方的流体环境作为 AE2 一等材料（流体本体叶子）列出。
     * 行预算耗尽时返回 null（S-57，与 {@link #chemicalMethodRow} 同一契约：调用方把整个节点降级为未加载节点，S-58）。
     */
    @Nullable
    private RecipeNode methodNode(Params p, List<Candidate> group, Candidate primary, int depth) {
        if (this.rowCount >= ROW_BUDGET) {
            return null;
        }
        // 图标物品缺失（未安装对应模组）时保持 EMPTY，客户端回退为文字标签
        ItemStack iconStack = ItemStack.EMPTY;
        if (primary.methodIcon() != null && !primary.methodIcon().isEmpty()) {
            Item iconItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse(primary.methodIcon()));
            if (iconItem != Items.AIR) {
                iconStack = new ItemStack(iconItem);
            }
        }
        RecipeNode method = labelled(iconStack, primary.recipeId(), primary.recipeId(),
                primary.method(), summarizeInputs(primary));
        var seenMachineIds = new LinkedHashSet<ResourceLocation>();
        for (Candidate c : group) {
            // 同一配方 id 只算一台机器（历史收割可能存下内容完全一致的重复外部配方）
            if (!seenMachineIds.add(c.recipeId())) {
                continue;
            }
            // 机器引用 = "配方id@类型uid@兜底图标id"：id 用于点选记忆；类型 uid 供客户端查 JEI；
            // 兜底图标（AE2 静态表等）在 JEI 查不到该分类时使用，避免机器图标丢失
            method.machines.add(c.recipeId() + "@" + c.typeUid() + "@" + (c.methodIcon() == null ? "" : c.methodIcon()));
        }
        appendInputs(p, method, primary, depth);
        // 非物品材料（流体/化学品，含转化配方的流体环境）：统一走 MaterialSpec 叶子，
        // 渲染/编码/截断按键空间分派（见 MaterialSpec）；化学品有生产配方时上溯展开
        var materialLeaves = new LinkedHashMap<String, MaterialSpec>();
        if (primary.fluid() != null) {
            // 转化配方的流体环境 = AE2 一等材料：AEKey 空间里物品与流体平级，处理样板
            // 可直接编码（如 水×1000mB）。不做桶形态、不展开获取链——与水桶无关
            String fluidId = net.minecraft.core.registries.BuiltInRegistries.FLUID
                    .getKey(primary.fluid()).toString();
            materialLeaves.put(MaterialSpec.FLUID + ":" + fluidId,
                    new MaterialSpec(MaterialSpec.FLUID, fluidId, 0));
        }
        for (MaterialSpec spec : primary.materials()) {
            materialLeaves.putIfAbsent(spec.kind() + ":" + spec.id(), spec);
        }
        for (MaterialSpec spec : materialLeaves.values()) {
            method.children.add(this.resolveMaterial(p, spec, depth + 1));
        }
        return method;
    }

    /**
     * 化学品机器行（材料分支的发射体）：行节点 + 物品输入递归 + 材料/流体输入递归
     * （物品/材料主体都进统一引擎，策略语义一致）。预算耗尽返回 null（调用方把整个节点
     * 降级为未加载节点，S-58）。
     */
    private RecipeNode chemicalMethodRow(Params p, MaterialRecipeDef recipe, int depth) {
        if (this.nodeCount >= NODE_BUDGET || this.rowCount >= ROW_BUDGET) {
            return null;
        }
        // 机器行计入节点预算（纯化学品链不含物品节点，否则不受节点预算约束）
        this.nodeCount++;
        var recipeId = chemicalRecipeId(recipe);
        RecipeNode method = labelled(ItemStack.EMPTY, recipeId, recipeId, "机器",
                chemicalSummary(recipe));
        method.machines.add(recipeId + "@" + recipe.category() + "@minecraft:dispenser");
        // 物品材料直接进统一引擎。与物品配方输入的 appendInputs 不同：那里环判定先于截断 / 折叠，
        // 这里直接按引擎次序——两处口径差异有意保留
        var counts = new LinkedHashMap<Item, Integer>();
        for (ItemStack input : recipe.inputs()) {
            if (!input.isEmpty()) {
                counts.merge(input.getItem(), 1, Integer::sum);
            }
        }
        for (var entry : counts.entrySet()) {
            method.children.add(this.resolveItem(p, entry.getKey(), recipeId,
                    entry.getValue(), depth + 1));
        }
        // 流体/化学品材料叶子：统一走 RecipeSource.parseMaterials 的收割格式解析（去重）
        var childMaterials = new LinkedHashMap<String, MaterialSpec>();
        for (MaterialSpec child : RecipeSource.parseMaterials(recipe.fluidInputs(), recipe.chemicalInputs())) {
            childMaterials.putIfAbsent(child.kind() + ":" + child.id(), child);
        }
        for (MaterialSpec child : childMaterials.values()) {
            method.children.add(this.resolveMaterial(p, child, depth + 1));
        }
        return method;
    }

    /**
     * 把一条候选配方的材料挂到配方节点下：每种材料按被几个合成格使用计数
     * （= 该材料子节点的 amount），祖先路径上已出现的材料改为蓝色"环"叶子不再展开。
     */
    private void appendInputs(Params p, RecipeNode parent, Candidate recipe, int depth) {
        // 统计每种材料被几个合成格使用（=父配方消耗该物品的数量）
        var counts = new LinkedHashMap<Item, Integer>();
        for (ItemStack input : recipe.inputs()) {
            if (input.isEmpty()) {
                continue;
            }
            counts.merge(input.getItem(), 1, Integer::sum);
        }
        for (var entry : counts.entrySet()) {
            // 环输入：该物品已在祖先路径上（如 福鲁伊克斯粉→水晶→(配方又要)粉）。
            // 配方节点要求材料完整可见，不能整段隐藏（否则配方看着缺材料）；
            // 改为蓝色"环"叶子：标记此材料在上层已有，不再展开子树（避免整棵重复）。
            // 注意：这里环判定先于引擎内的截断 / 样板折叠（化学品机器行的输入则直接进引擎）——两处口径差异有意保留
            if (p.visiting.contains(itemKey(entry.getKey()))) {
                parent.children.add(leaf(new ItemStack(entry.getKey()), recipe.recipeId(),
                        entry.getValue(), false, true, false));
                continue;
            }
            parent.children.add(this.resolveItem(p, entry.getKey(), recipe.recipeId(), entry.getValue(), depth + 1));
        }
    }

    /** 化学品配方的确定性合成 id（客户端按类型 uid 查机器名/图标，双击按它反查定义）——
     *  命名方案单一权威见 {@link ChemRecipeIds}；稳定键哈希，跨会话恒等 */
    private static ResourceLocation chemicalRecipeId(
            MaterialRecipeDef recipe) {
        return ChemRecipeIds.of(recipe);
    }

    /** 化学品配方的材料摘要（机器行 tooltip 提示）：物品名×数量 + 流体/化学品计数 */
    private static String chemicalSummary(
            MaterialRecipeDef recipe) {
        var sb = new StringBuilder();
        var counts = new LinkedHashMap<String, Integer>();
        for (ItemStack input : recipe.inputs()) {
            if (!input.isEmpty()) {
                counts.merge(input.getHoverName().getString(), 1, Integer::sum);
            }
        }
        for (var entry : counts.entrySet()) {
            sb.append(entry.getKey()).append('×').append(entry.getValue()).append('+');
        }
        if (!recipe.fluidInputs().isEmpty()) {
            sb.append("流体×").append(recipe.fluidInputs().size()).append('+');
        }
        if (!recipe.chemicalInputs().isEmpty()) {
            sb.append("化学品×").append(recipe.chemicalInputs().size()).append('+');
        }
        return sb.isEmpty() ? "" : sb.substring(0, sb.length() - 1);
    }

    // ---------- 候选与过滤 ----------

    private List<Candidate> eligibleCandidates(Params p, Item target) {
        var result = new ArrayList<Candidate>();
        for (Candidate candidate : this.source.candidates(target)) {
            // 机器黑名单（TREE_SPEC S-20）：命中的候选（机器）从树里消失——
            // 整组机器都被拉黑时该配方组/分支随之消失
            if (p.machineBlacklist.contains(candidate.recipeId().toString())) {
                continue;
            }
            // 环配方照常保留（赛特斯粉←压印赛特斯水晶，而水晶的 transform 又要粉）：
            // 环输入在 appendInputs 中标记为蓝色"环"叶子，递归同样终止
            boolean banned = false;
            for (ItemStack input : candidate.inputs()) {
                if (p.blacklist.contains(itemKey(input.getItem()))
                        || p.bannedMods.contains(input.getItem().builtInRegistryHolder().key().location().getNamespace())) {
                    banned = true;
                    break;
                }
            }
            if (!banned) {
                result.add(candidate);
            }
        }
        result.sort(Comparator.comparingInt(Candidate::score).reversed());
        return result;
    }

    // ---------- 材料汇总 ----------

    /** 配方节点的 inputsSummary（悬停提示直接展示）："物品id×数量, …" */
    private static String summarizeInputs(Candidate candidate) {
        var counts = new LinkedHashMap<String, Integer>();
        for (ItemStack input : candidate.inputs()) {
            counts.merge(input.getItem().builtInRegistryHolder().key().location().toString(), 1, Integer::sum);
        }
        var sb = new StringBuilder();
        for (var entry : counts.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(entry.getKey()).append('×').append(entry.getValue());
        }
        return sb.toString();
    }
}

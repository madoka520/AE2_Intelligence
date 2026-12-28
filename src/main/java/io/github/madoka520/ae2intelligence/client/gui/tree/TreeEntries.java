package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.client.gui.browser.RecipeBrowsers;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.NodeKind;
import io.github.madoka520.ae2intelligence.client.ui.widget.TreeGraph;
import io.github.madoka520.ae2intelligence.crafting.TreeData;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.MachineSlot;

/**
 * 行 → 展示条目 的组装（从 SmartTreeScreen 抽出）：
 * 深度栈找父行、点选标记、配方节点的查看器标题/图标增强、机器槽构建（含服务端兜底图标）、
 * 节点种类判定（{@link NodeKind}）。产出通用树组件的种子序列（深度 + 业务数据）。
 */
public final class TreeEntries {

    /**
     * 合成类别（S-45）：CraftingRecipe 的配方行编码为合成样板，机器就是工作台本身——
     * 这两个类别 id 下查看器登记的催化剂（合成器/分子装配室等）MUST NOT 并入机器框。
     * {@code minecraft:crafting} = 原版配方类型 id：JEI 分类 uid 与 EMI 1.1.24 的
     * vanilla 合成类别 id 同为它（EMI 仅对无配方类型的特殊类别用 {@code emi:} 前缀）；
     * {@code emi:crafting} 为防御性保留（当前 EMI 版本不存在该 id，命中不了，无害）。
     */
    private static final java.util.Set<ResourceLocation> CRAFTING_CATEGORIES = java.util.Set.of(
            ResourceLocation.fromNamespaceAndPath("minecraft", "crafting"),
            ResourceLocation.fromNamespaceAndPath("emi", "crafting"));

    /** 工具类只放静态成员，禁止实例化 */
    private TreeEntries() {
    }

    /**
     * 树行 → 展示条目：身份键推导、父行点选标记、配方节点查看器标题/图标增强、机器槽与
     * 节点种类组装 + <b>S-52 行级分页</b>（2026-09-19 服务端分页拆除后客户端接管）：
     * 服务端全量发（预算兜底），此处按 branchPages 对子分支超限的 hub 截断可见子树并
     * 合成展开节点——显隐是纯视图态，本地重建瞬时生效
     *
     * @param branchPages hub 身份键 → 可见分支数（无条目 = 首页 BRANCH_PAGE；屏幕会话级）
     */
    public static List<TreeGraph.Seed<SmartNodeData>> build(List<TreeData.Row> rows,
                                                     Map<String, String> recipeSelections,
                                                     Map<String, String> machineChoices,
                                                     java.util.Set<String> machineBlacklist,
                                                     Map<String, Integer> branchPages) {
        var builder = new Builder(rows, recipeSelections, machineChoices, machineBlacklist, branchPages);
        builder.advance(-1L);
        return builder.seeds();
    }

    /**
     * 可分帧的行组装游标（{@link #build} 的同一套状态机，只是遍历可以暂停续跑）：首开时
     * "行 → 展示条目"是最重的一段（每行要查查看器分类），一口气做完会冻住整个渲染循环、
     * 加载进度条动不了——调用方每帧 {@link #advance} 一小片，帧间把进度画出来。
     * 一次性跑完与分片跑完结果相同：遍历状态是同一份，只是跨调用保存在字段里。
     */
    public static final class Builder {
        private final List<TreeData.Row> rows;
        private final Map<String, String> recipeSelections;
        private final Map<String, String> machineChoices;
        private final java.util.Set<String> machineBlacklist;
        private final Map<String, Integer> branchPages;

        // 预一遍：按父键数直接子行数（分页的 count 判定源——发射遍历据此决定超页
        // 分支跳过与展开节点发射；2026-09-19 重写：此前"事后拼接成品列表"两度
        // 算错插入位/深度，发射式下两者都隐含在遍历顺序与当前行深度里，结构上
        // 不可能错——用户定稿"根据 count 来判断是否显示分页节点"）
        private final java.util.Map<String, Integer> branchTotal;
        private final List<TreeGraph.Seed<SmartNodeData>> entries = new ArrayList<>();
        // 深度栈找父行：行按 DFS 序排列，最近一条 depth-1 的行即父行（键栈并行携带父行身份键）
        private final List<TreeData.Row> lastAtDepth = new ArrayList<>();
        private final List<String> lastKeysAtDepth = new ArrayList<>();
        // 与深度栈同长的"各栈行已记录子行数"：本行的兄弟序号 = 父行已记录子行数 + 1
        // （行序 DFS，兄弟行之间隔着各自子树，只能按父计数不能数相邻行）——
        // 供展开节点算"当前可见分支数"（tooltip 判定收起提示，2026-09-18）
        private final List<Integer> childCountAtDepth = new ArrayList<>();
        // 跳过模式：正在跳过的超页分支子树深度界（行深度 > 界 → 跳过；回落到 ≤ 界结束）
        private int skipDeeperThan = -1;
        // 待发射的展开节点（在"最后保留分支"的子树走完、深度回落到分支层时发射）；
        // 深度/身份都来自当时的遍历上下文——没有独立的"插入位"可算错
        private int expandDepth = -1;
        private String expandParent = null;
        private int expandTotal = 0;
        private int expandKept = 0;
        private boolean expandPending = false;
        /** 已处理的行数（= 下一条待处理行的下标） */
        private int index;
        /** 遍历结束（收尾的展开节点已发射） */
        private boolean finished;

        /** 参数与 {@link #build} 相同（选择/拉黑快照取构造时的值，分帧期间不回读） */
        public Builder(List<TreeData.Row> rows, Map<String, String> recipeSelections,
                Map<String, String> machineChoices, java.util.Set<String> machineBlacklist,
                Map<String, Integer> branchPages) {
            this.rows = rows;
            this.recipeSelections = recipeSelections;
            this.machineChoices = machineChoices;
            this.machineBlacklist = machineBlacklist;
            this.branchPages = branchPages;
            this.branchTotal = countDirectChildren(rows);
        }

        /**
         * 处理若干行直到预算用完或遍历结束（每帧调用一次；至少处理一行，小树当帧走完）。
         *
         * @param budgetNanos 本次调用的时间预算；负数 = 不限（一次性跑完）
         */
        public void advance(long budgetNanos) {
            if (this.finished) {
                return;
            }
            long deadline = budgetNanos < 0 ? Long.MAX_VALUE : System.nanoTime() + budgetNanos;
            while (this.index < this.rows.size()) {
                this.step();
                if (System.nanoTime() >= deadline) {
                    break;
                }
            }
            if (this.index >= this.rows.size()) {
                // 展开节点是最后一行的情况（其后续无深度回落行可触发发射）
                if (this.expandPending) {
                    this.entries.add(expandEntry(this.expandDepth, this.expandParent,
                            this.expandTotal - this.expandKept, this.expandKept));
                }
                this.finished = true;
            }
        }

        /** 是否遍历结束 */
        public boolean done() {
            return this.finished;
        }

        /** 已处理行占比 0..1（进度条用；空树恒 1） */
        public float progress() {
            return this.rows.isEmpty() ? 1f : (float) this.index / this.rows.size();
        }

        /** 组装结果（{@link #done} 之后才是完整清单） */
        public List<TreeGraph.Seed<SmartNodeData>> seeds() {
            return this.entries;
        }

        /** 处理一行（= 原 for 循环的一轮）。行号先自增再处理：循环体里的 continue 对应
         *  这里的提前返回，两者对"下一轮从下一条行继续"的语义一致 */
        private void step() {
            int index = this.index;
            this.index++;
            var row = this.rows.get(index);
            // 上一条保留分支的子树已走完（当前行深度回落到分支层）→ 发射展开节点
            if (this.expandPending && row.depth() <= this.expandDepth) {
                this.entries.add(expandEntry(this.expandDepth, this.expandParent,
                        this.expandTotal - this.expandKept, this.expandKept));
                this.expandPending = false;
            }
            if (this.skipDeeperThan >= 0) {
                if (row.depth() > this.skipDeeperThan) {
                    return;   // 超页分支的子树行
                }
                this.skipDeeperThan = -1;   // 深度回落：跳过结束，本行照常处理
            }
            while (this.lastAtDepth.size() > row.depth()) {
                this.lastAtDepth.remove(this.lastAtDepth.size() - 1);
                this.lastKeysAtDepth.remove(this.lastKeysAtDepth.size() - 1);
                this.childCountAtDepth.remove(this.childCountAtDepth.size() - 1);
            }
            var parent = row.depth() > 0 && this.lastAtDepth.size() == row.depth()
                    ? this.lastAtDepth.get(row.depth() - 1) : null;
            String parentKey = row.depth() > 0 && this.lastKeysAtDepth.size() == row.depth()
                    ? this.lastKeysAtDepth.get(row.depth() - 1) : null;
            // 身份键（一次算好，节点全部交互语义统一消费）——计算收敛 rowKey 单一权威
            //（预遍历与主遍历共用，见 countDirectChildren）
            String key = rowKey(row, parentKey);
            // 父为多配方 hub（recipeId 空）时，本节点就是一条可点选的配方分支；
            // 配方节点（label 非空且带机器列表）的父物品始终可点选——点机器图标为父物品选用该机器。
            // 注意材料叶子（流体/化学品）虽然 label 非空但没有机器列表，不得给点选标记；
            // 材料父节点的机器行/配方行照常给点选标记——父键 = 父行身份键（选择记忆同构）
            String pickParent = null;
            if ("x".equals(row.fn()) && parentKey != null) {
                pickParent = parentKey;   // 展开节点（S-52）：点击目标 = 父 hub 物品
            } else if (row.branchRecipe() != null && parent != null
                    && !"r".equals(row.fn())
                    && !parent.truncated() && !parent.cycle() && !parent.blacklisted()
                    && (parent.recipeId() == null || !row.machines().isEmpty())) {
                pickParent = parentKey;
            }
            // 配方节点：优先用查看器分类的标题（本地化机器名）+ 工作台位图标；
            // 查询失败时沿用服务端随树带来的静态标签；
            // 服务端给了"类型同名物品"兜底图标（见 Candidate.methodInfo）但查看器查不到
            // 该分类时（典型：纯 JEI 环境的 AE2），用该物品的本地化悬浮名当机器名
            ItemStack entryStack = row.stack();
            String entryLabel = row.label();
            if (!entryLabel.isEmpty() && row.recipeId() != null) {
                var display = RecipeBrowsers.byRecipe(row.recipeId(), "");
                if (display != null) {
                    entryLabel = display.title();
                    if (display.icon() != null && !display.icon().isEmpty()) {
                        entryStack = display.icon();
                    }
                } else if (!entryStack.isEmpty()) {
                    entryLabel = entryStack.getHoverName().getString();
                }
            }
            // 通用机器行回退名"机器"的客户端本地化（服务端下发中文原文作回退；翻译键
            // 缺失时保留原文——与"服务端 label 仅作无翻译时的兜底显示"的迁移约定一致）。
            // 展开节点的本地化已随 S-52 客户端化移入 expandEntry（服务端不再下发 fn="x" 行）
            if ("机器".equals(entryLabel)
                    && I18n.exists("gui.ae2intelligence.machine_generic")) {
                entryLabel = I18n.get("gui.ae2intelligence.machine_generic");
            }
            // 选择锁定标记（点击 = 恢复全展开）：按身份键查 #sel 选择记忆（物品/材料同格式）
            boolean locked = this.recipeSelections.containsKey(key);
            // 节点种类：行数据 + 选择记忆 + 子行结构（DFS 序下一行深度 +1 即有子行）
            boolean hasChildren = index + 1 < this.rows.size()
                    && this.rows.get(index + 1).depth() == row.depth() + 1;
            var kind = NodeKind.of(row, locked, hasChildren);
            // 本行在其父下的兄弟序号（首行子数 0 → 序号 1）；展开节点用它得出
            // 可见分支数 = 序号 - 1（自身是末位的展开节点）
            int siblingOrdinal = 1;
            if (row.depth() > 0) {
                siblingOrdinal = this.childCountAtDepth.get(row.depth() - 1) + 1;
                this.childCountAtDepth.set(row.depth() - 1, siblingOrdinal);
            }
            // S-52 分页（count 判定）：父键分支总数 > 首页时——超页分支连同子树跳过
            //（不入栈不发射）；保留到最后一条时挂起展开节点（其子树走完、深度回落后
            // 发射；全显时 amount=0 收起态）；分支深度/身份/子树边界全部来自当前
            // 遍历上下文，无独立坐标可错
            // S-52 分页只作用于"分支"类父子关系（父=物品 hub/材料节点，子=分支配方/
            // 机器行）；父=配方/机器行时子行全是<b>材料</b>——材料是配方的完整输入清单，
            // 砍掉再挂"再展开"节点只会挡视线（2026-10-22 用户实锤"一个物品底下多个材料
            // 为什么也分页？注意是材料不是分支配方"；材料还按格数展开，>5 格的配方
            // 几乎必触发误伤）
            if (parentKey != null && !isMethodRow(parent)) {
                int total = this.branchTotal.getOrDefault(parentKey, 0);
                if (total > BRANCH_PAGE) {
                    int page = Math.min(total,
                            Math.max(BRANCH_PAGE, this.branchPages.getOrDefault(parentKey, BRANCH_PAGE)));
                    if (siblingOrdinal > page) {
                        this.skipDeeperThan = row.depth();
                        return;   // 超页分支：连同子树跳过（栈不动——深度栈从未见过它）
                    }
                    if (siblingOrdinal == Math.min(page, total)) {
                        this.expandDepth = row.depth();
                        this.expandParent = parentKey;
                        this.expandTotal = total;
                        this.expandKept = Math.min(page, total);
                        this.expandPending = true;
                    }
                }
            }
            var slots = machineSlots(row, pickParent, this.recipeSelections, this.machineChoices,
                    this.machineBlacklist);
            // 机器行槽全被拉黑（S-20 2026-12-13：键=机器物品 id，配方槽+工作台位槽都
            // 按图标过滤）→ 该配方没有可用机器，整枝跳过（配方行+材料子树），复用
            // S-52 的跳行机制。父 hub 的分支计数是服务端算的（含被跳行），极端时计数
            // 虚高——可接受的近似
            if (isMethodRow(row) && slots.isEmpty()) {
                this.skipDeeperThan = row.depth();
                return;
            }
            this.entries.add(new TreeGraph.Seed<>(row.depth(), new SmartNodeData(row.depth(), entryStack,
                    row.branchRecipe(), row.recipeId(), row.truncated(), row.cycle(), row.blacklisted(),
                    row.inputsSummary(), row.amount(), pickParent,
                    locked, row.processing(),
                    row.patternCovered(), row.patternCollapsed(), entryLabel,
                    slots,
                    row.material(), row.fn(),
                    parent != null && parent.recipeId() != null,
                    "x".equals(row.fn()) ? siblingOrdinal - 1 : 0,
                    key, kind, row.branchGroups())));
            this.lastAtDepth.add(row);
            this.lastKeysAtDepth.add(key);
            this.childCountAtDepth.add(0);
        }
    }

    /**
     * 预遍历：按父键数直接子行数（主遍历的分页 count 判定源）。键计算与主遍历共用
     * {@link #rowKey}（同一权威——两遍对同一行必须得出同一身份键）。
     * 父=配方/机器行（isMethodRow）时<b>不计数</b>——其子行全是材料，材料不参与
     * S-52 分页（2026-10-22 定稿，见主循环同款守卫）
     */
    private static java.util.Map<String, Integer> countDirectChildren(List<TreeData.Row> rows) {
        var counts = new java.util.HashMap<String, Integer>();
        var keyStack = new ArrayList<String>();
        var rowStack = new ArrayList<TreeData.Row>();
        for (var row : rows) {
            while (keyStack.size() > row.depth()) {
                keyStack.remove(keyStack.size() - 1);
                rowStack.remove(rowStack.size() - 1);
            }
            String parentKey = row.depth() > 0 && keyStack.size() == row.depth()
                    ? keyStack.get(row.depth() - 1) : null;
            TreeData.Row parentRow = row.depth() > 0 && rowStack.size() == row.depth()
                    ? rowStack.get(rowStack.size() - 1) : null;
            if (parentKey != null && !isMethodRow(parentRow)) {
                counts.merge(parentKey, 1, Integer::sum);
            }
            keyStack.add(rowKey(row, parentKey));
            rowStack.add(row);
        }
        return counts;
    }

    /** 配方/机器行（label 非空且带机器列表）——材料叶子 label 非空但 machines 恒空，不误伤 */
    private static boolean isMethodRow(TreeData.Row row) {
        return row != null && !row.label().isEmpty() && !row.machines().isEmpty();
    }

    /**
     * 行身份键（一次算好，节点全部交互语义统一消费；预遍历/主遍历共用）：
     * 物品 = 物品 id，材料 = 材料键，机器行 = 父键#配方id（机器行无物品图标，裸物品
     * id 全是 minecraft:air 会互相撞——跨树重建按身份找回展开目标时必须唯一）
     */
    private static String rowKey(TreeData.Row row, @Nullable String parentKey) {
        String itemId = BuiltInRegistries.ITEM.getKey(row.stack().getItem()).toString();
        if (!row.material().isEmpty()) {
            var spec = io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.parse(row.material());
            return spec != null ? spec.truncationKey() : itemId;
        }
        if (!row.label().isEmpty() && !row.machines().isEmpty() && row.recipeId() != null
                && parentKey != null) {
            return parentKey + "#" + row.recipeId();
        }
        if ("x".equals(row.fn()) && parentKey != null) {
            return parentKey + "#expand";
        }
        return itemId;
    }

    /** S-52 分页首页/步进（客户端视图态的单一权威；服务端分页拆除后自持，2026-09-19） */
    public static final int BRANCH_PAGE = 5;
    public static final int BRANCH_STEP = 5;

    /** 合成展开节点条目（S-52）：方框+像素角标同服务端时代的观感；label 走本地化，
     *  翻译缺失回退中文原文（与服务端 label 兜底同约定） */
    private static TreeGraph.Seed<SmartNodeData> expandEntry(int depth, String parentKey,
                                                             int remaining, int shown) {
        String labelKey = remaining > 0
                ? "tooltip.ae2intelligence.tree.expand_more"
                : "tooltip.ae2intelligence.tree.all_branches_shown";
        String label = I18n.exists(labelKey) ? I18n.get(labelKey, remaining)
                : (remaining > 0 ? "…还有 " + remaining + " 条配方" : "已显示全部分支");
        return new TreeGraph.Seed<>(depth, new SmartNodeData(depth, ItemStack.EMPTY,
                null, null, false, false, false, "", remaining, parentKey,
                false, false, false, false, label,
                List.of(), "", "x",
                false, shown, parentKey + "#expand", NodeKind.EXPAND, 0));
    }

    /** 机器槽：同材料组合的全部可用机器。图标/名称优先查看器分类（工作台位），
     * 查不到时用服务端兜底图标 + 图标物品的本地化名；选中态按选择记忆。
     * 末尾并入该查看器分类的其它工作台位（同类别还有哪些机器能跑，见方法尾部） */
    private static List<MachineSlot> machineSlots(TreeData.Row row, @Nullable String pickParent,
                                                  Map<String, String> recipeSelections,
                                                  Map<String, String> machineChoices,
                                                  java.util.Set<String> machineBlacklist) {
        var slots = new ArrayList<MachineSlot>();
        if (row.label().isEmpty() || row.machines().isEmpty()) {
            return slots;
        }
        String selectedRecipe = pickParent != null ? recipeSelections.get(pickParent) : null;
        // 机器级选择（同配方下"用哪台机器"）；null = 玩家未指定机器，退回配方级高亮
        String chosenMachine = pickParent != null ? machineChoices.get(pickParent) : null;
        // 唯一机器 = 默认选用（树本就按它展开），不需要玩家手动选择
        boolean onlyMachine = row.machines().size() == 1;
        // 图标物品去重：同一条配方可能被查看器登记在多个分类下（收割的稳定键含 category，
        // 分类不同→两条外部候选→两个机器引用），但它们解析出的工作台位图标相同——
        // 对玩家就是同一台机器，重复槽只会造成"两个工作台"的困惑。保留首个引用，
        // 若被并掉的引用才是选中态，则把保留槽翻成选中（同一台机器，选择不该丢）。
        var slotByIcon = new java.util.HashMap<net.minecraft.world.item.Item, Integer>();
        // 本行涉及的全部查看器类别（同组可能跨类别：熔炼+高炉同材料成组），
        // 工作台位要按全部类别并查，不能只看首选配方那一个
        var categoryIds = new java.util.LinkedHashSet<ResourceLocation>();
        for (String ref : row.machines()) {
            // 机器引用格式 "配方id@类型uid@兜底图标id"（见 RecipeTreeResolver.methodNode）
            String[] seg = ref.split("@", 3);
            var machineId = ResourceLocation.tryParse(seg[0]);
            if (machineId == null) {
                continue;
            }
            String typeUid = seg.length > 1 ? seg[1] : "";
            String iconId = seg.length > 2 ? seg[2] : "";
            var categoryId = RecipeBrowsers.categoryIdOf(machineId, typeUid);
            // 合成类别（S-45）：CraftingRecipe 编码为合成样板，机器就是工作台本身
            //（已是本行配方节点图标）——查看器把合成器/分子装配室等催化剂也登记进该类别，
            // 并入只会造成"合成配方却有多台机器"的困惑，该类别不进工作台位并查
            if (categoryId != null && !CRAFTING_CATEGORIES.contains(categoryId)) {
                categoryIds.add(categoryId);
            }
            var display = RecipeBrowsers.byRecipe(machineId, typeUid);
            ItemStack icon = display != null && display.icon() != null && !display.icon().isEmpty()
                    ? display.icon() : ItemStack.EMPTY;
            String name = display != null ? display.title() : null;
            if (icon.isEmpty()) {
                icon = fallbackIcon(iconId);
                if (name == null && !icon.isEmpty()) {
                    name = icon.getHoverName().getString();
                }
            }
            if (name == null) {
                name = machineId.getPath();
            }
            // 机器黑名单（S-20 2026-12-13 改版：键=机器物品 id）：拉黑机器后它的配方槽
            // 一起消失（查看器分类图标/类型同名物品即机器本体）；行内还有别的机器则
            // 分支保留——拉黑的是机器不是配方
            if (!icon.isEmpty() && machineBlacklist.contains(
                    BuiltInRegistries.ITEM.getKey(icon.getItem()).toString())) {
                continue;
            }
            // 选中规则（优先级从高到低）：玩家显式选择的机器 > 唯一机器默认选中 /
            // 配方选择命中配方槽（分支选择的反馈）。显式选择必须最优先——否则单配方
            // 行里"唯一机器"常亮会盖掉玩家点选的其它工作台位机器
            boolean selected = machineId.toString().equals(chosenMachine)
                    || (chosenMachine == null
                        && (onlyMachine || machineId.toString().equals(selectedRecipe)));
            if (!icon.isEmpty()) {
                Integer existing = slotByIcon.get(icon.getItem());
                if (existing != null) {
                    if (selected) {
                        var kept = slots.get(existing);
                        slots.set(existing, new MachineSlot(kept.recipeId(), kept.key(),
                                kept.icon(), kept.name(), true));
                    }
                    continue;
                }
                slotByIcon.put(icon.getItem(), slots.size());
            }
            slots.add(new MachineSlot(machineId, machineId.toString(), icon, name, selected));
        }
        appendWorkstations(slots, row, categoryIds, chosenMachine, machineBlacklist);
        appendMegaBulkMachine(slots, row, machineBlacklist);
        return slots;
    }

    /**
     * 并入本行"全部"类别的工作台位：有些机器不是独立配方条目（如通用机械的通电熔炉
     * 对原版熔炼配方是运行时包装），配方分组模型看不见它们，但查看器把它们登记为
     * 分类别的工作台位。必须遍历全部类别——同组可跨类别（粗铁→铁锭的熔炼+高炉同材料
     * 成组，而模组熔炉只登记在熔炼类别下，只查首选配方的类别会在选中高炉配方后
     * 丢掉全部模组机器）。图标物品已出现的跳过。
     */
    private static void appendWorkstations(List<MachineSlot> slots,
                                           TreeData.Row row, java.util.Set<ResourceLocation> categoryIds,
                                           @Nullable String chosenMachine,
                                           java.util.Set<String> machineBlacklist) {
        if (slots.isEmpty() || row.recipeId() == null || categoryIds.isEmpty()) {
            return;
        }
        var shownItems = new java.util.HashSet<net.minecraft.world.item.Item>();
        for (var slot : slots) {
            if (!slot.icon().isEmpty()) {
                shownItems.add(slot.icon().getItem());
            }
        }
        for (var categoryId : categoryIds) {
            for (ItemStack workstation : RecipeBrowsers.workstationIcons(categoryId)) {
                if (workstation.isEmpty() || shownItems.contains(workstation.getItem())) {
                    continue;
                }
                shownItems.add(workstation.getItem());
                String key = net.minecraft.core.registries.BuiltInRegistries.ITEM
                        .getKey(workstation.getItem()).toString();
                // 机器黑名单（TREE_SPEC S-20）：服务端候选已过滤，查看器附加的工作台位在此过滤
                if (machineBlacklist.contains(key)) {
                    continue;
                }
                slots.add(new MachineSlot(row.recipeId(), key, workstation,
                        workstation.getHoverName().getString(), key.equals(chosenMachine)));
            }
        }
    }

    /**
     * MEGA 大宗压缩联动（2026-10-22 用户定稿"兼容一下 mega"，见 MegaCompatibility）：
     * 产物为压缩链非基础档变体（红石块这类）且材料摘要含低档位来源物品的配方行，并入
     * "大宗存储元件"机器位——大宗压缩是 MEGA 的运行时服务（无配方无查看器条目），这是
     * 同一 9x 转换的"无工作台自动执行方"的可见化。点击可选作机器（合成样板投放不看
     * 机器清单，语义无害）；图标已出现（工作台位同图标等）不重复；机器黑名单照常过滤。
     */
    private static void appendMegaBulkMachine(List<MachineSlot> slots, TreeData.Row row,
                                              java.util.Set<String> machineBlacklist) {
        var icon = io.github.madoka520.ae2intelligence.compat.MegaCompatibility.bulkCellIcon();
        if (icon.isEmpty()) {
            return;   // megacells 不在场
        }
        for (MachineSlot slot : slots) {
            if (!slot.icon().isEmpty() && slot.icon().getItem() == icon.getItem()) {
                return;   // 图标去重（slotByIcon 同口径）
            }
        }
        String sourceId = io.github.madoka520.ae2intelligence.compat.MegaCompatibility
                .bulkSourceId(row.stack().getItem());
        if (sourceId == null || !row.inputsSummary().contains(sourceId)) {
            return;   // 不在压缩链 / 材料摘要不含低档位来源（同产物的无关行不误并入）
        }
        String key = "megacells:bulk_item_cell";
        if (machineBlacklist.contains(key)) {
            return;
        }
        slots.add(new MachineSlot(row.recipeId(), key, icon,
                icon.getHoverName().getString(), false));
    }

    /** 服务端兜底图标物品（查看器查不到该机器的分类时用）；未注册/缺失返回 EMPTY */
    private static ItemStack fallbackIcon(String iconId) {
        var rl = ResourceLocation.tryParse(iconId);
        if (rl == null) {
            return ItemStack.EMPTY;
        }
        var item = BuiltInRegistries.ITEM.get(rl);
        return item == net.minecraft.world.item.Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }
}

package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.client.gui.browser.RecipeBrowsers;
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
        var entries = new ArrayList<TreeGraph.Seed<SmartNodeData>>();
        // 深度栈找父行：行按 DFS 序排列，最近一条 depth-1 的行即父行（键栈并行携带父行身份键）
        var lastAtDepth = new ArrayList<TreeData.Row>();
        var lastKeysAtDepth = new ArrayList<String>();
        // 与深度栈同长的"各栈行已记录子行数"：本行的兄弟序号 = 父行已记录子行数 + 1
        // （行序 DFS，兄弟行之间隔着各自子树，只能按父计数不能数相邻行）——
        // 供展开节点算"当前可见分支数"（tooltip 判定收起提示，2026-09-18）
        var childCountAtDepth = new ArrayList<Integer>();
        for (int index = 0; index < rows.size(); index++) {
            var row = rows.get(index);
            while (lastAtDepth.size() > row.depth()) {
                lastAtDepth.remove(lastAtDepth.size() - 1);
                lastKeysAtDepth.remove(lastKeysAtDepth.size() - 1);
                childCountAtDepth.remove(childCountAtDepth.size() - 1);
            }
            var parent = row.depth() > 0 && lastAtDepth.size() == row.depth()
                    ? lastAtDepth.get(row.depth() - 1) : null;
            String parentKey = row.depth() > 0 && lastKeysAtDepth.size() == row.depth()
                    ? lastKeysAtDepth.get(row.depth() - 1) : null;
            // 身份键（一次算好，节点全部交互语义统一消费）：物品 = 物品 id，材料 = 材料键，
            // 机器行 = 父键#配方id（机器行无物品图标，裸物品 id 全是 minecraft:air 会互相撞——
            // 跨树重建按身份找回展开目标时必须唯一）
            String itemId = BuiltInRegistries.ITEM.getKey(row.stack().getItem()).toString();
            String key = itemId;
            if (!row.material().isEmpty()) {
                var spec = io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.parse(row.material());
                key = spec != null ? spec.truncationKey() : itemId;
            } else if (!row.label().isEmpty() && !row.machines().isEmpty() && row.recipeId() != null
                    && parentKey != null) {
                key = parentKey + "#" + row.recipeId();
            } else if ("x".equals(row.fn()) && parentKey != null) {
                key = parentKey + "#expand";   // 展开节点：stack 恒空（air 会撞），按父键唯一
            }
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
            boolean locked = recipeSelections.containsKey(key);
            // 节点种类：行数据 + 选择记忆 + 子行结构（DFS 序下一行深度 +1 即有子行）
            boolean hasChildren = index + 1 < rows.size() && rows.get(index + 1).depth() == row.depth() + 1;
            var kind = NodeKind.of(row, locked, hasChildren);
            // 本行在其父下的兄弟序号（首行子数 0 → 序号 1）；展开节点用它得出
            // 可见分支数 = 序号 - 1（自身是末位的展开节点）
            int siblingOrdinal = 1;
            if (row.depth() > 0) {
                siblingOrdinal = childCountAtDepth.get(row.depth() - 1) + 1;
                childCountAtDepth.set(row.depth() - 1, siblingOrdinal);
            }
            entries.add(new TreeGraph.Seed<>(row.depth(), new SmartNodeData(row.depth(), entryStack,
                    row.branchRecipe(), row.recipeId(), row.truncated(), row.cycle(), row.blacklisted(),
                    row.inputsSummary(), row.amount(), pickParent,
                    locked, row.processing(),
                    row.patternCovered(), row.patternCollapsed(), entryLabel,
                    machineSlots(row, pickParent, recipeSelections, machineChoices, machineBlacklist),
                    row.material(), row.fn(),
                    parent != null && parent.recipeId() != null,
                    "x".equals(row.fn()) ? siblingOrdinal - 1 : 0,
                    key, kind)));
            lastAtDepth.add(row);
            lastKeysAtDepth.add(key);
            childCountAtDepth.add(0);
        }
        paginateEntries(entries, branchPages);
        return entries;
    }

    /** S-52 分页首页/步进（客户端视图态的单一权威；服务端分页拆除后自持，2026-09-19） */
    public static final int BRANCH_PAGE = 5;
    public static final int BRANCH_STEP = 5;

    /**
     * 行级分页（在已组装的条目序列上后处理）：同父连续的直接子行 = 该 hub 的分支行——
     * 超过 branchPages[父键]（默认首页 5）的分支<b>连同各自子树</b>从序列剔除，末位
     * 合成展开节点（EXPAND，amount=剩余数；全显超页时 amount=0 收起态按钮常驻）。
     * 条目按 DFS 序排列，"子树"= 从分支行起深度大于它的连续段
     */
    private static void paginateEntries(List<TreeGraph.Seed<SmartNodeData>> entries,
                                        Map<String, Integer> branchPages) {
        // 第一遍：按父键收集直接子行下标（连续子行属于同一父——DFS 序保证）
        var childrenOf = new java.util.LinkedHashMap<String, java.util.List<Integer>>();
        var parentKeyOf = new java.util.HashMap<Integer, String>();   // 下标 → 父键
        var keyStack = new ArrayList<String>();
        for (int i = 0; i < entries.size(); i++) {
            var seed = entries.get(i);
            while (keyStack.size() > seed.depth()) {
                keyStack.remove(keyStack.size() - 1);
            }
            if (seed.depth() > 0 && !keyStack.isEmpty()) {
                String parentKey = keyStack.get(keyStack.size() - 1);
                childrenOf.computeIfAbsent(parentKey, k -> new ArrayList<>()).add(i);
                parentKeyOf.put(i, parentKey);
            }
            keyStack.add(((SmartNodeData) seed.data()).key());
        }
        // 第二遍：超页的父键 → 剔除超限分支子树 + 插入展开节点。倒序删除保下标有效
        var toRemove = new java.util.TreeSet<Integer>(java.util.Collections.reverseOrder());
        var insertAfter = new java.util.HashMap<Integer, TreeGraph.Seed<SmartNodeData>>();
        for (var e : childrenOf.entrySet()) {
            String hubKey = e.getKey();
            var childIdx = e.getValue();
            if (childIdx.size() <= BRANCH_PAGE) {
                continue;
            }
            int page = Math.min(childIdx.size(),
                    Math.max(BRANCH_PAGE, branchPages.getOrDefault(hubKey, BRANCH_PAGE)));
            if (page >= childIdx.size()) {
                // 全部可见（≥总分支数）：按钮常驻作收起入口（amount=0）。插入位 =
                // 末位分支的整棵子树之后；<b>深度 = 分支行的深度</b>（曾误取子树末位
                // 行的深度——最深行的 d 使展开节点被深度栈挂进子树里，跑到配方下面，
                // 2026-09-19 用户实锤第二发）
                int lastBranch = childIdx.get(childIdx.size() - 1);
                insertAfter.put(subtreeEnd(entries, lastBranch),
                        expandEntry(entries.get(lastBranch).depth(), hubKey, 0, page));
                continue;
            }
            for (int k = page; k < childIdx.size(); k++) {
                int start = childIdx.get(k);
                int depth = entries.get(start).depth();
                toRemove.add(start);
                for (int j = start + 1; j < entries.size() && entries.get(j).depth() > depth; j++) {
                    toRemove.add(j);   // 分支连同子树
                }
            }
            // 展开节点插在最后保留分支的<b>整棵子树</b>之后（同为深度 d 的兄弟行）：
            // 插在分支行本身后面 = 材料行（d+1）紧跟展开节点（d）被深度栈认作其子
            insertAfter.put(subtreeEnd(entries, childIdx.get(page - 1)),
                    expandEntry(entries.get(childIdx.get(page - 1)).depth(),
                            hubKey, childIdx.size() - page, page));
        }
        if (toRemove.isEmpty() && insertAfter.isEmpty()) {
            return;
        }
        var result = new ArrayList<TreeGraph.Seed<SmartNodeData>>(entries.size());
        for (int i = 0; i < entries.size(); i++) {
            if (!toRemove.contains(i)) {
                result.add(entries.get(i));
            }
            var extra = insertAfter.get(i);
            if (extra != null) {
                result.add(extra);
            }
        }
        entries.clear();
        entries.addAll(result);
    }

    /**
     * 条目子树的末位下标：从 start 起（含）向后扫到深度回落为止（DFS 序）——
     * 展开/收起节点的合法插入位 = 最后保留分支子树的末位之后（兄弟行位）
     */
    private static int subtreeEnd(List<TreeGraph.Seed<SmartNodeData>> entries, int start) {
        int depth = entries.get(start).depth();
        int j = start;
        while (j + 1 < entries.size() && entries.get(j + 1).depth() > depth) {
            j++;
        }
        return j;
    }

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
                false, shown, parentKey + "#expand", NodeKind.EXPAND));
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

package io.github.madoka520.ae2intelligence.parts;

import appeng.api.networking.IGridNode;
import appeng.helpers.patternprovider.PatternContainer;
import appeng.parts.reporting.PatternAccessTerminalPart;
import io.github.madoka520.ae2intelligence.crafting.MaterialRecipeDef;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory;
import io.github.madoka520.ae2intelligence.crafting.TreeData;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 智能样板管理终端的部件本体。
 * <p>
 * 继承 AE2 的样板管理终端部件（模型/配置/联动行为原版同款）。右键打开本模组的
 * <b>按模组分区的样板森林</b>：网络里每条样板的产物物品，在其所属模组分区下展开
 * 一棵<b>与编码终端同逻辑</b>的合成树（同一 resolver/全局记忆/函数折叠/收割暂存，
 * 视图只读——无截断/黑名单叠加，机器分支靠客户端收割闭包补充）。
 */
public class PartSmartPatternAccessTerminal extends PatternAccessTerminalPart implements SmartTreeHost {

    /** 去重后的样板目标物品数上限（每物品一棵树；超限截断并告警） */
    private static final int MAX_TARGETS = 96;
    /** 森林总行数上限（节点行累计，防成熟网络把协议打爆） */
    private static final int MAX_FOREST_ROWS = 6000;

    /** 收割暂存（与编码终端同构；会话级不落盘，客户端收割闭包经 SmartTreeHost 合并） */
    private final Map<Item, List<RecipeTreeResolver.ExternalRecipe>> externalRecipes = new LinkedHashMap<>();
    private final Map<String, Map<String, List<MaterialRecipeDef>>> materialRecipes = new LinkedHashMap<>();

    /** AE2 部件框架要求的构造（PartItem 工厂创建部件实例时调用） */
    public PartSmartPatternAccessTerminal(appeng.api.parts.IPartItem<?> partItem) {
        super(partItem);
    }

    /** 玩家空手右键部件（服务端）：打开样板管理界面并推送样板森林 */
    @Override
    public boolean onUseWithoutItem(Player player, Vec3 pos) {
        if (player instanceof ServerPlayer serverPlayer) {
            var tile = this.getHost().getBlockEntity();
            PacketDistributor.sendToPlayer(serverPlayer, new SmartTreeNetwork.OpenPatternManager(
                    tile.getBlockPos(), this.getSide()));
            this.sendPatternForest(serverPlayer);
        }
        return true;
    }

    // ---------- SmartTreeHost ----------

    @Override
    public Map<Item, List<RecipeTreeResolver.ExternalRecipe>> externalRecipes() {
        return this.externalRecipes;
    }

    @Override
    public Map<String, Map<String, List<MaterialRecipeDef>>> materialRecipes() {
        return this.materialRecipes;
    }

    @Override
    public void resendTree(ServerPlayer player) {
        this.sendPatternForest(player);
    }

    // ---------- 森林构建与推送 ----------

    /** 构建"按模组分区的样板森林"并分块推送（打开/收割合并/刷新共用） */
    public void sendPatternForest(ServerPlayer player) {
        String forest = this.serializeForest();
        if (forest.isEmpty()) {
            PacketDistributor.sendToPlayer(player, new SmartTreeNetwork.PatternList(
                    this.getHost().getBlockEntity().getBlockPos(), this.getSide(), "", true));
            return;
        }
        SmartTreeNetwork.sendPatternForest(player, this.getHost().getBlockEntity().getBlockPos(),
                this.getSide(), forest);
    }

    /**
     * 构建<b>样板关系森林</b>：每个有样板的产物物品一棵树，子节点 = 其样板的输入中
     * <b>同样有样板</b>的物品（没有样板的材料一律不显示，用户定稿），逐层递归；
     * 祖先路径上的重复按环处理（蓝色叶子）。分区按产物模组，目标数与行数超限截断。
     */
    private String serializeForest() {
        var level = this.getLevel();
        if (level == null || level.isClientSide()) {
            return "";
        }
        Map<Item, List<appeng.api.crafting.IPatternDetails>> patterns =
                collectPatterns(this.getMainNode().getNode(), level);
        if (patterns.isEmpty()) {
            return "";
        }
        // 顶层目标 = 没有被任何样板引用为输入的物品（被引用者已出现在引用链内，
        // 再单独成树会重复出现——"两个工作台"实锤：工作台既是终端样板输入又有自己的样板）。
        // 全部互相引用（纯环）时退化为全部成树，环叶子防无限递归
        var referencedInputs = new java.util.HashSet<Item>();
        for (var detailsList : patterns.values()) {
            for (var details : detailsList) {
                for (var input : details.getInputs()) {
                    var possible = input.getPossibleInputs();
                    if (possible.length > 0 && possible[0].what() instanceof appeng.api.stacks.AEItemKey inputKey
                            && patterns.containsKey(inputKey.getItem())) {
                        referencedInputs.add(inputKey.getItem());
                    }
                }
            }
        }
        var topTargets = new java.util.LinkedHashSet<Item>(patterns.keySet());
        topTargets.removeAll(referencedInputs);
        if (topTargets.isEmpty()) {
            topTargets.addAll(patterns.keySet());   // 纯环：全部成树（环叶子兜底）
        }
        // 按模组分区聚合目标（TreeMap：分区按 mod id 排序，稳定输出）
        Map<String, List<Item>> byMod = new TreeMap<>();
        for (Item target : topTargets) {
            byMod.computeIfAbsent(BuiltInRegistries.ITEM.getKey(target).getNamespace(),
                    k -> new ArrayList<>()).add(target);
        }
        var groups = new ArrayList<TreeData.ForestGroup>();
        int rows = 0;
        for (var entry : byMod.entrySet()) {
            for (Item target : entry.getValue()) {
                if (groups.size() >= MAX_TARGETS || rows >= MAX_FOREST_ROWS) {
                    io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.warn(
                            "[样板管理] 森林超过上限（目标 {} / 行 {}），截断", MAX_TARGETS, MAX_FOREST_ROWS);
                    return TreeData.encodeForest(groups);
                }
                var root = buildPatternTree(target, patterns, new java.util.LinkedHashSet<>());
                rows += countNodes(root);
                String title = ModList.get().getModContainerById(entry.getKey())
                        .map(c -> c.getModInfo().getDisplayName()).orElse(entry.getKey());
                groups.add(new TreeData.ForestGroup(title, root, List.of()));
            }
        }
        for (var group : groups) {
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.info(
                    "[样板管理] 分区 {} 顶级 {} 树结构 {}",
                    group.title(), BuiltInRegistries.ITEM.getKey(group.tree().output.getItem()),
                    dumpTree(group.tree()));
        }
        var forest = TreeData.encodeForest(groups);
        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.info(
                "[样板管理] 森林原文: {}", forest.replace(String.valueOf((char) 10), "|"));
        return forest;
    }

    /**
     * 递归构建样板关系树：节点 = 有样板的物品（绿色样板节点）；子节点 = 该物品全部
     * 样板的物品输入中同样有样板的（去重、跳过自身与无样板材料）；祖先路径上的
     * 重复输出为环叶子（防 A→B→A 无限递归）。
     */
    private RecipeTreeResolver.Node buildPatternTree(Item target,
                                                     Map<Item, List<appeng.api.crafting.IPatternDetails>> patterns,
                                                     java.util.Set<Item> path) {
        var node = TreeData.patternNode(target, false);
        path.add(target);
        var seenChildren = new java.util.LinkedHashSet<Item>();
        for (var details : patterns.get(target)) {
            for (var input : details.getInputs()) {
                var possible = input.getPossibleInputs();
                if (possible.length == 0 || !(possible[0].what() instanceof appeng.api.stacks.AEItemKey inputKey)) {
                    continue;   // 流体/化学品等非物品输入不进样板图
                }
                Item inputItem = inputKey.getItem();
                // 没有样板的材料一律不显示（用户定稿）；自身与同层重复子节点去重
                if (inputItem == target || !patterns.containsKey(inputItem) || !seenChildren.add(inputItem)) {
                    continue;
                }
                if (path.contains(inputItem)) {
                    node.children.add(TreeData.patternNode(inputItem, true));   // 环叶子
                    continue;
                }
                node.children.add(this.buildPatternTree(inputItem, patterns, path));
            }
        }
        path.remove(target);
        return node;
    }

    /**
     * 枚举网格全部样板容器（与原版样板管理终端同口径：可见性过滤），解码每条样板
     * 按<b>主产物物品</b>分组（同产物多样板合并为一个目标的输入并集）。
     */
    private static Map<Item, List<appeng.api.crafting.IPatternDetails>> collectPatterns(
            IGridNode node, net.minecraft.world.level.Level level) {
        // 按物品 id 排序的 TreeMap：森林内目标顺序稳定
        Map<Item, List<appeng.api.crafting.IPatternDetails>> patterns = new TreeMap<>(
                (a, b) -> BuiltInRegistries.ITEM.getKey(a).compareTo(BuiltInRegistries.ITEM.getKey(b)));
        if (node == null || node.getGrid() == null) {
            return patterns;
        }
        var grid = node.getGrid();
        for (Class<?> machineClass : grid.getMachineClasses()) {
            if (!PatternContainer.class.isAssignableFrom(machineClass)) {
                continue;
            }
            for (var machine : grid.getMachines(machineClass)) {
                if (!(machine instanceof PatternContainer container) || !container.isVisibleInTerminal()) {
                    continue;
                }
                var inv = container.getTerminalPatternInventory();
                for (int slot = 0; slot < inv.size(); slot++) {
                    ItemStack stack = inv.getStackInSlot(slot);
                    var details = appeng.api.crafting.PatternDetailsHelper.decodePattern(stack, level);
                    if (details == null) {
                        continue;
                    }
                    var output = details.getPrimaryOutput();
                    if (output.what() instanceof appeng.api.stacks.AEItemKey itemKey && output.amount() > 0) {
                        patterns.computeIfAbsent(itemKey.getItem(), k -> new ArrayList<>()).add(details);
                    }
                }
            }
        }
        for (var entry : patterns.entrySet()) {
            var rawInputs = new ArrayList<String>();
            for (var details : entry.getValue()) {
                for (var input : details.getInputs()) {
                    var possible = input.getPossibleInputs();
                    rawInputs.add(possible.length > 0 && possible[0].what() instanceof appeng.api.stacks.AEItemKey k
                            ? BuiltInRegistries.ITEM.getKey(k.getItem()).toString() : "?");
                }
            }
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.info(
                    "[样板管理] 样板数据 {} 共{}条 原始输入 {}",
                    BuiltInRegistries.ITEM.getKey(entry.getKey()), entry.getValue().size(), rawInputs);
        }
        return patterns;
    }

    /** 递归转储树结构（诊断）：item[子...] 嵌套字符串 */
    private static String dumpTree(RecipeTreeResolver.Node node) {
        if (node.children.isEmpty()) {
            return BuiltInRegistries.ITEM.getKey(node.output.getItem()).toString();
        }
        var sb = new StringBuilder(BuiltInRegistries.ITEM.getKey(node.output.getItem()).toString());
        sb.append('[');
        for (var child : node.children) {
            sb.append(dumpTree(child)).append(',');
        }
        sb.append(']');
        return sb.toString();
    }

    /** 子树节点数（含自身；森林行数预算用） */
    private int countNodes(RecipeTreeResolver.Node node) {
        int count = 1;
        for (var child : node.children) {
            count += this.countNodes(child);
        }
        return count;
    }
}

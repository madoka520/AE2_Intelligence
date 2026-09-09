package io.github.madoka520.ae2intelligence.parts;

import appeng.api.networking.IGridNode;
import appeng.helpers.patternprovider.PatternContainer;
import appeng.parts.reporting.PatternAccessTerminalPart;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 智能样板管理终端的部件本体。
 * <p>
 * 继承 AE2 的样板管理终端部件（模型/配置/联动行为原版同款）。右键打开<b>样板关系图</b>：
 * 网络里每条样板的产物物品为节点，其样板的输入中<b>同样有样板</b>的物品连成子节点，
 * 按产物模组分区。服务端只发"边"（父→子，去重后），客户端自建视图——
 * <b>不复用合成树的行协议/节点构建</b>（样板图只是"把有样板的物品连起来"，
 * 曾在行协议链路里出现行复制 bug，推倒重写时整体弃用）。
 */
public class PartSmartPatternAccessTerminal extends PatternAccessTerminalPart implements SmartTreeHost {

    /** 边数上限（超限截断并告警） */
    private static final int MAX_EDGES = 4000;
    /** 单包边数上限 */
    private static final int EDGES_PER_PACKET = 500;

    /** 收割暂存（SmartTreeHost 契约要求；本视图不消费，保持空实现） */
    private final Map<Item, List<io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver.ExternalRecipe>>
            externalRecipes = new LinkedHashMap<>();
    private final Map<String, Map<String, List<io.github.madoka520.ae2intelligence.crafting.MaterialRecipeDef>>>
            materialRecipes = new LinkedHashMap<>();

    /** AE2 部件框架要求的构造（PartItem 工厂创建部件实例时调用） */
    public PartSmartPatternAccessTerminal(appeng.api.parts.IPartItem<?> partItem) {
        super(partItem);
    }

    /** 玩家空手右键部件（服务端）：打开样板管理界面并推送样板关系图 */
    @Override
    public boolean onUseWithoutItem(Player player, Vec3 pos) {
        if (player instanceof ServerPlayer serverPlayer) {
            var tile = this.getHost().getBlockEntity();
            PacketDistributor.sendToPlayer(serverPlayer, new SmartTreeNetwork.OpenPatternManager(
                    tile.getBlockPos(), this.getSide()));
            this.sendPatternGraph(serverPlayer);
        }
        return true;
    }

    @Override
    public Map<Item, List<io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver.ExternalRecipe>> externalRecipes() {
        return this.externalRecipes;
    }

    @Override
    public Map<String, Map<String, List<io.github.madoka520.ae2intelligence.crafting.MaterialRecipeDef>>> materialRecipes() {
        return this.materialRecipes;
    }

    @Override
    public void resendTree(ServerPlayer player) {
        this.sendPatternGraph(player);
    }

    /** 枚举样板 → 产出关系边（去重）→ 分块推送（打开/刷新共用） */
    public void sendPatternGraph(ServerPlayer player) {
        var level = player.serverLevel();
        Map<Item, List<Item>> links = collectLinks(this.getMainNode().getNode(), level);
        var edges = new ArrayList<SmartTreeNetwork.PatternEdge>();
        var seen = new HashSet<String>();
        for (var entry : links.entrySet()) {
            ResourceLocation parentId = BuiltInRegistries.ITEM.getKey(entry.getKey());
            for (Item child : entry.getValue()) {
                ResourceLocation childId = BuiltInRegistries.ITEM.getKey(child);
                if (!seen.add(parentId + ">" + childId)) {
                    continue;
                }
                edges.add(new SmartTreeNetwork.PatternEdge(
                        parentId.getNamespace(), parentId.toString(), childId.toString()));
                if (edges.size() >= MAX_EDGES) {
                    io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.warn(
                            "[样板管理] 边数超过上限 {}，截断", MAX_EDGES);
                    break;
                }
            }
        }
        var pos = this.getHost().getBlockEntity().getBlockPos();
        Direction side = this.getSide();
        if (edges.isEmpty()) {
            PacketDistributor.sendToPlayer(player, new SmartTreeNetwork.PatternGraph(pos, side, true, List.of()));
            return;
        }
        for (int from = 0; from < edges.size(); from += EDGES_PER_PACKET) {
            var chunk = edges.subList(from, Math.min(edges.size(), from + EDGES_PER_PACKET));
            PacketDistributor.sendToPlayer(player, new SmartTreeNetwork.PatternGraph(
                    pos, side, from + EDGES_PER_PACKET >= edges.size(), new ArrayList<>(chunk)));
        }
    }

    /**
     * 枚举网格全部样板容器（与原版样板管理终端同口径：可见性过滤），解码每条样板：
     * 产物 → 其样板的物品输入中<b>同样有样板</b>的（去重、跳过自身）。按物品 id 排序稳定输出。
     */
    private static Map<Item, List<Item>> collectLinks(IGridNode node, net.minecraft.world.level.Level level) {
        Set<Item> patterned = new LinkedHashSet<>();
        Map<Item, List<Item>> links = new TreeMap<>(
                (a, b) -> BuiltInRegistries.ITEM.getKey(a).compareTo(BuiltInRegistries.ITEM.getKey(b)));
        if (node == null || node.getGrid() == null) {
            return links;
        }
        var grid = node.getGrid();
        List<appeng.api.crafting.IPatternDetails> detailsList = new ArrayList<>();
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
                        patterned.add(itemKey.getItem());
                        detailsList.add(details);
                    }
                }
            }
        }
        for (var details : detailsList) {
            Item parent = ((appeng.api.stacks.AEItemKey) details.getPrimaryOutput().what()).getItem();
            var children = links.computeIfAbsent(parent, k -> new ArrayList<>());
            for (var input : details.getInputs()) {
                var possible = input.getPossibleInputs();
                if (possible.length == 0 || !(possible[0].what() instanceof appeng.api.stacks.AEItemKey inKey)) {
                    continue;   // 流体/化学品输入不进物品图
                }
                Item child = inKey.getItem();
                if (child != parent && patterned.contains(child) && !children.contains(child)) {
                    children.add(child);
                }
            }
        }
        return links;
    }
}

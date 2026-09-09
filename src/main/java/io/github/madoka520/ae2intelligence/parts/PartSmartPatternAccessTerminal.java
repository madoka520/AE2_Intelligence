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
     * 枚举网络全部样板容器的样板产物（去重为物品集合），按产物命名空间分组成
     * {@link TreeData.ForestGroup}，每个目标物品用与编码终端同一解析管线展开成树。
     * 全局记忆的配方选择参与解析（玩家在编码终端选过的分支在森林里同样生效）；
     * 截断/黑名单不叠加（总览视图按完整树展示）。总行数超限截断。
     */
    private String serializeForest() {
        var level = this.getLevel();
        if (level == null || level.isClientSide() || level.getServer() == null) {
            return "";
        }
        Set<Item> targets = collectPatternTargets(this.getMainNode().getNode(), level);
        if (targets.isEmpty()) {
            return "";
        }
        // 全局记忆的配方选择（与编码终端同源）；机器黑名单沿用全局
        var effectiveSelections = new LinkedHashMap<Item, ResourceLocation>();
        var effectiveMaterialSelections = new LinkedHashMap<String, ResourceLocation>();
        var memory = SmartTreeMemory.get(level.getServer());
        for (var entry : memory.selectionsView().entrySet()) {
            var recipeId = ResourceLocation.tryParse(entry.getValue());
            if (recipeId == null) {
                continue;
            }
            if (io.github.madoka520.ae2intelligence.crafting.MaterialSpec.isMaterialKey(entry.getKey())) {
                effectiveMaterialSelections.put(entry.getKey(), recipeId);
                continue;
            }
            var itemId = ResourceLocation.tryParse(entry.getKey());
            Item item = itemId == null ? null : BuiltInRegistries.ITEM.get(itemId);
            if (item != null && item != net.minecraft.world.item.Items.AIR) {
                effectiveSelections.put(item, recipeId);
            }
        }
        // 按模组分区聚合目标（TreeMap：分区按 mod id 排序，稳定输出）
        Map<String, List<Item>> byMod = new TreeMap<>();
        for (Item target : targets) {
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
                // multiRecipes 必须可变：resolver 递归中会 putIfAbsent 写缓存
                //（Map.of() 不可变 → 首个多配方物品即 UnsupportedOperationException，实锤空白）；
                // 逐目标隔离异常：单个坏目标跳过不拖垮整片森林
                RecipeTreeResolver.Result resolved;
                try {
                    resolved = RecipeTreeResolver.resolve(
                            level.getServer().getRecipeManager(), level.registryAccess(), target,
                            Set.of(), Set.of(), Set.of(), memory.machineBlacklistView(), Set.of(),
                            effectiveSelections, effectiveMaterialSelections, new LinkedHashMap<>(),
                            this.externalRecipes, this.materialRecipes, RecipeTreeResolver.PatternState.EMPTY);
                } catch (Throwable t) {
                    io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.warn(
                            "[样板管理] 目标 {} 的树解析失败，跳过: {}",
                            BuiltInRegistries.ITEM.getKey(target), t.toString());
                    continue;
                }
                rows += countNodes(resolved.root()) + resolved.definitions().stream()
                        .mapToInt(this::countNodes).sum();
                String title = ModList.get().getModContainerById(entry.getKey())
                        .map(c -> c.getModInfo().getDisplayName()).orElse(entry.getKey());
                groups.add(new TreeData.ForestGroup(title, resolved.root(), resolved.definitions()));
            }
        }
        return TreeData.encodeForest(groups);
    }

    /**
     * 枚举网格全部样板容器（与原版样板管理终端同口径：可见性过滤），
     * 解码每条样板的主产物并去重为物品集合。
     */
    private static Set<Item> collectPatternTargets(IGridNode node, net.minecraft.world.level.Level level) {
        var targets = new LinkedHashSet<Item>();
        if (node == null || node.getGrid() == null) {
            return targets;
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
                        targets.add(itemKey.getItem());
                    }
                }
            }
        }
        return targets;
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

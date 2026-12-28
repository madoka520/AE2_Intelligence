package io.github.madoka520.ae2intelligence.parts;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEItemKey;
import io.github.madoka520.ae2intelligence.config.SmartTreeConfig;
import io.github.madoka520.ae2intelligence.crafting.RecipeNode;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory;
import io.github.madoka520.ae2intelligence.crafting.TreeData;
import io.github.madoka520.ae2intelligence.crafting.records.ResolverResult;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 合成树的纯逻辑层（2026-12-07 无线自持改造从部件类抽出）：序列化/解析/全局记忆合并/
 * 样板状态/存储收集——只吃 {@link TreeTerminalSession} 与 {@link IGrid}，部件与无线
 * 会话两个实现共享一份，杜绝平行复制。
 */
public final class TreeSerialization {

    /** 工具类只放静态成员，禁止实例化 */
    private TreeSerialization() {
    }

    /** 序列化当前树（行格式见 {@link TreeData}，服务端编码/客户端解码共用） */
    public static String serialize(TreeTerminalSession session) {
        var level = session.level();
        String target = session.targetKey();
        if (target == null || level == null || level.isClientSide() || level.getServer() == null) {
            return "";
        }
        var resolved = resolve(session, level);
        // 机器选择（同配方下"用哪台机器"）直接读全局记忆，编码进 #sel 第 4 列
        var memory = SmartTreeMemory.get(level.getServer());
        var machines = memory.machinesView();
        return TreeData.encode(resolved.root(), resolved.definitions(), session.blacklist(),
                memory.machineBlacklistView(),
                resolved.selections(), resolved.materialSelections(), machines);
    }

    /** 一次解析的结果：树 + 独立函数定义组 + 参与解析的生效配方选择（物品与材料两套，#sel 头行用） */
    record ResolvedTree(RecipeNode root, List<RecipeNode> definitions,
                        Map<Item, ResourceLocation> selections,
                        Map<String, ResourceLocation> materialSelections) {
    }

    /**
     * 按"会话自身状态 ∪ 全局记忆/配置"的生效状态解析当前目标树
     * （序列化与测深共用：全局缓存记忆的播种/读取 + 黑名单/模组屏蔽合并 + 解析）。
     */
    private static ResolvedTree resolve(TreeTerminalSession session, Level level) {
        var effectiveSelections = new LinkedHashMap<Item, ResourceLocation>();
        var effectiveMaterialSelections = new LinkedHashMap<String, ResourceLocation>();
        var effectiveTruncations = new HashSet<Item>();
        var effectiveMaterialTruncations = new HashSet<String>();
        applyMemory(level, effectiveSelections, effectiveMaterialSelections,
                effectiveTruncations, effectiveMaterialTruncations);

        // 生效集合 = 会话自身状态 ∪ 全局配置（模组屏蔽 / 物品黑名单）
        var effectiveMods = new HashSet<>(SmartTreeConfig.bannedModSet());
        var effectiveItems = new HashSet<>(session.blacklist());
        for (String id : SmartTreeConfig.bannedItemSet()) {
            var rl = ResourceLocation.tryParse(id);
            if (rl != null) {
                effectiveItems.add(BuiltInRegistries.ITEM.get(rl));
            }
        }

        var memory = SmartTreeMemory.get(level.getServer());
        var effectiveMachineBlacklist = memory.machineBlacklistView();
        ResolverResult resolved = RecipeTreeResolver.resolve(
                level.getServer().getRecipeManager(), level.registryAccess(), session.targetKey(),
                effectiveTruncations, effectiveMaterialTruncations, effectiveItems,
                effectiveMachineBlacklist, effectiveMods,
                effectiveSelections, effectiveMaterialSelections,
                session.externalRecipes(), session.materialRecipes(),
                patternState(session.grid(), level, true),
                // 自动深度（S-58）：到线的节点落未加载节点，左键加载过的键（会话展开名单）豁免
                RecipeTreeResolver.autoDepthOf(SmartTreeConfig.AUTO_EXPAND_LAYERS.get()),
                session.expansions());
        return new ResolvedTree(resolved.root(), resolved.definitions(),
                effectiveSelections, effectiveMaterialSelections);
    }

    /**
     * 读取全局缓存记忆（配方选择/截断）到传出集合——记忆是唯一权威，
     * 会话字段只是处理器同步写入的镜像，不再参与解析（此前的"播种"会把
     * 旧数据反复写回记忆，清掉的状态会被复活）。
     * 键按形态路由：自描述材料键（"键空间:id"）走材料通道，其余按注册物品走物品通道——
     * 不靠注册表嗅探（材料 id 撞物品 id 会误路由）；既非材料键也非注册物品的
     * 历史残留（旧版未加前缀的化学品键）直接丢弃，一次性作废。
     */
    private static void applyMemory(Level level, LinkedHashMap<Item, ResourceLocation> outSelections,
                                    LinkedHashMap<String, ResourceLocation> outMaterialSelections,
                                    HashSet<Item> outTruncations, HashSet<String> outMaterialTruncations) {
        var memory = SmartTreeMemory.get(level.getServer());
        for (var entry : memory.selectionsView().entrySet()) {
            var recipeId = ResourceLocation.tryParse(entry.getValue());
            if (recipeId == null) {
                continue;
            }
            if (io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.isMaterialKey(entry.getKey())) {
                outMaterialSelections.put(entry.getKey(), recipeId);   // 材料选择（自描述键）
                continue;
            }
            var itemId = ResourceLocation.tryParse(entry.getKey());
            Item item = itemId == null ? null : BuiltInRegistries.ITEM.get(itemId);
            if (item != null && item != net.minecraft.world.item.Items.AIR) {
                outSelections.put(item, recipeId);
            }
        }
        for (String id : memory.truncationsView()) {
            if (io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.isMaterialKey(id)) {
                outMaterialTruncations.add(id);   // 材料截断（自描述键）
                continue;
            }
            var rl = ResourceLocation.tryParse(id);
            Item item = rl == null ? null : BuiltInRegistries.ITEM.get(rl);
            if (item != null && item != net.minecraft.world.item.Items.AIR) {
                outTruncations.add(item);
            }
        }
    }

    /**
     * 网络样板状态。covered = ME 网络合成服务里已有样板产出的物品（含合成/处理样板）；
     * expanded = 用户手动展开过覆盖（全局缓存记忆，右键切换）。
     * 供应器口径（includeCache=false，批量编码判重用——缓存器里的样板走"缓存取用"部署链，
     * 提前算已有会把那条链饿死）；显示口径（includeCache=true，2026-10-18 用户定稿
     * "放入缓存器里的样板也应在节点处显示绿色边框"）把缓存器产物并入——树解析用。
     */
    public static RecipeTreeResolver.PatternState patternState(@Nullable IGrid grid, Level level,
                                                               boolean includeCache) {
        var memory = SmartTreeMemory.get(level.getServer());
        var covered = new HashSet<Item>();
        if (grid != null) {
            for (var key : grid.getCraftingService().getCraftables(key -> true)) {
                if (key instanceof AEItemKey itemKey) {
                    covered.add(itemKey.getItem());
                }
            }
            if (includeCache) {
                for (var cache : PatternBatchEncoder.cacheMachines(grid)) {
                    var handler = cache.handler();
                    for (int s = 0; s < handler.getSlots(); s++) {
                        var stack = handler.getStackInSlot(s);
                        if (stack.isEmpty()) {
                            continue;
                        }
                        var details = appeng.api.crafting.PatternDetailsHelper.decodePattern(stack, level);
                        var output = details == null ? null : details.getPrimaryOutput();
                        if (output != null && output.what() instanceof AEItemKey key && output.amount() > 0) {
                            covered.add(key.getItem());
                        }
                    }
                }
            }
        }
        var expanded = new HashSet<Item>();
        for (String id : memory.patternExpandsView()) {
            var rl = ResourceLocation.tryParse(id);
            if (rl != null) {
                expanded.add(BuiltInRegistries.ITEM.get(rl));
            }
        }
        return new RecipeTreeResolver.PatternState(covered, expanded);
    }

    /** 网络存储同步的物品种类上限（与网络载荷的列表上限对齐） */
    private static final int STORAGE_ITEM_CAP = 2048;

    /** 收集网络存储的全部物品（含实际数量，按名称排序，上限 STORAGE_ITEM_CAP 种） */
    public static List<ItemStack> collectStorage(@Nullable IGrid grid) {
        List<ItemStack> results = new ArrayList<>();
        if (grid != null) {
            var inventory = grid.getStorageService().getCachedInventory();
            for (var entry : inventory) {
                if (!(entry.getKey() instanceof AEItemKey itemKey)) {
                    continue;
                }
                long amount = entry.getLongValue();
                // 数量格式化：>9999 显示 K/M 缩写，上限 int
                int displayCount = (int) Math.min(amount, 9999);
                ItemStack stack = itemKey.toStack(displayCount);
                if (!stack.isEmpty()) {
                    results.add(stack);
                    if (results.size() >= STORAGE_ITEM_CAP) {
                        break;
                    }
                }
            }
        }
        results.sort((a, b) -> a.getHoverName().getString().compareToIgnoreCase(b.getHoverName().getString()));
        return results;
    }
}

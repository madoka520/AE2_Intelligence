package io.github.madoka520.ae2intelligence.parts;

import appeng.api.networking.IGridNode;
import appeng.api.networking.storage.IStorageService;
import appeng.api.parts.IPartItem;
import appeng.blockentity.networking.CableBusBlockEntity;
import appeng.parts.encoding.PatternEncodingTerminalPart;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

/**
 * 智能样板编码终端的部件本体。
 * <p>
 * 继承 AE2 的样板编码终端部件（编码逻辑与样板库存保留，供阶段 C 批量编码）。
 * 右键打开客户端智能合成树界面（纯屏幕 + 网络载荷，无容器菜单）。
 * 目标物品与截断集合持久化在部件 NBT 中，重开界面不丢失。
 */
public class PartSmartPatternEncodingTerminal extends PatternEncodingTerminalPart {

    private static final String TAG_TARGET = "smart_target";
    private static final String TAG_TRUNCATIONS = "smart_truncations";
    private static final String TAG_BLACKLIST = "smart_blacklist";
    private static final String TAG_RECIPE_SELECTIONS = "smart_recipe_selections";
    private static final String TAG_BANNED_MODS = "smart_banned_mods"; // 兼容旧存档，读入后并入配置
    private static final String TAG_VIEW_DEPTH = "smart_view_depth";

    Item target = null;
    final Set<Item> truncations = new HashSet<>();
    final Set<Item> blacklist = new HashSet<>();
    private final Set<String> bannedMods = new HashSet<>();
    /** 多配方物品的手动配方选择（物品 → 配方 id），序列化为 #sel 行 */
    final java.util.LinkedHashMap<Item, ResourceLocation> recipeSelections = new java.util.LinkedHashMap<>();
    /**
     * 外部配方（客户端经 JEI 收割的任意模组机器配方），按产出物品分组。
     * 会话级暂存不落盘：客户端每次打开/换目标时重新收割，JEI 缺席则自动退回原版数据。
     */
    final java.util.Map<Item, List<RecipeTreeResolver.ExternalRecipe>> externalRecipes = new java.util.LinkedHashMap<>();
    /**
     * 依次截断的可见深度上限（树的"收起"按钮调整）。
     * 与按物品的手动截断相互独立：展开（调回满值）永远不会取消手动截断。
     */
    int viewDepth = RecipeTreeResolver.MAX_DEPTH;

    public PartSmartPatternEncodingTerminal(IPartItem<?> partItem) {
        super(partItem);
    }

    @Override
    public boolean onUseWithoutItem(Player player, Vec3 pos) {
        if (player instanceof ServerPlayer serverPlayer) {
            var tile = this.getHost().getBlockEntity();
            PacketDistributor.sendToPlayer(serverPlayer, new SmartTreeNetwork.OpenScreen(
                    tile.getBlockPos(), this.getSide()));
            PacketDistributor.sendToPlayer(serverPlayer, new SmartTreeNetwork.StorageItems(collectStorage()));
            SmartTreeNetwork.sendTreeData(serverPlayer, this.serializeTree());
        }
        return true;
    }

    @Override
    public void readFromNBT(CompoundTag data, HolderLookup.Provider provider) {
        super.readFromNBT(data, provider);
        this.target = null;
        if (data.contains(TAG_TARGET)) {
            this.target = BuiltInRegistries.ITEM.get(ResourceLocation.parse(data.getString(TAG_TARGET)));
        }
        this.truncations.clear();
        ListTag list = data.getList(TAG_TRUNCATIONS, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            this.truncations.add(BuiltInRegistries.ITEM.get(ResourceLocation.parse(list.getString(i))));
        }
        this.blacklist.clear();
        ListTag bList = data.getList(TAG_BLACKLIST, Tag.TAG_STRING);
        for (int i = 0; i < bList.size(); i++) {
            this.blacklist.add(BuiltInRegistries.ITEM.get(ResourceLocation.parse(bList.getString(i))));
        }
        this.recipeSelections.clear();
        ListTag sList = data.getList(TAG_RECIPE_SELECTIONS, Tag.TAG_COMPOUND);
        for (int i = 0; i < sList.size(); i++) {
            var entry = sList.getCompound(i);
            this.recipeSelections.put(
                    BuiltInRegistries.ITEM.get(ResourceLocation.parse(entry.getString("item"))),
                    ResourceLocation.parse(entry.getString("recipe")));
        }
        // 旧部件 NBT 的选择/截断迁移并入全局缓存记忆（跨终端共享；全局已有记录的不覆盖）
        var migrateLevel = this.getLevel();
        if (migrateLevel != null && !migrateLevel.isClientSide() && migrateLevel.getServer() != null) {
            var memory = io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory.get(migrateLevel.getServer());
            for (var entry : this.recipeSelections.entrySet()) {
                memory.seedSelection(BuiltInRegistries.ITEM.getKey(entry.getKey()).toString(),
                        entry.getValue().toString());
            }
            for (Item item : this.truncations) {
                memory.seedTruncation(BuiltInRegistries.ITEM.getKey(item).toString());
            }
        }
        // 旧 NBT 中的模组屏蔽并入全局配置（单一数据源）
        ListTag mList = data.getList(TAG_BANNED_MODS, Tag.TAG_STRING);
        if (mList.size() > 0) {
            var current = new java.util.ArrayList<String>(io.github.madoka520.ae2intelligence.SmartTreeConfig.BANNED_MODS.get());
            for (int i = 0; i < mList.size(); i++) {
                if (!current.contains(mList.getString(i))) {
                    current.add(mList.getString(i));
                }
            }
            io.github.madoka520.ae2intelligence.SmartTreeConfig.BANNED_MODS.set(current);
            io.github.madoka520.ae2intelligence.SmartTreeConfig.SPEC.save();
        }
        if (data.contains(TAG_VIEW_DEPTH)) {
            this.viewDepth = Math.max(0, data.getInt(TAG_VIEW_DEPTH));
        }
    }

    @Override
    public void writeToNBT(CompoundTag data, HolderLookup.Provider provider) {
        super.writeToNBT(data, provider);
        if (this.target != null) {
            data.putString(TAG_TARGET, BuiltInRegistries.ITEM.getKey(this.target).toString());
        }
        ListTag list = new ListTag();
        for (Item item : this.truncations) {
            list.add(StringTag.valueOf(BuiltInRegistries.ITEM.getKey(item).toString()));
        }
        data.put(TAG_TRUNCATIONS, list);
        ListTag bList = new ListTag();
        for (Item item : this.blacklist) {
            bList.add(StringTag.valueOf(BuiltInRegistries.ITEM.getKey(item).toString()));
        }
        data.put(TAG_BLACKLIST, bList);
        ListTag sList = new ListTag();
        for (var entry : this.recipeSelections.entrySet()) {
            var tag = new CompoundTag();
            tag.putString("item", BuiltInRegistries.ITEM.getKey(entry.getKey()).toString());
            tag.putString("recipe", entry.getValue().toString());
            sList.add(tag);
        }
        data.put(TAG_RECIPE_SELECTIONS, sList);
        data.putInt(TAG_VIEW_DEPTH, this.viewDepth);
    }

    public Item getTarget() {
        return this.target;
    }

    public Set<Item> getTruncations() {
        return this.truncations;
    }

    /** 序列化当前树（行格式：depth;item;recipeId;0|1） */
    public String serializeTree() {
        var level = getLevel();
        if (this.target == null || level == null || level.isClientSide() || level.getServer() == null) {
            return "";
        }
        var recipes = level.getServer().getRecipeManager();
        var registryAccess = level.registryAccess();
        var multiRecipes = new java.util.LinkedHashMap<Item, List<RecipeTreeResolver.RecipeOption>>();

        var effectiveSelections = new java.util.LinkedHashMap<Item, ResourceLocation>();
        var effectiveTruncations = new HashSet<Item>();
        this.applyMemory(level, effectiveSelections, effectiveTruncations);

        // 生效集合 = 部件自身状态 ∪ 全局配置（模组屏蔽 / 物品黑名单）
        var effectiveMods = new HashSet<>(io.github.madoka520.ae2intelligence.SmartTreeConfig.bannedModSet());
        effectiveMods.addAll(this.bannedMods);
        var effectiveItems = new HashSet<>(this.blacklist);
        for (String id : io.github.madoka520.ae2intelligence.SmartTreeConfig.bannedItemSet()) {
            var rl = ResourceLocation.tryParse(id);
            if (rl != null) {
                effectiveItems.add(BuiltInRegistries.ITEM.get(rl));
            }
        }

        RecipeTreeResolver.Node root = RecipeTreeResolver.resolve(recipes, registryAccess, this.target,
                effectiveTruncations, effectiveItems, effectiveMods, effectiveSelections, multiRecipes,
                this.externalRecipes, this.viewDepth, this.buildPatternState(level));

        // 存在未指定配方的多分支物品时合成计划不确定，字节/材料不予计算
        int treeBytes = hasUndeterminedBranch(root) ? 0 : RecipeTreeResolver.computeTreeBytes(root);

        // 行格式/头行编解码统一在 TreeData（客户端解析共用同一份定义）
        return io.github.madoka520.ae2intelligence.crafting.TreeData.encode(
                root, treeBytes, this.blacklist, effectiveSelections);
    }

    /**
     * 全局缓存记忆的播种与读取（配方选择/截断），结果填入两个传出集合。
     * 旧部件 NBT 在此播种并入记忆（readFromNBT 时 level 可能未就绪，此处兜底）；
     * 只在全局没有该物品记录时写入，不会覆盖其它终端的决定。
     */
    private void applyMemory(net.minecraft.world.level.Level level,
                                        java.util.LinkedHashMap<Item, ResourceLocation> outSelections,
                                        HashSet<Item> outTruncations) {
        var memory = io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory.get(level.getServer());
        for (var entry : this.recipeSelections.entrySet()) {
            memory.seedSelection(BuiltInRegistries.ITEM.getKey(entry.getKey()).toString(),
                    entry.getValue().toString());
        }
        for (Item truncItem : this.truncations) {
            memory.seedTruncation(BuiltInRegistries.ITEM.getKey(truncItem).toString());
        }
        for (var entry : memory.selectionsView().entrySet()) {
            var itemId = ResourceLocation.tryParse(entry.getKey());
            var recipeId = ResourceLocation.tryParse(entry.getValue());
            if (itemId != null && recipeId != null) {
                outSelections.put(BuiltInRegistries.ITEM.get(itemId), recipeId);
            }
        }
        for (String id : memory.truncationsView()) {
            var rl = ResourceLocation.tryParse(id);
            if (rl != null) {
                outTruncations.add(BuiltInRegistries.ITEM.get(rl));
            }
        }
    }

    /** 当前树（按 viewDepth 可见范围）的最大深度；空树返回 0 */
    int currentTreeMaxDepth() {
        var level = getLevel();
        if (this.target == null || level == null || level.isClientSide() || level.getServer() == null) {
            return 0;
        }
        var effectiveSelections = new java.util.LinkedHashMap<Item, ResourceLocation>();
        var effectiveTruncations = new HashSet<Item>();
        this.applyMemory(level, effectiveSelections, effectiveTruncations);
        var effectiveMods = new HashSet<>(io.github.madoka520.ae2intelligence.SmartTreeConfig.bannedModSet());
        effectiveMods.addAll(this.bannedMods);
        var effectiveItems = new HashSet<>(this.blacklist);
        for (String id : io.github.madoka520.ae2intelligence.SmartTreeConfig.bannedItemSet()) {
            var rl = ResourceLocation.tryParse(id);
            if (rl != null) {
                effectiveItems.add(BuiltInRegistries.ITEM.get(rl));
            }
        }
        var root = RecipeTreeResolver.resolve(level.getServer().getRecipeManager(), level.registryAccess(),
                this.target, effectiveTruncations, effectiveItems, effectiveMods, effectiveSelections,
                new java.util.LinkedHashMap<>(), this.externalRecipes, this.viewDepth,
                this.buildPatternState(level));
        return maxDepthOf(root);
    }

    /**
     * 网络样板状态。covered = ME 网络合成服务里已有样板产出的物品（含合成/处理样板）；
     * expanded = 用户手动展开过覆盖（全局缓存记忆，右键切换）。
     */
    RecipeTreeResolver.PatternState buildPatternState(net.minecraft.world.level.Level level) {
        var memory = io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory.get(level.getServer());
        var covered = new HashSet<Item>();
        var grid = this.getMainNode().getGrid();
        if (grid != null) {
            for (appeng.api.stacks.AEKey key : grid.getCraftingService().getCraftables(key0 -> true)) {
                if (key instanceof appeng.api.stacks.AEItemKey itemKey) {
                    covered.add(itemKey.getItem());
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

    static int maxDepthOf(RecipeTreeResolver.Node node) {
        int depth = 0;
        for (RecipeTreeResolver.Node child : node.children) {
            depth = Math.max(depth, 1 + maxDepthOf(child));
        }
        return depth;
    }

    /** 树里是否还有多配方未收拢的节点（hub：recipeId 为空且有子分支） */
    private static boolean hasUndeterminedBranch(RecipeTreeResolver.Node node) {
        if (node.recipeId == null && !node.children.isEmpty()) {
            return true;
        }
        for (RecipeTreeResolver.Node child : node.children) {
            if (hasUndeterminedBranch(child)) {
                return true;
            }
        }
        return false;
    }



    // ---------- 实例侧：存储收集与样板编辑 ----------

    /** 网络存储同步的物品种类上限（与网络载荷的列表上限对齐） */
    private static final int STORAGE_ITEM_CAP = 2048;

    /** 收集网络存储的全部物品（含实际数量，按名称排序，上限 STORAGE_ITEM_CAP 种） */
    public List<ItemStack> collectStorage() {
        List<ItemStack> results = new ArrayList<>();
        IGridNode node = this.getMainNode().getNode();
        if (node != null && node.getGrid() != null) {
            IStorageService storage = node.getGrid().getStorageService();
            var inventory = storage.getCachedInventory();
            for (var entry : inventory) {
                if (!(entry.getKey() instanceof appeng.api.stacks.AEItemKey itemKey)) {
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
    /**
     * 双击节点 → 打开处理样板编辑：处理模式，输入槽按配方材料预填、输出槽放产物，
     * 用户在此基础上调整。合成样板由智能树批量生成，不手工编辑。
     */
    public void openPatternEditor(ServerPlayer player, String itemId, String recipeId) {
        var logic = this.getLogic();
        var level = this.getLevel();
        logic.getEncodedInputInv().clear();
        logic.getEncodedOutputInv().clear();
        logic.setMode(appeng.parts.encoding.EncodingMode.PROCESSING);

        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(itemId));
        var id = ResourceLocation.tryParse(recipeId);
        RecipeHolder<?> holder = id != null && level != null && level.getServer() != null
                ? level.getServer().getRecipeManager().byKey(id).orElse(null) : null;
        // 截断节点没有已确定的配方 id（空 recipeId）：按产物自行找一条非合成配方
        if (holder == null && (recipeId == null || recipeId.isBlank())) {
            holder = findProcessingRecipeFor(item);
        }
        if (holder != null && holder.value() instanceof net.minecraft.world.item.crafting.CraftingRecipe) {
            // 合成配方的样板由智能树批量生成，不允许进处理样板编辑
            return;
        }
        if (holder != null && level != null) {
            // 输入：按配方材料顺序填充（处理样板无摆放位置概念）
            var inputs = logic.getEncodedInputInv();
            int slot = 0;
            for (net.minecraft.world.item.crafting.Ingredient ingredient : holder.value().getIngredients()) {
                if (ingredient.isEmpty() || slot >= inputs.size()) {
                    continue;
                }
                ItemStack[] stacks = ingredient.getItems();
                if (stacks.length > 0) {
                    inputs.setStack(slot++, appeng.api.stacks.GenericStack.fromItemStack(stacks[0]));
                }
            }
            logic.getEncodedOutputInv().setStack(0, appeng.api.stacks.GenericStack.fromItemStack(
                    holder.value().getResultItem(level.registryAccess())));
        } else {
            var externalDef = findExternalRecipe(recipeId);
            // 截断节点（空 recipeId）：外部收割配方也按产物取第一条
            if (externalDef == null && (recipeId == null || recipeId.isBlank())) {
                var externals = this.externalRecipes.get(item);
                if (externals != null && !externals.isEmpty()) {
                    externalDef = externals.get(0);
                }
            }
            if (externalDef != null) {
                // JEI 收割的外部配方：输入输出都按收割结果预填
                var inputs = logic.getEncodedInputInv();
                int slot = 0;
                for (ItemStack input : externalDef.inputs()) {
                    if (slot >= inputs.size()) {
                        break;
                    }
                    var single = input.copy();
                    single.setCount(1);
                    inputs.setStack(slot++, appeng.api.stacks.GenericStack.fromItemStack(single));
                }
                var outputItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse(externalDef.outputItemId()));
                logic.getEncodedOutputInv().setStack(0, appeng.api.stacks.GenericStack.fromItemStack(
                        new ItemStack(outputItem, Math.max(1, externalDef.outputCount()))));
            } else {
                // 无配方兜底：输出预填该物品（正常情况下客户端已按"配方已确定"挡住）
                logic.getEncodedOutputInv().setStack(0,
                        appeng.api.stacks.GenericStack.fromItemStack(new ItemStack(item)));
            }
        }
        this.getHost().markForSave();
        appeng.menu.MenuOpener.open(this.getMenuType(player), player, appeng.menu.locator.MenuLocators.forPart(this));
    }
    private RecipeHolder<?> findProcessingRecipeFor(Item item) {
        var level = this.getLevel();
        if (level == null || level.getServer() == null) {
            return null;
        }
        for (RecipeHolder<?> holder : level.getServer().getRecipeManager().getRecipes()) {
            try {
                var result = holder.value().getResultItem(level.registryAccess());
                if (result != null && !result.isEmpty() && result.getItem() == item
                        && !(holder.value() instanceof net.minecraft.world.item.crafting.CraftingRecipe)) {
                    return holder;
                }
            } catch (Exception ignored) {
                // 个别模组配方 getResultItem 异常：跳过
            }
        }
        return null;
    }
    private RecipeTreeResolver.ExternalRecipe findExternalRecipe(String recipeId) {
        for (var defs : this.externalRecipes.values()) {
            for (var def : defs) {
                if (io.github.madoka520.ae2intelligence.crafting.RecipeSource.externalIdOf(def)
                        .toString().equals(recipeId)) {
                    return def;
                }
            }
        }
        return null;
    }
}

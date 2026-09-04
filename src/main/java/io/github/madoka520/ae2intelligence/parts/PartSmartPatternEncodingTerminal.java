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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
    private static final String TAG_RECIPE_CHOICES = "smart_recipe_choices";
    private static final String TAG_BANNED_MODS = "smart_banned_mods"; // 兼容旧存档，读入后并入配置

    private Item target = null;
    private final Set<Item> truncations = new HashSet<>();
    private final Set<Item> blacklist = new HashSet<>();
    /** 物品 → 玩家指定的配方 id */
    private final java.util.Map<String, String> recipeChoices = new java.util.HashMap<>();
    private final Set<String> bannedMods = new HashSet<>();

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
            PacketDistributor.sendToPlayer(serverPlayer, new SmartTreeNetwork.TreeData(this.serializeTree()));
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
        this.recipeChoices.clear();
        CompoundTag choices = data.getCompound(TAG_RECIPE_CHOICES);
        for (String key : choices.getAllKeys()) {
            this.recipeChoices.put(key, choices.getString(key));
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
        CompoundTag choices = new CompoundTag();
        for (var entry : this.recipeChoices.entrySet()) {
            choices.putString(entry.getKey(), entry.getValue());
        }
        data.put(TAG_RECIPE_CHOICES, choices);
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

        var alts = new java.util.HashMap<String, java.util.List<RecipeTreeResolver.AltInfo>>();
        RecipeTreeResolver.Node root = RecipeTreeResolver.resolve(recipes, registryAccess, this.target,
                this.truncations, effectiveItems, effectiveMods, this.recipeChoices, alts);

        // 每个物品实际生效的配方（作为配方切换的"当前项"基准）
        var actualRecipe = new java.util.HashMap<String, String>();
        collectActualRecipes(root, actualRecipe);

        StringBuilder sb = new StringBuilder();
        for (var entry : alts.entrySet()) {
            String current = actualRecipe.getOrDefault(entry.getKey(),
                    this.recipeChoices.getOrDefault(entry.getKey(), ""));
            sb.append("#alt;").append(entry.getKey()).append(';').append(current).append('\n');
            for (RecipeTreeResolver.AltInfo alt : entry.getValue()) {
                sb.append("#opt;").append(entry.getKey()).append(';').append(alt.recipeId()).append(';')
                        .append(alt.outputCount()).append(';').append(alt.inputsSummary()).append('\n');
            }
        }
        append(sb, root, 0);
        return sb.toString();
    }

    private static void collectActualRecipes(RecipeTreeResolver.Node node, java.util.Map<String, String> out) {
        if (node.recipeId != null) {
            out.putIfAbsent(BuiltInRegistries.ITEM.getKey(node.output.getItem()).toString(),
                    node.recipeId.toString());
        }
        for (RecipeTreeResolver.Node child : node.children) {
            collectActualRecipes(child, out);
        }
    }

    private static void append(StringBuilder sb, RecipeTreeResolver.Node node, int depth) {
        sb.append(depth)
                .append(';')
                .append(BuiltInRegistries.ITEM.getKey(node.output.getItem()))
                .append(';')
                .append(node.recipeId == null ? "-" : node.recipeId)
                .append(';')
                .append(node.truncated ? 1 : 0)
                .append(';')
                .append(node.cycle ? 1 : 0)
                .append(';')
                .append(node.bytes)
                .append(';')
                .append(node.inputsSummary.isEmpty() ? "-" : node.inputsSummary)
                .append(';')
                .append(node.blacklisted ? 1 : 0)
                .append('\n');
        for (RecipeTreeResolver.Node child : node.children) {
            append(sb, child, depth + 1);
        }
    }

    // ---------- C2S 处理 ----------

    /** 收集网络存储的全部物品（按名称排序，上限 2048 种） */
    public List<ItemStack> collectStorage() {
        List<ItemStack> results = new ArrayList<>();
        IGridNode node = this.getMainNode().getNode();
        if (node != null && node.getGrid() != null) {
            IStorageService storage = node.getGrid().getStorageService();
            for (var key : storage.getCachedInventory().keySet()) {
                if (!(key instanceof appeng.api.stacks.AEItemKey itemKey)) {
                    continue;
                }
                ItemStack stack = itemKey.toStack();
                if (!stack.isEmpty()) {
                    results.add(stack);
                    if (results.size() >= 2048) {
                        break;
                    }
                }
            }
        }
        results.sort((a, b) -> a.getHoverName().getString().compareToIgnoreCase(b.getHoverName().getString()));
        return results;
    }

    public static void handleRequestStorage(ServerPlayer player, SmartTreeNetwork.RequestStorage payload) {
        var part = locate(player, payload.pos(), payload.side());
        if (part == null) {
            return;
        }
        PacketDistributor.sendToPlayer(player, new SmartTreeNetwork.StorageItems(part.collectStorage()));
    }

    public static void handleSetTarget(ServerPlayer player, SmartTreeNetwork.SetTarget payload) {
        var part = locate(player, payload.pos(), payload.side());
        if (part == null) {
            return;
        }
        part.target = BuiltInRegistries.ITEM.get(ResourceLocation.parse(payload.itemId()));
        part.truncations.clear();
        part.getHost().markForSave();
        PacketDistributor.sendToPlayer(player, new SmartTreeNetwork.TreeData(part.serializeTree()));
    }

    public static void handleToggle(ServerPlayer player, SmartTreeNetwork.ToggleTruncation payload) {
        var part = locate(player, payload.pos(), payload.side());
        if (part == null) {
            return;
        }
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(payload.itemId()));
        if (part.truncations.contains(item)) {
            part.truncations.remove(item);
        } else {
            part.truncations.add(item);
        }
        part.getHost().markForSave();
        PacketDistributor.sendToPlayer(player, new SmartTreeNetwork.TreeData(part.serializeTree()));
    }

    public static void handleToggleBlacklist(ServerPlayer player, SmartTreeNetwork.ToggleBlacklist payload) {
        var part = locate(player, payload.pos(), payload.side());
        if (part == null) {
            return;
        }
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(payload.itemId()));
        if (part.blacklist.contains(item)) {
            part.blacklist.remove(item);
        } else {
            part.blacklist.add(item);
            part.truncations.remove(item); // 黑名单优先于截断
        }
        part.getHost().markForSave();
        PacketDistributor.sendToPlayer(player, new SmartTreeNetwork.TreeData(part.serializeTree()));
    }

    public static void handleSelectRecipe(ServerPlayer player, SmartTreeNetwork.SelectRecipe payload) {
        var part = locate(player, payload.pos(), payload.side());
        if (part == null) {
            return;
        }
        if (payload.recipeId().isEmpty()) {
            part.recipeChoices.remove(payload.itemId());
        } else {
            part.recipeChoices.put(payload.itemId(), payload.recipeId());
        }
        part.getHost().markForSave();
        PacketDistributor.sendToPlayer(player, new SmartTreeNetwork.TreeData(part.serializeTree()));
    }

    private static PartSmartPatternEncodingTerminal locate(ServerPlayer player, BlockPos pos, Direction side) {
        if (player.level().getBlockEntity(pos) instanceof CableBusBlockEntity bus) {
            if (bus.getPart(side) instanceof PartSmartPatternEncodingTerminal part) {
                return part;
            }
        }
        return null;
    }
}

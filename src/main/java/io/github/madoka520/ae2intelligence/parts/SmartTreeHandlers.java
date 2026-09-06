package io.github.madoka520.ae2intelligence.parts;

import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.Direction;
import appeng.blockentity.networking.CableBusBlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;

/**
 * C2S 载荷的服务端处理（从 {@link PartSmartPatternEncodingTerminal} 抽出，
 * 部件类只保留生命周期/序列化/实例侧逻辑）。所有方法由
 * {@code SmartTreeNetwork#register} 直接引用。
 */
public final class SmartTreeHandlers {

    private SmartTreeHandlers() {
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
        // 换目标不再清空截断：截断/选择是全局缓存记忆，跨目标、跨终端保留
        // part.truncations.clear();
        part.getHost().markForSave();
        SmartTreeNetwork.sendTreeData(player, part.serializeTree());
    }

    public static void handleToggle(ServerPlayer player, SmartTreeNetwork.ToggleTruncation payload) {
        var part = locate(player, payload.pos(), payload.side());
        if (part == null) {
            return;
        }
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(payload.itemId()));
        // 截断写入全局缓存记忆（跨终端共享），部件字段同步保留作旧数据兜底
        if (player.getServer() != null) {
            io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory.get(player.getServer())
                    .toggleTruncation(payload.itemId());
        }
        if (part.truncations.contains(item)) {
            part.truncations.remove(item);
        } else {
            part.truncations.add(item);
        }
        part.getHost().markForSave();
        SmartTreeNetwork.sendTreeData(player, part.serializeTree());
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
            if (player.getServer() != null) {
                io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory.get(player.getServer())
                        .removeTruncation(payload.itemId());
            }
        }
        part.getHost().markForSave();
        SmartTreeNetwork.sendTreeData(player, part.serializeTree());
    }

    public static void handleSelectRecipe(ServerPlayer player, SmartTreeNetwork.SelectRecipe payload) {
        var part = locate(player, payload.pos(), payload.side());
        if (part == null) {
            return;
        }
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(payload.itemId()));
        // 配方选择写入全局缓存记忆（跨终端共享），部件字段同步保留作旧数据兜底
        if (player.getServer() != null) {
            io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory.get(player.getServer())
                    .setSelection(payload.itemId(), payload.recipeId());
        }
        if (payload.recipeId().isEmpty()) {
            part.recipeSelections.remove(item);
        } else {
            part.recipeSelections.put(item, ResourceLocation.parse(payload.recipeId()));
        }
        part.getHost().markForSave();
        SmartTreeNetwork.sendTreeData(player, part.serializeTree());
    }

    /**
     * 依次截断/展开（树的收起按钮）。
     * 截断 = 把可见深度收到 当前最大深度-1（每次点击多截一层，收到 0 即只剩根节点）；
     * 展开 = 可见深度 +1（封顶满展开）。按物品的手动截断与此相互独立，展开永不取消手动截断。
     */
    public static void handleToggleCollapse(ServerPlayer player, SmartTreeNetwork.ToggleCollapse payload) {
        var part = locate(player, payload.pos(), payload.side());
        if (part == null) {
            return;
        }
        if (payload.delta() < 0) {
            int current = part.currentTreeMaxDepth();
            part.viewDepth = Math.max(0, current - 1);
        } else {
            part.viewDepth = Math.min(RecipeTreeResolver.MAX_DEPTH, part.viewDepth + 1);
        }
        part.getHost().markForSave();
        SmartTreeNetwork.sendTreeData(player, part.serializeTree());
    }

    /** 绿色样板节点的手动展开/收起：切换全局记忆中的覆盖标记后重解析推回 */
    public static void handleTogglePatternExpand(ServerPlayer player, SmartTreeNetwork.TogglePatternExpand payload) {
        var part = locate(player, payload.pos(), payload.side());
        if (part == null) {
            return;
        }
        if (player.getServer() != null) {
            io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory.get(player.getServer())
                    .togglePatternExpand(payload.itemId());
        }
        SmartTreeNetwork.sendTreeData(player, part.serializeTree());
    }

    public static void handleExternalRecipes(ServerPlayer player, SmartTreeNetwork.ExternalRecipes payload) {
        var part = locate(player, payload.pos(), payload.side());
        if (part == null) {
            return;
        }
        // 按产出物品合并暂存（多轮收割累积），然后重解析推回新树。
        // 内容完全一致（含 JEI 分类）的收割结果跳过——收割最多跑 3 轮，
        // 同一台机器的同一配方会被反复收割，不去重就会在机器列表里重复出现
        for (var def : payload.defs()) {
            var id = ResourceLocation.tryParse(def.outputItemId());
            if (id == null) {
                continue;
            }
            Item output = BuiltInRegistries.ITEM.get(id);
            var ext = new RecipeTreeResolver.ExternalRecipe(def.outputItemId(), def.outputCount(), def.inputs(),
                    def.category());
            var list = part.externalRecipes.computeIfAbsent(output, k -> new ArrayList<>());
            if (list.stream().noneMatch(e -> e.equals(ext))) {
                list.add(ext);
            }
        }
        SmartTreeNetwork.sendTreeData(player, part.serializeTree());
    }

    public static void handleOpenPatternEditor(ServerPlayer player, SmartTreeNetwork.OpenPatternEditor payload) {
        var part = locate(player, payload.pos(), payload.side());
        if (part == null) {
            return;
        }
        part.openPatternEditor(player, payload.itemId(), payload.recipeId());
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

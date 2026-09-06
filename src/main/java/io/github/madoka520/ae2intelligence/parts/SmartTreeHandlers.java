package io.github.madoka520.ae2intelligence.parts;

import appeng.blockentity.networking.CableBusBlockEntity;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.function.Consumer;

/**
 * C2S 载荷的服务端处理（从 {@link PartSmartPatternEncodingTerminal} 抽出，
 * 部件类只保留生命周期/序列化/实例侧逻辑）。所有方法由
 * {@code SmartTreeNetwork#onRegisterPayloads} 直接引用。
 * <p>
 * 处理器都是同一骨架：定位部件 → 应用变更 → 重发整棵树，统一经 {@link #withPart}。
 */
public final class SmartTreeHandlers {

    /** 工具类只放静态成员，禁止实例化 */
    private SmartTreeHandlers() {
    }

    /** 按载荷携带的位置定位部件并执行动作（部件不存在/已卸载时静默忽略） */
    private static void withPart(ServerPlayer player, BlockPos pos, Direction side,
                                 Consumer<PartSmartPatternEncodingTerminal> action) {
        if (player == null) {
            return;
        }
        if (player.level().getBlockEntity(pos) instanceof CableBusBlockEntity bus
                && bus.getPart(side) instanceof PartSmartPatternEncodingTerminal part) {
            action.accept(part);
        }
    }

    /** 部件状态变更后的统一回推：标记存档 + 重发整棵树 */
    private static void resendTree(ServerPlayer player, PartSmartPatternEncodingTerminal part) {
        part.getHost().markForSave();
        SmartTreeNetwork.sendTreeData(player, part.serializeTree());
    }

    /** C2S 请求重发网络存储清单（界面打开时/需要刷新时） */
    public static void handleRequestStorage(ServerPlayer player, SmartTreeNetwork.RequestStorage payload) {
        withPart(player, payload.pos(), payload.side(), part ->
                PacketDistributor.sendToPlayer(player, new SmartTreeNetwork.StorageItems(part.collectStorage())));
    }

    /** C2S 设定合成树的目标物品（点击格子/搜索结果/JEI 拖拽三种入口都走这里） */
    public static void handleSetTarget(ServerPlayer player, SmartTreeNetwork.SetTarget payload) {
        withPart(player, payload.pos(), payload.side(), part -> {
            part.target = BuiltInRegistries.ITEM.get(ResourceLocation.parse(payload.itemId()));
            // 换目标不清空截断：截断/选择是全局缓存记忆，跨目标、跨终端保留
            resendTree(player, part);
        });
    }

    /** C2S 切换某物品的按物品手动截断（右键节点；与"依次截断"的深度机制相互独立） */
    public static void handleToggleTruncation(ServerPlayer player, SmartTreeNetwork.ToggleTruncation payload) {
        withPart(player, payload.pos(), payload.side(), part -> {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(payload.itemId()));
            // 截断写入全局缓存记忆（跨终端共享），部件字段同步保留作旧数据兜底
            if (player.getServer() != null) {
                SmartTreeMemory.get(player.getServer()).toggleTruncation(payload.itemId());
            }
            if (!part.truncations.remove(item)) {
                part.truncations.add(item);
            }
            resendTree(player, part);
        });
    }

    /** C2S 切换某物品的部件黑名单（Shift+左键/中键节点；入单时同步清掉截断——黑名单优先） */
    public static void handleToggleBlacklist(ServerPlayer player, SmartTreeNetwork.ToggleBlacklist payload) {
        withPart(player, payload.pos(), payload.side(), part -> {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(payload.itemId()));
            if (!part.blacklist.remove(item)) {
                part.blacklist.add(item);
                part.truncations.remove(item); // 黑名单优先于截断
                if (player.getServer() != null) {
                    SmartTreeMemory.get(player.getServer()).removeTruncation(payload.itemId());
                }
            }
            resendTree(player, part);
        });
    }

    /** C2S 为多配方物品指定/清除配方（recipeId 空串 = 清除，恢复全部分支展开） */
    public static void handleSelectRecipe(ServerPlayer player, SmartTreeNetwork.SelectRecipe payload) {
        withPart(player, payload.pos(), payload.side(), part -> {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(payload.itemId()));
            // 配方 + 机器选择写入全局缓存记忆（跨终端共享），部件字段同步保留作旧数据兜底；
            // 换配方/清除配方时同步清除机器选择（机器选择依附于当前配方）
            if (player.getServer() != null) {
                var memory = SmartTreeMemory.get(player.getServer());
                memory.setSelection(payload.itemId(), payload.recipeId());
                memory.setMachine(payload.itemId(), payload.recipeId().isEmpty() ? "" : payload.machineId());
            }
            if (payload.recipeId().isEmpty()) {
                part.recipeSelections.remove(item);
            } else {
                part.recipeSelections.put(item, ResourceLocation.parse(payload.recipeId()));
            }
            resendTree(player, part);
        });
    }

    /**
     * 依次截断/展开（树的收起按钮）。
     * 截断 = 把可见深度收到 当前最大深度-1（每次点击多截一层，收到 0 即只剩根节点）；
     * 展开 = 可见深度 +1（封顶满展开）。按物品的手动截断与此相互独立，展开永不取消手动截断。
     */
    public static void handleToggleCollapse(ServerPlayer player, SmartTreeNetwork.ToggleCollapse payload) {
        withPart(player, payload.pos(), payload.side(), part -> {
            if (payload.delta() < 0) {
                int current = part.currentTreeMaxDepth();
                part.viewDepth = Math.max(0, current - 1);
            } else {
                part.viewDepth = Math.min(RecipeTreeResolver.MAX_DEPTH, part.viewDepth + 1);
            }
            resendTree(player, part);
        });
    }

    /** 绿色样板节点的手动展开/收起：切换全局记忆中的覆盖标记后重解析推回 */
    public static void handleTogglePatternExpand(ServerPlayer player, SmartTreeNetwork.TogglePatternExpand payload) {
        withPart(player, payload.pos(), payload.side(), part -> {
            if (player.getServer() != null) {
                SmartTreeMemory.get(player.getServer()).togglePatternExpand(payload.itemId());
            }
            SmartTreeNetwork.sendTreeData(player, part.serializeTree());
        });
    }

    /**
     * C2S 接收客户端 EMI 收割的外部机器配方：合并暂存，只有合并到新条目才重发树。
     * 空合并不重发——收割在每次树更新后都会重发同一批配方，若无条件重发会形成
     * "收割→重发→收割"的级联重建，严重影响点选机器等连续操作。
     */
    public static void handleExternalRecipes(ServerPlayer player, SmartTreeNetwork.ExternalRecipes payload) {
        withPart(player, payload.pos(), payload.side(), part -> {
            if (mergeExternalRecipes(part, payload) > 0) {
                SmartTreeNetwork.sendTreeData(player, part.serializeTree());
            }
        });
    }

    /**
     * 按产出物品合并暂存收割结果（多轮收割累积），返回新增条数。
     * 内容完全一致（含 EMI 分类）的收割结果跳过——收割最多跑 3 轮，
     * 同一台机器的同一配方会被反复收割，不去重就会在机器列表里重复出现
     */
    private static int mergeExternalRecipes(PartSmartPatternEncodingTerminal part,
                                            SmartTreeNetwork.ExternalRecipes payload) {
        int added = 0;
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
                added++;
            }
        }
        return added;
    }

    /** C2S 双击节点 → 打开处理样板编辑（定位/预填逻辑在部件实例侧 openPatternEditor） */
    public static void handleOpenPatternEditor(ServerPlayer player, SmartTreeNetwork.OpenPatternEditor payload) {
        withPart(player, payload.pos(), payload.side(), part ->
                part.openPatternEditor(player, payload.itemId(), payload.recipeId()));
    }
}

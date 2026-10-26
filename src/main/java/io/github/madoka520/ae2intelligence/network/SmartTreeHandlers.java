package io.github.madoka520.ae2intelligence.network;

import appeng.blockentity.networking.CableBusBlockEntity;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory;
import io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.function.Consumer;
import io.github.madoka520.ae2intelligence.network.records.ToggleTruncation;
import io.github.madoka520.ae2intelligence.network.records.TogglePatternExpand;
import io.github.madoka520.ae2intelligence.network.records.ToggleMachineBlacklist;
import io.github.madoka520.ae2intelligence.network.records.ToggleBlacklist;
import io.github.madoka520.ae2intelligence.network.records.TakePattern;
import io.github.madoka520.ae2intelligence.network.records.SwitchPatternTerminal;
import io.github.madoka520.ae2intelligence.network.records.SwitchEncodingTerminal;
import io.github.madoka520.ae2intelligence.network.records.StorageItems;
import io.github.madoka520.ae2intelligence.network.records.SetTarget;
import io.github.madoka520.ae2intelligence.network.records.SetCacheScroll;
import io.github.madoka520.ae2intelligence.network.records.SelectRecipe;
import io.github.madoka520.ae2intelligence.network.records.ReturnToTree;
import io.github.madoka520.ae2intelligence.network.records.ReturnToManager;
import io.github.madoka520.ae2intelligence.network.records.RequestStorage;
import io.github.madoka520.ae2intelligence.network.records.RequestPatternList;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternEditor;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternCache;
import io.github.madoka520.ae2intelligence.network.records.ExternalRecipes;
import io.github.madoka520.ae2intelligence.network.records.EditExistingPattern;
import io.github.madoka520.ae2intelligence.network.records.CycleWutTerminal;
import io.github.madoka520.ae2intelligence.network.records.ChemicalRecipes;
import io.github.madoka520.ae2intelligence.network.records.BatchEncodePatterns;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;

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

    /** 按载荷携带的位置定位智能树宿主部件（编码/管理终端皆可）并执行动作 */
    private static void withHost(ServerPlayer player, BlockPos pos, Direction side,
                                 Consumer<io.github.madoka520.ae2intelligence.parts.SmartTreeHost> action) {
        if (player == null) {
            return;
        }
        if (player.level().getBlockEntity(pos) instanceof CableBusBlockEntity bus
                && bus.getPart(side) instanceof io.github.madoka520.ae2intelligence.parts.SmartTreeHost host) {
            action.accept(host);
        }
    }

    /** 按载荷携带的位置定位智能管理终端部件并执行动作（部件不存在/已卸载时静默忽略） */
    private static void withAccess(ServerPlayer player, BlockPos pos, Direction side,
                                   Consumer<io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal> action) {
        if (player == null) {
            return;
        }
        if (player.level().getBlockEntity(pos) instanceof CableBusBlockEntity bus
                && bus.getPart(side) instanceof io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal part) {
            action.accept(part);
        }
    }

    /** C2S 请求样板关系图：打开时（refresh=false 全量）/ 界面开着时的轮询（refresh=true，
     *  服务端按边列表签名比对，图未变化不重发） */
    public static void handleRequestPatternList(ServerPlayer player, RequestPatternList payload) {
        withAccess(player, payload.pos(), payload.side(), part -> part.sendPatternGraph(player, payload.refresh()));
    }

    /** C2S 双击样板节点 → 编辑该条已有样板（匹配/载入/开菜单逻辑在部件实例侧） */
    public static void handleEditExistingPattern(ServerPlayer player, EditExistingPattern payload) {
        withAccess(player, payload.pos(), payload.side(),
                part -> part.editExistingPattern(player, payload.def(), payload.index()));
    }

    /** C2S 单击样板节点 → 取出该条样板到背包（匹配/移除逻辑在部件实例侧） */
    public static void handleTakePattern(ServerPlayer player, TakePattern payload) {
        withAccess(player, payload.pos(), payload.side(),
                part -> part.takePattern(player, payload.def(), payload.index()));
    }

    /** C2S 切换到融合的样板管理终端（校验 + 代开菜单在部件实例侧） */
    public static void handleSwitchPatternTerminal(ServerPlayer player, SwitchPatternTerminal payload) {
        withAccess(player, payload.pos(), payload.side(), part -> part.switchTerminal(player, payload.terminalId()));
    }

    /** C2S 切换到原版样板编码终端界面（部件继承原版编码终端，以本部件为宿主代开菜单） */
    public static void handleSwitchEncodingTerminal(ServerPlayer player, SwitchEncodingTerminal payload) {
        withPart(player, payload.pos(), payload.side(), part -> part.switchToVanillaEncoding(player));
    }

    /** C2S 返回智能合成树：原版编码界面的"返回"按钮——关当前容器后重走开树三连（部件仍在才回） */
    public static void handleReturnToTree(ServerPlayer player, ReturnToTree payload) {
        if (player == null) {
            return;
        }
        // 无声关容器（不发关闭包），理由同 handleReturnToManager——防鼠标被拉回窗口中心
        player.doCloseContainer();
        io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.reopenTree(
                player, payload.pos(), payload.side());
    }

    /**
     * C2S 打开样板缓存空间（2026-10-13 缓存实体化）：定位管理终端部件后，在其网络
     * 上找样板缓存器方块代开（真实容器链路——光标拿放/Shift 快移/拖拽分组走原版
     * 逻辑，缓存内容在缓存器方块自身库存）。打开包写 双锚点（终端锚=返回总览用 +
     * 缓存器锚=库存/stillValid 用）+ 缓存器维度。网络上没有缓存器时红字提示。
     */
    public static void handleOpenPatternCache(ServerPlayer player, OpenPatternCache payload) {
        withAccess(player, payload.pos(), payload.side(), part -> {
            // 频道门禁（2026-09-19 用户定稿"没频道不可能从终端访问缓存"）：只看本终端
            // 有无频道（isActive = 有电+有频道）；无频道 = 红字提示不开屏
            if (!part.getMainNode().isActive()) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                        "message.ae2intelligence.pattern_cache.no_channel")
                        .withStyle(net.minecraft.ChatFormatting.RED));
                return;
            }
            var machine = io.github.madoka520.ae2intelligence.parts.PatternBatchEncoder
                    .firstCacheMachine(part.getMainNode().getGrid());
            if (machine == null) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                        "message.ae2intelligence.pattern_cache.no_machine")
                        .withStyle(net.minecraft.ChatFormatting.RED));
                return;
            }
            var machinePos = machine.getBlockPos();
            var machineDim = machine.getLevel().dimension();
            player.openMenu(new net.minecraft.world.MenuProvider() {
                @Override
                public net.minecraft.world.inventory.AbstractContainerMenu createMenu(
                        int id, net.minecraft.world.entity.player.Inventory inv, net.minecraft.world.entity.player.Player p) {
                    return new io.github.madoka520.ae2intelligence.menu.PatternCacheMenu(
                            id, inv, payload.pos(), payload.side(), machinePos, true, machineDim);
                }

                @Override
                public net.minecraft.network.chat.Component getDisplayName() {
                    return net.minecraft.network.chat.Component.translatable("gui.ae2intelligence.pattern_cache");
                }
            }, buf -> {
                buf.writeBlockPos(payload.pos());
                buf.writeEnum(payload.side());
                buf.writeBlockPos(machinePos);
                buf.writeBoolean(true);
                buf.writeResourceKey(machineDim);
            });
        });
    }

    /** 部件状态变更后的统一回推：标记存档 + 重发整棵树 */
    private static void resendTree(ServerPlayer player, PartSmartPatternEncodingTerminal part) {
        part.getHost().markForSave();
        SmartTreeNetwork.sendTreeData(player, part.serializeTree());
    }

    /** C2S 请求重发网络存储清单（界面打开时/需要刷新时） */
    public static void handleRequestStorage(ServerPlayer player, RequestStorage payload) {
        withPart(player, payload.pos(), payload.side(), part ->
                PacketDistributor.sendToPlayer(player, new StorageItems(part.collectStorage())));
    }

    /** C2S 请求合成树（2026-09-19 客户端驱动开屏）：存储清单 + 整树一次回应——
     *  面板已渲染出带加载动画的第一帧后才到达，服务端的重活（冷索引构建/解析）
     *  由动画覆盖 */
    public static void handleRequestTree(ServerPlayer player,
            io.github.madoka520.ae2intelligence.network.records.RequestTree payload) {
        withPart(player, payload.pos(), payload.side(), part -> {
            PacketDistributor.sendToPlayer(player, new StorageItems(part.collectStorage()));
            SmartTreeNetwork.sendTreeData(player, part.serializeTree());
        });
    }

    /** C2S 设定合成树的目标物品（点击格子/搜索结果/JEI 拖拽三种入口都走这里） */
    public static void handleSetTarget(ServerPlayer player, SetTarget payload) {
        withPart(player, payload.pos(), payload.side(), part -> {
            String key = payload.itemId();
            // 键形态校验（客户端载荷不可信）：物品 id 须为合法资源地址；材料键
            // （流体/化学品顶级目标）按自描述形态放行。畸形输入忽略不动目标
            if (!io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.isMaterialKey(key)
                    && ResourceLocation.tryParse(key) == null) {
                io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug("[目标] 拒绝畸形键: {}", key);
                return;
            }
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug("[目标] 设置: {}", key);
            part.targetKey = key;
            // 换目标不清空截断：截断/选择是全局缓存记忆，跨目标、跨终端保留
            resendTree(player, part);
        });
    }

    /** C2S 切换某物品/材料的手动截断（右键材料节点；与"依次截断"的深度机制相互独立） */
    public static void handleToggleTruncation(ServerPlayer player, ToggleTruncation payload) {
        withPart(player, payload.pos(), payload.side(), part -> {
            // 材料截断：itemId 为自描述材料键（"键空间:id"），权威状态同样在记忆
            // （截断集合是字符串，材料键直接共存），无物品镜像（材料没有 Item 对象）
            if (io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.isMaterialKey(payload.itemId())) {
                if (player.getServer() != null) {
                    SmartTreeMemory.get(player.getServer()).toggleTruncation(payload.itemId());
                }
                resendTree(player, part);
                return;
            }
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(payload.itemId()));
            // 截断的权威状态在全局缓存记忆（跨终端共享），部件字段只是旧数据兜底镜像，
            // 必须按记忆的切换结果整体设置两侧。此前两侧各自独立 toggle：在"记忆有、
            // 部件没有"的分叉态（如其它终端设置过的截断）取消时，部件会先被置为已截断、
            // 下次解析又被播种回记忆——表现为"取消要按两次"
            if (player.getServer() != null) {
                boolean truncated = SmartTreeMemory.get(player.getServer()).toggleTruncation(payload.itemId());
                if (truncated) {
                    part.truncations.add(item);
                } else {
                    part.truncations.remove(item);
                }
            } else if (!part.truncations.remove(item)) {
                part.truncations.add(item);
            }
            resendTree(player, part);
        });
    }

    /** C2S 切换某物品的部件黑名单（Shift+左键/中键节点；入单时同步清掉截断——黑名单优先） */
    public static void handleToggleBlacklist(ServerPlayer player, ToggleBlacklist payload) {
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

    /** C2S 切换机器黑名单（TREE_SPEC S-20）：记忆 toggle 后重发树；无部件镜像（记忆是唯一权威） */
    public static void handleToggleMachineBlacklist(ServerPlayer player, ToggleMachineBlacklist payload) {
        withPart(player, payload.pos(), payload.side(), part -> {
            if (player.getServer() != null) {
                SmartTreeMemory.get(player.getServer()).toggleMachineBlacklist(payload.machineKey());
            }
            resendTree(player, part);
        });
    }

    /** C2S 为多配方物品/材料指定/清除配方（recipeId 空串 = 清除，恢复全部分支展开） */
    public static void handleSelectRecipe(ServerPlayer player, SelectRecipe payload) {
        withPart(player, payload.pos(), payload.side(), part -> {
            // 材料（化学品等）的配方选择：itemId 载荷承载自描述材料键
            // （"键空间:id"，按形态路由——不靠注册表嗅探，材料 id 撞物品 id 也不会误路由）。
            // 选择写入全局记忆（与物品同一 selections 存储，跨终端共享），无物品镜像
            if (io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.isMaterialKey(payload.itemId())) {
                if (player.getServer() != null) {
                    var memory = SmartTreeMemory.get(player.getServer());
                    // 机器级选择（配方未变只换机器）：只写记忆不重发树——客户端本地翻高亮
                    //（2026-10-18 用户定稿"选择机器仅仅只是选择机器，不应该对视图有影响"）
                    boolean machineOnly = !payload.recipeId().isEmpty()
                            && payload.recipeId().equals(memory.getSelection(payload.itemId()));
                    memory.setSelection(payload.itemId(), payload.recipeId());
                    memory.setMachine(payload.itemId(), payload.recipeId().isEmpty() ? "" : payload.machineId());
                    if (!machineOnly) {
                        resendTree(player, part);
                    }
                }
                return;
            }
            var id = ResourceLocation.tryParse(payload.itemId());
            Item item = id == null ? null : BuiltInRegistries.ITEM.get(id);
            if (item == null || item == net.minecraft.world.item.Items.AIR) {
                return;   // 既非材料键也非注册物品（历史残留）：丢弃，不污染任何一侧
            }
            // 单配方物品：选择是空语义（没有分支可选）——不写选择记忆（否则节点误挂
            // "左键恢复全部配方"的锁定提示），顺手清掉历史误写；机器选择照常
            //（单配方组点机器 = 机器级选择，S-43 例外分支）
            boolean singleGroup = io.github.madoka520.ae2intelligence.crafting.RecipeSource.groupCount(
                    player.level().getRecipeManager(), player.level().registryAccess(),
                    part.externalRecipes(), item) <= 1;
            // 配方 + 机器选择写入全局缓存记忆（跨终端共享），部件字段同步保留作旧数据兜底；
            // 换配方/清除配方时同步清除机器选择（机器选择依附于当前配方）
            if (player.getServer() != null) {
                var memory = SmartTreeMemory.get(player.getServer());
                String effective = singleGroup ? "" : payload.recipeId();
                // 机器级选择（配方未变只换机器；单配方组选择恒空语义同理）：只写记忆不重发
                // 树——重发会整树重建，客户端悬浮展开框闪烁/视口被拖动（2026-10-18 定稿）
                boolean machineOnly = !payload.recipeId().isEmpty()
                        && effective.equals(memory.getSelection(payload.itemId()));
                memory.setSelection(payload.itemId(), effective);
                memory.setMachine(payload.itemId(), payload.recipeId().isEmpty() ? "" : payload.machineId());
                if (machineOnly) {
                    return;   // 记忆已落地，树不动
                }
            }
            if (payload.recipeId().isEmpty() || singleGroup) {
                part.recipeSelections.remove(item);
            } else {
                part.recipeSelections.put(item, ResourceLocation.parse(payload.recipeId()));
            }
            resendTree(player, part);
        });
    }

    /** 绿色样板节点的手动展开/收起：切换全局记忆中的覆盖标记后重解析推回 */
    public static void handleTogglePatternExpand(ServerPlayer player, TogglePatternExpand payload) {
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
    public static void handleExternalRecipes(ServerPlayer player, ExternalRecipes payload) {
        withHost(player, payload.pos(), payload.side(), host -> {
            int added = mergeExternalRecipes(host, payload);
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[收割] 服务端合并外部配方: 新增 {}/{} 条{}",
                    added, payload.defs().size(), added > 0 ? "，重发树" : "（全部已知，不重发）");
            if (added > 0) {
                host.resendTree(player);
            }
        });
    }

    /**
     * C2S 接收材料配方收割结果（材料链上溯）：按键空间 → 材料键两级分组暂存，
     * 只有合并到新条目才重发树（与 {@link #handleExternalRecipes} 同一防级联策略）。
     */
    public static void handleChemicalRecipes(ServerPlayer player, ChemicalRecipes payload) {
        withHost(player, payload.pos(), payload.side(), host -> {
            int added = 0;
            for (var def : payload.defs()) {
                var byKind = host.materialRecipes().computeIfAbsent(def.kind(), k -> new java.util.LinkedHashMap<>());
                var list = byKind.computeIfAbsent(def.chemicalKey(), k -> new ArrayList<>());
                // 稳定键去重（含 ItemStack 的 record NEVER 用 equals——物品侧 externalKey 的
                // 同一教训，化学品侧曾漏掉：同样的收割每轮都被当"新增"，树陷入
                // 收割→重发→收割 的无限乒乓，客户端渲染线程被吃死）。
                // 合并时顺带按稳定键压缩既有列表：清掉 equals 时代已积累的重复条目
                String key = materialKey(def);
                var unique = new java.util.LinkedHashMap<String, io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef>();
                for (var existing : list) {
                    unique.putIfAbsent(materialKey(existing), existing);
                }
                boolean known = unique.containsKey(key);
                unique.put(key, def);
                list.clear();
                list.addAll(unique.values());
                if (!known) {
                    added++;
                    io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                            "[收割] 材料配方明细: {}>{} 产物x{} 输入物品{} 流体{} 化学品{}",
                            def.kind(), def.chemicalKey(), def.outputAmount(),
                            def.inputs().size(), def.fluidInputs(), def.chemicalInputs());
                }
            }
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[收割] 服务端合并材料配方: 新增 {}/{} 条{}", added, payload.defs().size(),
                    added > 0 ? "，重发树" : "（全部已知，不重发）");
            if (added > 0) {
                host.resendTree(player);
            }
        });
    }

    /**
     * 按产出物品合并暂存收割结果（多轮收割累积），返回新增条数。
     * 去重用稳定键（物品id×数量排序 + 产出 + 类别 + 流体/化学品清单）——
     * ExternalRecipe 是含 ItemStack 列表的 record，ItemStack 的 equals 不可靠
     * （同样的收割每轮都会被当成新条目反复合并，树陷入"收割→重发→收割"空转）
     */
    private static int mergeExternalRecipes(io.github.madoka520.ae2intelligence.parts.SmartTreeHost part,
                                            ExternalRecipes payload) {
        int added = 0;
        for (var def : payload.defs()) {
            var id = ResourceLocation.tryParse(def.outputItemId());
            if (id == null) {
                continue;
            }
            Item output = BuiltInRegistries.ITEM.get(id);
            var ext = new RecipeTreeResolver.ExternalRecipe(def.outputItemId(), def.outputCount(), def.inputs(),
                    def.category(), def.fluidInputs(), def.chemicalInputs());
            var list = part.externalRecipes().computeIfAbsent(output, k -> new ArrayList<>());
            var key = externalKey(ext);
            boolean known = false;
            for (var existing : list) {
                if (externalKey(existing).equals(key)) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                list.add(ext);
                added++;
            }
        }
        return added;
    }

    /** 收割条目的稳定键：内容一致即同键（与 ItemStack.equals 的不可靠性无关） */
    private static String externalKey(RecipeTreeResolver.ExternalRecipe e) {
        var inputs = new ArrayList<String>();
        for (ItemStack stack : e.inputs()) {
            if (!stack.isEmpty()) {
                inputs.add(BuiltInRegistries.ITEM.getKey(stack.getItem()) + "x" + stack.getCount());
            }
        }
        Collections.sort(inputs);
        return e.outputItemId() + ">" + e.outputCount() + ">" + e.category() + ">" + String.join("+", inputs)
                + ">" + String.join("+", e.fluidInputs()) + ">" + String.join("+", e.chemicalInputs());
    }

    /** 材料配方的稳定键（与 externalKey 同理：含 ItemStack 的 record NEVER 用 equals 去重）；
     *  逻辑已下沉为 {@link io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef#stableKey}
     *  （化学品合成 id 同源，保持一致） */
    private static String materialKey(io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef def) {
        return def.stableKey();
    }

    /** C2S 双击节点 → 打开处理样板编辑（定位/预填逻辑在部件实例侧 openPatternEditor） */
    public static void handleOpenPatternEditor(ServerPlayer player, OpenPatternEditor payload) {
        withPart(player, payload.pos(), payload.side(), part ->
                part.openPatternEditor(player, payload.itemId(), payload.recipeId(), payload.materialSpec()));
    }

    /** C2S 样板缓存滚动同步：改服务端菜单视图偏移并立即推送可见内容（双端一致，点击索引才对得上） */
    public static void handleSetCacheScroll(ServerPlayer player, SetCacheScroll payload) {
        if (player != null && player.containerMenu instanceof io.github.madoka520.ae2intelligence.menu.PatternCacheMenu menu) {
            menu.serverScrollTo(payload.scrollRows());
        }
    }

    /** C2S 杂物元件阈值：应用到玩家手中（主手/副手）的杂物存储元件上 */
    public static void handleSetMiscCellThreshold(ServerPlayer player,
            io.github.madoka520.ae2intelligence.network.records.SetMiscCellThreshold payload) {
        if (player == null) {
            return;
        }
        int value = Math.max(0, Math.min(payload.threshold(), 1_000_000_000));
        for (var hand : net.minecraft.world.InteractionHand.values()) {
            var held = player.getItemInHand(hand);
            if (held.getItem() instanceof io.github.madoka520.ae2intelligence.item.SmartStorageCellItem) {
                // 空置门禁（2026-10-25 用户定稿：类型上限随 Limit 动态导出，非空改 Limit
                // 会让存续元件的类型上限在玩家脚下移动——只许空置时改；例外=设 0 清空模式
                // （2026-10-27 用户定稿"物品上限可设 0 用于清空元件"——0 正是为非空元件准备的）
                if (value > 0
                        && io.github.madoka520.ae2intelligence.item.SmartStorageCellItem.hasStoredData(held)) {
                    player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                            "message.ae2intelligence.misc_cell.locked")
                            .withStyle(net.minecraft.ChatFormatting.RED));
                    return;
                }
                held.set(io.github.madoka520.ae2intelligence.AE2Intelligence.MISC_CELL_THRESHOLD.get(), value);
                return;
            }
        }
    }

    /** C2S 返回样板管理总览：子界面"返回"按钮——关当前容器后重发总览（部件仍在才回） */
    public static void handleReturnToManager(ServerPlayer player, ReturnToManager payload) {
        if (player == null) {
            return;
        }
        // 无声关容器（不发关闭包）：关闭包会走 setScreen(null)→grabMouse 把光标拉回
        // 窗口中心（返回总览时鼠标瞬移的根因，2026-09-12）
        player.doCloseContainer();
        io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal.reopenManager(
                player, payload.pos(), payload.side());
    }

    /** C2S 无线通用终端切换：自研界面里切到下一个/上一个已注册终端（见 compat/WutCycling） */
    public static void handleCycleWutTerminal(ServerPlayer player, CycleWutTerminal payload) {
        io.github.madoka520.ae2intelligence.compat.WutCycling.handle(player, payload.backward());
    }

    /** C2S 批量编码样板：定位部件后由 PatternBatchEncoder 编码投放（统计回报聊天栏），重发树 */
    public static void handleBatchEncode(ServerPlayer player, BatchEncodePatterns payload) {
        withPart(player, payload.pos(), payload.side(), part ->
                part.batchEncodePatterns(player, payload.entries()));
    }
}

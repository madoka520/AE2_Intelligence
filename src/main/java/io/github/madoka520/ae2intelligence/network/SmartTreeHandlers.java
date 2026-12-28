package io.github.madoka520.ae2intelligence.network;

import appeng.blockentity.networking.CableBusBlockEntity;
import io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory;
import io.github.madoka520.ae2intelligence.parts.ManagerTerminalSession;
import io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal;
import io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal;
import io.github.madoka520.ae2intelligence.parts.TreeTerminalSession;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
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
import io.github.madoka520.ae2intelligence.network.records.ExpandNode;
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
import io.github.madoka520.ae2intelligence.network.records.SelectWutTerminal;
import io.github.madoka520.ae2intelligence.network.records.CycleWutTerminal;
import io.github.madoka520.ae2intelligence.network.records.ChemicalRecipes;
import io.github.madoka520.ae2intelligence.network.records.BatchEncodePatterns;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;

/**
 * C2S 载荷的服务端处理。所有方法由 {@code SmartTreeNetwork#onRegisterPayloads} 直接引用。
 * <p>
 * 处理器都是同一骨架：按载荷锚点解析<b>会话宿主</b> → 应用变更 → 重发视图。
 * 锚点两形态（2026-12-07 无线自持改造）：有线 = 世界坐标定位部件；
 * 无线 = 按玩家 UUID 取 {@code WirelessTerminalSessions} 的物品自持会话——
 * 两者实现 {@link TreeTerminalSession}/{@link ManagerTerminalSession}，处理器体不区分形态
 * （兼容类引用经方法体惰性解析，缺 ae2wtlib 时不触发加载）。
 */
public final class SmartTreeHandlers {

    /** 工具类只放静态成员，禁止实例化 */
    private SmartTreeHandlers() {
    }

    /** 按载荷锚点解析树会话宿主（有线=部件世界定位；无线=玩家会话）并执行动作（失效静默忽略） */
    private static void withTree(TerminalAnchor anchor, ServerPlayer player,
                                 Consumer<TreeTerminalSession> action) {
        if (player == null) {
            return;
        }
        if (anchor.wireless()) {
            var session = io.github.madoka520.ae2intelligence.compat.WirelessTerminalSessions.tree(player);
            if (session != null) {
                action.accept(session);
            }
            return;
        }
        if (player.level().getBlockEntity(anchor.pos()) instanceof CableBusBlockEntity bus
                && bus.getPart(anchor.side()) instanceof PartSmartPatternEncodingTerminal part) {
            action.accept(part);
        }
    }

    /** 按载荷锚点解析树宿主（编码/管理两类收割载体皆可，等价旧 withHost）并执行动作 */
    private static void withHost(TerminalAnchor anchor, ServerPlayer player,
                                 Consumer<TreeTerminalSession> action) {
        withTree(anchor, player, action);
    }

    /** 按载荷锚点解析管理会话宿主并执行动作（失效静默忽略） */
    private static void withManager(TerminalAnchor anchor, ServerPlayer player,
                                    Consumer<ManagerTerminalSession> action) {
        if (player == null) {
            return;
        }
        if (anchor.wireless()) {
            var session = io.github.madoka520.ae2intelligence.compat.WirelessTerminalSessions.manager(player);
            if (session != null) {
                action.accept(session);
            }
            return;
        }
        if (player.level().getBlockEntity(anchor.pos()) instanceof CableBusBlockEntity bus
                && bus.getPart(anchor.side()) instanceof PartSmartPatternAccessTerminal part) {
            action.accept(part);
        }
    }

    /** C2S 请求样板关系图：打开时（refresh=false 全量）/ 界面开着时的轮询（refresh=true，
     *  服务端按边列表签名比对，图未变化不重发） */
    public static void handleRequestPatternList(ServerPlayer player, RequestPatternList payload) {
        withManager(payload.anchor(), player, session -> session.sendPatternGraph(player, payload.refresh()));
    }

    /** C2S 双击样板节点 → 编辑该条已有样板（匹配/载入/开菜单逻辑在会话实例侧） */
    public static void handleEditExistingPattern(ServerPlayer player, EditExistingPattern payload) {
        withManager(payload.anchor(), player,
                session -> session.editExistingPattern(player, payload.def(), payload.index()));
    }

    /** C2S 单击样板节点 → 取出该条样板到背包（匹配/移除逻辑在会话实例侧） */
    public static void handleTakePattern(ServerPlayer player, TakePattern payload) {
        withManager(payload.anchor(), player,
                session -> session.takePattern(player, payload.def(), payload.index()));
    }

    /** C2S 切换到融合的样板管理终端（校验 + 代开菜单在会话实例侧） */
    public static void handleSwitchPatternTerminal(ServerPlayer player, SwitchPatternTerminal payload) {
        withManager(payload.anchor(), player, session -> session.switchTerminal(player, payload.terminalId()));
    }

    /** C2S 切换到原版样板编码终端界面（部件以自身为宿主；无线以本终端物品堆为宿主） */
    public static void handleSwitchEncodingTerminal(ServerPlayer player, SwitchEncodingTerminal payload) {
        withTree(payload.anchor(), player, session -> session.switchToVanillaEncoding(player));
    }

    /** C2S 返回智能合成树：原版编码界面的"返回"按钮——关当前容器后重发开屏包（会话仍在才回） */
    public static void handleReturnToTree(ServerPlayer player, ReturnToTree payload) {
        if (player == null) {
            return;
        }
        // 无声关容器（不发关闭包），理由同 handleReturnToManager——防鼠标被拉回窗口中心
        player.doCloseContainer();
        if (payload.anchor().wireless()) {
            io.github.madoka520.ae2intelligence.compat.WirelessTerminalSessions.reopenTree(player);
        } else {
            PartSmartPatternEncodingTerminal.reopenTree(player, payload.anchor());
        }
    }

    /**
     * C2S 打开样板缓存空间（2026-10-13 缓存实体化）：解析会话宿主后，在其网络
     * 上找样板缓存器方块代开（真实容器链路——光标拿放/Shift 快移/拖拽分组走原版
     * 逻辑，缓存内容在缓存器方块自身库存）。打开包写 双锚点（终端锚=返回总览用 +
     * 缓存器锚=库存/stillValid 用）+ 缓存器维度。网络上没有缓存器时红字提示。
     */
    public static void handleOpenPatternCache(ServerPlayer player, OpenPatternCache payload) {
        withManager(payload.anchor(), player, session -> {
            // 频道门禁（2026-09-19 用户定稿"没频道不可能从终端访问缓存"）：有线 = 本终端
            // 主节点 isActive（有电+有频道）；无线 = 恒 true（2026-12-07 定稿对齐
            // "缓存器箱子语义/离线也能开"——链接成功即可开，缓存器 stillValid 自把关）
            if (!session.channelActive()) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                        "message.ae2intelligence.pattern_cache.no_channel")
                        .withStyle(net.minecraft.ChatFormatting.RED));
                return;
            }
            var machine = io.github.madoka520.ae2intelligence.parts.PatternBatchEncoder
                    .firstCacheMachine(session.grid());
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
                            id, inv, payload.anchor(), machinePos, true, machineDim);
                }

                @Override
                public net.minecraft.network.chat.Component getDisplayName() {
                    return net.minecraft.network.chat.Component.translatable("gui.ae2intelligence.pattern_cache");
                }
            }, buf -> {
                TerminalAnchor.STREAM_CODEC.encode(buf, payload.anchor());
                buf.writeBlockPos(machinePos);
                buf.writeBoolean(true);
                buf.writeResourceKey(machineDim);
            });
        });
    }

    /** 会话状态变更后的统一回推：持久化 + 重发整棵树 */
    private static void resendTree(ServerPlayer player, TreeTerminalSession session) {
        session.persist();
        session.resendTree(player);
    }

    /** C2S 请求重发网络存储清单（界面打开时/需要刷新时） */
    public static void handleRequestStorage(ServerPlayer player, RequestStorage payload) {
        withTree(payload.anchor(), player, session ->
                PacketDistributor.sendToPlayer(player, new StorageItems(session.collectStorage())));
    }

    /** C2S 请求合成树（2026-09-19 客户端驱动开屏）：存储清单 + 整树一次回应——
     *  面板已渲染出带加载动画的第一帧后才到达，服务端的重活（冷索引构建/解析）
     *  由动画覆盖 */
    public static void handleRequestTree(ServerPlayer player,
            io.github.madoka520.ae2intelligence.network.records.RequestTree payload) {
        withTree(payload.anchor(), player, session -> {
            PacketDistributor.sendToPlayer(player, new StorageItems(session.collectStorage()));
            SmartTreeNetwork.sendTreeData(player, session.serializeTree());
        });
    }

    /** C2S 设定合成树的目标物品（点击格子/搜索结果/JEI 拖拽三种入口都走这里） */
    public static void handleSetTarget(ServerPlayer player, SetTarget payload) {
        withTree(payload.anchor(), player, session -> {
            String key = payload.itemId();
            // 键形态校验（客户端载荷不可信）：物品 id 须为合法资源地址；材料键
            // （流体/化学品顶级目标）按自描述形态放行。畸形输入忽略不动目标
            if (!io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.isMaterialKey(key)
                    && ResourceLocation.tryParse(key) == null) {
                io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug("[目标] 拒绝畸形键: {}", key);
                return;
            }
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug("[目标] 设置: {}", key);
            session.setTargetKey(key);
            // 换目标不清空截断：截断/选择是全局缓存记忆，跨目标、跨终端保留；
            // 手动加载名单是会话级的，换目标清空（S-58：新目标按自动深度从头来）
            session.expansions().clear();
            resendTree(player, session);
        });
    }

    /**
     * C2S 加载一个未加载节点（TREE_SPEC S-58）：键记入会话展开名单 → 整树重解析重发。
     * 名单内的键不受自动深度与深度硬上限约束；预算若仍不足它照旧是未加载节点
     * （用户截断/拉黑腾出预算后自动展开），所以这里不做"一定展开得了"的假设
     */
    public static void handleExpandNode(ServerPlayer player, ExpandNode payload) {
        withTree(payload.anchor(), player, session -> {
            // 键形态校验（客户端载荷不可信，与设目标同口径）：物品 id 须为合法资源地址，
            // 材料键按自描述形态放行。畸形输入忽略
            String key = payload.key();
            if (!io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.isMaterialKey(key)
                    && ResourceLocation.tryParse(key) == null) {
                io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug("[未加载] 拒绝畸形键: {}", key);
                return;
            }
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug("[未加载] 加载: {}", key);
            session.expansions().add(key);
            resendTree(player, session);
        });
    }

    /** C2S 切换某物品/材料的手动截断（右键材料节点；与"依次截断"的深度机制相互独立） */
    public static void handleToggleTruncation(ServerPlayer player, ToggleTruncation payload) {
        withTree(payload.anchor(), player, session -> {
            // 材料截断：itemId 为自描述材料键（"键空间:id"），权威状态同样在记忆
            // （截断集合是字符串，材料键直接共存），无物品镜像（材料没有 Item 对象）
            if (io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.isMaterialKey(payload.itemId())) {
                if (player.getServer() != null) {
                    SmartTreeMemory.get(player.getServer()).toggleTruncation(payload.itemId());
                }
                resendTree(player, session);
                return;
            }
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(payload.itemId()));
            // 截断的权威状态在全局缓存记忆（跨终端共享），会话字段只是旧数据兜底镜像，
            // 必须按记忆的切换结果整体设置两侧。此前两侧各自独立 toggle：在"记忆有、
            // 镜像没有"的分叉态（如其它终端设置过的截断）取消时，镜像会先被置为已截断、
            // 下次解析又被播种回记忆——表现为"取消要按两次"
            if (player.getServer() != null) {
                boolean truncated = SmartTreeMemory.get(player.getServer()).toggleTruncation(payload.itemId());
                if (truncated) {
                    session.truncations().add(item);
                } else {
                    session.truncations().remove(item);
                }
            } else if (!session.truncations().remove(item)) {
                session.truncations().add(item);
            }
            resendTree(player, session);
        });
    }

    /** C2S 切换某物品的黑名单（Shift+左键/中键节点；入单时同步清掉截断——黑名单优先） */
    public static void handleToggleBlacklist(ServerPlayer player, ToggleBlacklist payload) {
        withTree(payload.anchor(), player, session -> {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(payload.itemId()));
            if (!session.blacklist().remove(item)) {
                session.blacklist().add(item);
                session.truncations().remove(item); // 黑名单优先于截断
                if (player.getServer() != null) {
                    SmartTreeMemory.get(player.getServer()).removeTruncation(payload.itemId());
                }
            }
            resendTree(player, session);
        });
    }

    /** C2S 切换机器黑名单（TREE_SPEC S-20）：记忆 toggle 后重发树；无会话镜像（记忆是唯一权威） */
    public static void handleToggleMachineBlacklist(ServerPlayer player, ToggleMachineBlacklist payload) {
        withTree(payload.anchor(), player, session -> {
            if (player.getServer() != null) {
                SmartTreeMemory.get(player.getServer()).toggleMachineBlacklist(payload.machineKey());
            }
            resendTree(player, session);
        });
    }

    /** C2S 为多配方物品/材料指定/清除配方（recipeId 空串 = 清除，恢复全部分支展开） */
    public static void handleSelectRecipe(ServerPlayer player, SelectRecipe payload) {
        withTree(payload.anchor(), player, session -> {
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
                        resendTree(player, session);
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
                    session.externalRecipes(), item) <= 1;
            // 配方 + 机器选择写入全局缓存记忆（跨终端共享），会话字段同步保留作旧数据兜底；
            // 换配方/清除配方时同步清除机器选择（机器选择依附于当前配方）
            if (player.getServer() != null) {
                var memory = SmartTreeMemory.get(player.getServer());
                String effective = singleGroup ? "" : payload.recipeId();
                // 机器级选择（配方未变只换机器；单配方组选择恒空语义同理）：只写记忆不重发
                // 树——重发会整树重建，客户端悬浮展开框闪烁/视口被拖动（2026-10-18 定稿）
                // "配方是否变化"按规范化后的值比（无条目 = 空串）：单配方组的选择恒为空，
                // 记忆无条目时 getSelection 返回 null，旧写法 "".equals(null) 恒 false——
                // 单配方组每点一次机器都整树重发，而客户端按"纯本地不重发"处理，重发到达
                // 时没有任何视口准备（2026-12-13 实锤，与客户端 NodeClicks 口径配对）
                String before = memory.getSelection(payload.itemId());
                boolean beforeEmpty = before == null || before.isEmpty();
                memory.setSelection(payload.itemId(), effective);
                memory.setMachine(payload.itemId(), payload.recipeId().isEmpty() ? "" : payload.machineId());
                boolean machineOnly = !payload.recipeId().isEmpty() && beforeEmpty == effective.isEmpty()
                        && (effective.isEmpty() || effective.equals(before));
                if (machineOnly) {
                    return;   // 记忆已落地，树不动
                }
            }
            if (payload.recipeId().isEmpty() || singleGroup) {
                session.recipeSelections().remove(item);
            } else {
                session.recipeSelections().put(item, ResourceLocation.parse(payload.recipeId()));
            }
            resendTree(player, session);
        });
    }

    /** 绿色样板节点的手动展开/收起：切换全局记忆中的覆盖标记后重解析推回 */
    public static void handleTogglePatternExpand(ServerPlayer player, TogglePatternExpand payload) {
        withTree(payload.anchor(), player, session -> {
            if (player.getServer() != null) {
                SmartTreeMemory.get(player.getServer()).togglePatternExpand(payload.itemId());
            }
            SmartTreeNetwork.sendTreeData(player, session.serializeTree());
        });
    }

    /**
     * C2S 接收客户端 EMI 收割的外部机器配方：合并暂存，只有合并到新条目才重发树。
     * 空合并不重发——收割在每次树更新后都会重发同一批配方，若无条件重发会形成
     * "收割→重发→收割"的级联重建，严重影响点选机器等连续操作。
     */
    public static void handleExternalRecipes(ServerPlayer player, ExternalRecipes payload) {
        withHost(payload.anchor(), player, host -> {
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
        withHost(payload.anchor(), player, host -> {
            int added = 0;
            for (var def : payload.defs()) {
                var byKind = host.materialRecipes().computeIfAbsent(def.kind(), k -> new java.util.LinkedHashMap<>());
                var list = byKind.computeIfAbsent(def.chemicalKey(), k -> new ArrayList<>());
                // 稳定键去重（含 ItemStack 的 record NEVER 用 equals——物品侧 externalKey 的
                // 同一教训，化学品侧曾漏掉：同样的收割每轮都被当"新增"，树陷入
                // 收割→重发→收割 的无限乒乓，客户端渲染线程被吃死）。
                // 合并时顺带按稳定键压缩既有列表：清掉 equals 时代已积累的重复条目
                String key = materialKey(def);
                var unique = new java.util.LinkedHashMap<String, MaterialRecipeDef>();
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
    private static int mergeExternalRecipes(TreeTerminalSession part,
                                            ExternalRecipes payload) {
        int added = 0;
        for (var def : payload.defs()) {
            var id = ResourceLocation.tryParse(def.outputItemId());
            if (id == null) {
                continue;
            }
            Item output = BuiltInRegistries.ITEM.get(id);
            var ext = new io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver.ExternalRecipe(
                    def.outputItemId(), def.outputCount(), def.inputs(),
                    def.category(), def.fluidInputs(), def.chemicalInputs());
            var list = part.ownExternalRecipes().computeIfAbsent(output, k -> new ArrayList<>());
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
    private static String externalKey(io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver.ExternalRecipe e) {
        var inputs = new ArrayList<String>();
        for (var stack : e.inputs()) {
            if (!stack.isEmpty()) {
                inputs.add(BuiltInRegistries.ITEM.getKey(stack.getItem()) + "x" + stack.getCount());
            }
        }
        Collections.sort(inputs);
        return e.outputItemId() + ">" + e.outputCount() + ">" + e.category() + ">" + String.join("+", inputs)
                + ">" + String.join("+", e.fluidInputs()) + ">" + String.join("+", e.chemicalInputs());
    }

    /** 材料配方的稳定键（与 externalKey 同理：含 ItemStack 的 record NEVER 用 equals 去重）；
     *  逻辑已下沉为 {@link MaterialRecipeDef#stableKey}
     *  （化学品合成 id 同源，保持一致） */
    private static String materialKey(MaterialRecipeDef def) {
        return def.stableKey();
    }

    /** C2S 双击节点 → 打开处理样板编辑（定位/预填逻辑在会话实例侧 openPatternEditor） */
    public static void handleOpenPatternEditor(ServerPlayer player, OpenPatternEditor payload) {
        withTree(payload.anchor(), player, session ->
                session.openPatternEditor(player, payload.itemId(), payload.recipeId(), payload.materialSpec()));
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
        for (var hand : net.minecraft.world.InteractionHand.values()) {
            var held = player.getItemInHand(hand);
            if (held.getItem() instanceof io.github.madoka520.ae2intelligence.item.SmartStorageCellItem) {
                // 动态钳幅 [0, maxLimitOf]（2026-10-27 用户实锤"误设清空模式没法恢复，必须先清空？"
                // ——空置门禁+拒改被精确约束取代）：maxLimit=物品位÷已存类型数，保证新 Limit 的
                // 类型上限不低于已存类型数（存量永不被设置失效）；下调与设 0 恒在范围内——
                // 误设清空模式直接改回原值即可（原值恒 ≤ maxLimit），无需先清空
                long max = io.github.madoka520.ae2intelligence.item.SmartStorageCellItem.maxLimitOf(held);
                int value = (int) Math.max(0, Math.min(payload.threshold(), max));
                held.set(io.github.madoka520.ae2intelligence.AE2Intelligence.MISC_CELL_THRESHOLD.get(), value);
                return;
            }
        }
    }

    /** C2S 返回样板管理总览：子界面"返回"按钮——关当前容器后重发总览（会话仍在才回） */
    public static void handleReturnToManager(ServerPlayer player, ReturnToManager payload) {
        if (player == null) {
            return;
        }
        // 无声关容器（不发关闭包）：关闭包会走 setScreen(null)→grabMouse 把光标拉回
        // 窗口中心（返回总览时鼠标瞬移的根因，2026-09-12）
        player.doCloseContainer();
        if (payload.anchor().wireless()) {
            io.github.madoka520.ae2intelligence.compat.WirelessTerminalSessions.reopenManager(player);
        } else {
            PartSmartPatternAccessTerminal.reopenManager(player, payload.anchor());
        }
    }

    /**
     * C2S 无线通用终端"终端选择小窗"里选一台终端（新版 ae2wtlib ≥19.5.0 路径）：逻辑与
     * ae2wtlib 新版按钮一致
     * （SelectTerminalPacket，见 compat/WutCycling）。定位器 = 打开当前界面的那台 WUT——
     * ae2wtlib 从当前菜单取，本模组自研界面没有服务端菜单，按载荷点明的发起侧（树屏/管理
     * 总览）取对应无线会话记下的那个（等价语义）
     */
    public static void handleSelectWutTerminal(ServerPlayer player, SelectWutTerminal payload) {
        var wutLocator = payload.manager()
                ? io.github.madoka520.ae2intelligence.compat.WirelessTerminalSessions.managerWutLocator(player)
                : io.github.madoka520.ae2intelligence.compat.WirelessTerminalSessions.treeWutLocator(player);
        io.github.madoka520.ae2intelligence.compat.WutCycling.select(player, wutLocator, payload.terminal());
    }

    /**
     * C2S 无线通用终端切换（旧版 ae2wtlib &lt;19.5.0 路径）：逻辑与旧版 ae2wtlib 自家按钮一致
     * （见 compat/WutCycling）。定位器 = 打开当前界面的那台 WUT——ae2wtlib 从当前菜单取，
     * 本模组自研界面没有服务端菜单，按载荷点明的发起侧（树屏/管理总览）取对应无线会话
     * 记下的那个（等价语义）
     */
    public static void handleCycleWutTerminal(ServerPlayer player, CycleWutTerminal payload) {
        var wutLocator = payload.manager()
                ? io.github.madoka520.ae2intelligence.compat.WirelessTerminalSessions.managerWutLocator(player)
                : io.github.madoka520.ae2intelligence.compat.WirelessTerminalSessions.treeWutLocator(player);
        io.github.madoka520.ae2intelligence.compat.WutCycling.cycle(player, wutLocator, payload.backward());
    }

    /** C2S 批量编码样板：解析会话后由 PatternBatchEncoder 编码投放（统计回报聊天栏），重发树 */
    public static void handleBatchEncode(ServerPlayer player, BatchEncodePatterns payload) {
        withTree(payload.anchor(), player, session ->
                session.batchEncodePatterns(player, payload.entries()));
    }
}

package io.github.madoka520.ae2intelligence.wireless;

import appeng.api.networking.IGrid;
import appeng.menu.locator.ItemMenuHostLocator;
import de.mari_023.ae2wtlib.api.terminal.ItemWUT;
import de.mari_023.ae2wtlib.api.terminal.ItemWT;
import io.github.madoka520.ae2intelligence.core.ModDataComponents;
import io.github.madoka520.ae2intelligence.core.ModIds;
import io.github.madoka520.ae2intelligence.compat.FusableTerminals;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import io.github.madoka520.ae2intelligence.network.records.TerminalAnchor;
import io.github.madoka520.ae2intelligence.network.records.BatchEncodePatterns;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternManager;
import io.github.madoka520.ae2intelligence.network.records.OpenScreen;
import io.github.madoka520.ae2intelligence.network.records.PatternDef;
import io.github.madoka520.ae2intelligence.network.records.StorageItems;
import io.github.madoka520.ae2intelligence.parts.ManagerTerminalSession;
import io.github.madoka520.ae2intelligence.parts.PartPatternEditor;
import io.github.madoka520.ae2intelligence.parts.PatternBatchEncoder;
import io.github.madoka520.ae2intelligence.parts.PatternGraphs;
import io.github.madoka520.ae2intelligence.parts.TreeTerminalSession;
import io.github.madoka520.ae2intelligence.wireless.WirelessEditorMenuHost;
import io.github.madoka520.ae2intelligence.wireless.WutCycling;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 无线智能终端的<b>物品自持会话</b>（2026-12-07 定稿"禁止保留部件依赖"）：无线终端
 * 链接上网络即可用，<b>不要求网络里存在有线部件</b>。按玩家 UUID 各持一个树会话与
 * 一个管理会话（一人一屏，新建覆盖旧会话）；持久状态随身存物品组件（目标/黑名单），
 * 收割暂存等会话态重开重建——与有线部件的 NBT 持久 + 会话暂存语义同构。
 * <p>
 * 处理器锚点解析：{@code TerminalAnchor.WIRELESS} 载荷 → 按玩家取会话 → 会话对象实现
 * {@link TreeTerminalSession}/{@link ManagerTerminalSession}，与部件同构。
 * 网格每次交互经定位堆重解析（{@code getLinkedGrid}：WIRELESS_LINK_TARGET 组件 →
 * 无线访问点 → grid，跨维度天然支持）；断链/找不到堆 → 红字提示"设备未链接"。
 * <p>
 * 类加载安全：本类仅在 ae2wtlib 在场时可达（两个无线物品缺库整体缺席；处理器侧经
 * 方法体级引用惰性解析，同 WutCycling 先例）。
 */
@EventBusSubscriber(modid = ModIds.MOD_ID)
public final class WirelessTerminalSessions {

    /** 工具类只放静态成员，禁止实例化 */
    private WirelessTerminalSessions() {
    }

    /** 树会话（编码终端），按玩家（登出清理） */
    private static final Map<UUID, TreeSession> TREES = new ConcurrentHashMap<>();
    /** 管理会话（管理终端），按玩家（登出清理） */
    private static final Map<UUID, ManagerSession> MANAGERS = new ConcurrentHashMap<>();

    /** 玩家登出：释放两个会话（持有的 ServerPlayer 引用随之可达回收） */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        TREES.remove(event.getEntity().getUUID());
        MANAGERS.remove(event.getEntity().getUUID());
    }

    // ---------- 打开入口（两个无线物品的 open() 调用） ----------

    /**
     * 打开无线树屏：建会话（覆盖旧）→ 发开屏包（无线锚 + WUT 槽位）。前置（关容器/链接校验）
     * 在物品 open() 做。{@code locator} = 打开本界面的定位器（右键时分派链递进来的同一个）
     * ——经 WUT 打开时由会话留作"切换终端"按钮的定位器（{@link WutCycling}，等价 ae2wtlib
     * 从当前菜单取 locator：永远是打开本界面的那台）
     */
    public static void openTree(ServerPlayer player, ItemStack stack, ItemMenuHostLocator locator) {
        boolean viaWut = stack.getItem() instanceof ItemWUT;
        if (viaWut) {
            // ae2wtlib 的循环/热键只遍历"已装进 WUT"的终端——注册≠装配，缺组件会被循环
            // 跳过（"切得出去切不回来"根因），经 WUT 打开时自动补装
            WutCycling.ensureInstalled(player, stack, "smart_pattern_encoding");
        }
        var session = new TreeSession(player, viaWut, viaWut ? locator : null);
        TREES.put(player.getUUID(), session);
        PacketDistributor.sendToPlayer(player,
                new OpenScreen(TerminalAnchor.WIRELESS, viaWut, wutSlot(session.wutLocator)));
    }

    /** 打开无线管理总览：建会话 → 发开屏包（无线锚 + 玩家视角切换清单 + WUT 槽位）。
     *  {@code locator} 语义同 {@link #openTree} */
    public static void openManager(ServerPlayer player, ItemStack stack, ItemMenuHostLocator locator) {
        boolean viaWut = stack.getItem() instanceof ItemWUT;
        if (viaWut) {
            WutCycling.ensureInstalled(player, stack, "smart_pattern_access");
        }
        var session = new ManagerSession(player, viaWut, viaWut ? locator : null);
        MANAGERS.put(player.getUUID(), session);
        PacketDistributor.sendToPlayer(player, new OpenPatternManager(
                TerminalAnchor.WIRELESS, session.switchableTerminalsFor(player), viaWut,
                wutSlot(session.wutLocator)));
    }

    /** WUT 定位器在玩家背包里的槽位（开屏载荷带给客户端：切换按钮 tooltip 与终端选择小窗
     *  据此取<b>同一台</b> WUT，对齐 ae2wtlib 用菜单宿主堆）。不是背包定位
     *  （如 curios 槽位）或非经 WUT 打开 = -1 */
    private static int wutSlot(@Nullable ItemMenuHostLocator locator) {
        Integer slot = locator == null ? null : locator.getPlayerInventorySlot();
        return slot == null ? -1 : slot;
    }

    /** 打开玩家树会话的那台无线通用终端的定位器（非经 WUT 打开 / 无会话 = null）——切换按钮用 */
    @Nullable
    public static ItemMenuHostLocator treeWutLocator(ServerPlayer player) {
        var session = TREES.get(player.getUUID());
        return session == null ? null : session.wutLocator;
    }

    /** 打开玩家管理会话的那台无线通用终端的定位器（非经 WUT 打开 / 无会话 = null）——切换按钮用 */
    @Nullable
    public static ItemMenuHostLocator managerWutLocator(ServerPlayer player) {
        var session = MANAGERS.get(player.getUUID());
        return session == null ? null : session.wutLocator;
    }

    // ---------- 处理器取会话 ----------

    /** 取玩家的树会话（没有 = 载荷早于开屏/已被覆盖，静默忽略） */
    @Nullable
    public static TreeSession tree(ServerPlayer player) {
        return TREES.get(player.getUUID());
    }

    /** 取玩家的管理会话 */
    @Nullable
    public static ManagerSession manager(ServerPlayer player) {
        return MANAGERS.get(player.getUUID());
    }

    /** 重开无线树屏（原版编码界面的返回按钮）：会话仍在才回，WUT 标记与槽位沿用会话记忆 */
    public static void reopenTree(ServerPlayer player) {
        var session = TREES.get(player.getUUID());
        if (session != null) {
            PacketDistributor.sendToPlayer(player, new OpenScreen(
                    TerminalAnchor.WIRELESS, session.viaWut, wutSlot(session.wutLocator)));
        }
    }

    /** 重开无线管理总览（返回按钮/编辑回切）：会话仍在才回，切换清单按玩家视角现算 */
    public static void reopenManager(ServerPlayer player) {
        var session = MANAGERS.get(player.getUUID());
        if (session != null) {
            PacketDistributor.sendToPlayer(player, new OpenPatternManager(
                    TerminalAnchor.WIRELESS, session.switchableTerminalsFor(player), session.viaWut,
                    wutSlot(session.wutLocator)));
        }
    }

    // ---------- 定位堆 ----------

    /** 终端种类（编码/管理）：定位堆与编辑宿主按种类匹配 */
    public enum Kind {
        TREE("smart_pattern_encoding") {
            @Override
            boolean matches(ItemStack stack) {
                return stack.getItem() instanceof WirelessSmartTerminalItem;
            }
        },
        MANAGER("smart_pattern_access") {
            @Override
            boolean matches(ItemStack stack) {
                return stack.getItem() instanceof WirelessSmartAccessTerminalItem;
            }
        };

        /** ae2wtlib 注册终端名（WUT 的 CURRENT_TERMINAL 组件值） */
        final String terminalName;

        Kind(String terminalName) {
            this.terminalName = terminalName;
        }

        abstract boolean matches(ItemStack stack);
    }

    /** 定位结果：背包槽位 + 堆（现拿的引用，只在本轮交互内有效）+ 是否经 WUT */
    public record Located(int slot, ItemStack stack, boolean viaWut) {
    }

    /**
     * 扫玩家背包定位无线智能终端堆（WutCycling 范式）：<b>优先"当前终端指向本终端"的
     * 万能终端</b>（切换按钮只在经它打开的会话出现，直接取第一台会在多 WUT 背包里切错
     * 对象，2026-09-12 实锤），回退第一台本终端物品堆。找不到返回 null（会话失效）。
     */
    @Nullable
    public static Located locate(ServerPlayer player, Kind kind) {
        var inv = player.getInventory();
        Located fallback = null;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.getItem() instanceof ItemWUT) {
                var current = stack.get(de.mari_023.ae2wtlib.api.AE2wtlibComponents.CURRENT_TERMINAL);
                if (current != null && kind.terminalName.equals(current.terminalName())) {
                    return new Located(i, stack, true);
                }
                continue;
            }
            if (kind.matches(stack) && fallback == null) {
                fallback = new Located(i, stack, false);
            }
        }
        return fallback;
    }

    /** 经定位堆解析链接网格（AE2 白送：组件 → 无线访问点 → grid，跨维度）；失败红字提示 */
    @Nullable
    public static IGrid linkedGrid(ServerPlayer player, @Nullable Located located) {
        if (located == null) {
            player.sendSystemMessage(Component.translatable(
                    "message.ae2intelligence.wireless.not_linked").withStyle(ChatFormatting.RED));
            return null;
        }
        if (!(located.stack().getItem() instanceof ItemWT item)) {
            return null;
        }
        var errors = new ArrayList<Component>();
        IGrid grid = item.getLinkedGrid(located.stack(), player.level(), errors::add);
        if (grid == null) {
            errors.forEach(player::sendSystemMessage);
        }
        return grid;
    }

    // ---------- 树会话 ----------

    /** 无线树会话：目标/黑名单随身（物品组件），收割暂存会话级，网格每次现解析 */
    public static final class TreeSession implements TreeTerminalSession {
        private final ServerPlayer player;
        private final boolean viaWut;
        /** 打开本会话的那台无线通用终端的定位器（经 WUT 打开才有；切换按钮用，见 WutCycling） */
        private final ItemMenuHostLocator wutLocator;
        private final Map<Item, List<RecipeTreeResolver.ExternalRecipe>> externalRecipes = new LinkedHashMap<>();
        private final Map<String, Map<String, List<io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef>>> materialRecipes = new LinkedHashMap<>();
        /** 黑名单会话副本（构造时从组件载入；处理器增删后 {@link #persist} 写回） */
        private final Set<Item> blacklist;
        /** 截断/配方选择镜像（无线没有"旧部件数据"，恒空、不参与解析——权威在全局记忆） */
        private final Set<Item> truncations = new HashSet<>();
        private final LinkedHashMap<Item, ResourceLocation> recipeSelections = new LinkedHashMap<>();
        /** 手动加载的节点键（S-58 未加载节点）：会话级不落盘，换目标清空 */
        private final Set<String> expansions = new HashSet<>();

        TreeSession(ServerPlayer player, boolean viaWut, @Nullable ItemMenuHostLocator wutLocator) {
            this.player = player;
            this.viaWut = viaWut;
            this.wutLocator = wutLocator;
            this.blacklist = new HashSet<>();
            var located = locate(player, Kind.TREE);
            if (located != null) {
                var ids = located.stack().get(ModDataComponents.SMART_BLACKLIST.get());
                if (ids != null) {
                    for (String id : ids) {
                        var rl = ResourceLocation.tryParse(id);
                        if (rl != null) {
                            this.blacklist.add(BuiltInRegistries.ITEM.get(rl));
                        }
                    }
                }
            }
        }

        @Override
        public TerminalAnchor anchor() {
            return TerminalAnchor.WIRELESS;
        }

        @Override
        public Level level() {
            return this.player.serverLevel();
        }

        @Override
        public IGrid grid() {
            return linkedGrid(this.player, locate(this.player, Kind.TREE));
        }

        @Override
        public String targetKey() {
            var located = locate(this.player, Kind.TREE);
            return located == null ? null
                    : located.stack().get(ModDataComponents.SMART_TARGET.get());
        }

        @Override
        public void setTargetKey(String targetKey) {
            var located = locate(this.player, Kind.TREE);
            if (located != null) {
                located.stack().set(ModDataComponents.SMART_TARGET.get(), targetKey);
            }
        }

        @Override
        public Set<Item> blacklist() {
            return this.blacklist;
        }

        @Override
        public Set<Item> truncations() {
            return this.truncations;
        }

        @Override
        public LinkedHashMap<Item, ResourceLocation> recipeSelections() {
            return this.recipeSelections;
        }

        @Override
        public Set<String> expansions() {
            return this.expansions;
        }

        /** 无线持久化 = 黑名单副本写回定位堆组件 */
        @Override
        public void persist() {
            var located = locate(this.player, Kind.TREE);
            if (located != null) {
                var ids = new ArrayList<String>(this.blacklist.size());
                for (Item item : this.blacklist) {
                    ids.add(BuiltInRegistries.ITEM.getKey(item).toString());
                }
                located.stack().set(ModDataComponents.SMART_BLACKLIST.get(), ids);
            }
        }

        @Override
        public Map<Item, List<RecipeTreeResolver.ExternalRecipe>> ownExternalRecipes() {
            return this.externalRecipes;
        }

        @Override
        public Map<String, Map<String, List<io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef>>> materialRecipes() {
            return this.materialRecipes;
        }

        @Override
        public void openPatternEditor(ServerPlayer player, String itemId, String recipeId, String materialSpec) {
            // 编辑宿主 = 物品宿主（定位堆 → 宿主，logic 从 pattern_editor_state 组件载入）；
            // 定位堆失效（物品不在背包）→ 不开编辑
            var located = locate(player, Kind.TREE);
            if (located == null) {
                return;
            }
            var host = WirelessEditorMenuHost.create(player,
                    appeng.menu.locator.MenuLocators.forInventorySlot(located.slot()));
            if (host == null) {
                return;
            }
            PartPatternEditor.open(this, host, player, itemId, recipeId, materialSpec);
        }

        /** 切原版编码界面：以本终端物品堆为宿主代开（{@code forInventorySlot} → getMenuHost） */
        @Override
        public void switchToVanillaEncoding(ServerPlayer player) {
            var located = locate(player, Kind.TREE);
            if (located == null) {
                return;
            }
            appeng.menu.MenuOpener.open(
                    appeng.menu.me.items.PatternEncodingTermMenu.TYPE, player,
                    appeng.menu.locator.MenuLocators.forInventorySlot(located.slot()));
        }

        @Override
        public void batchEncodePatterns(ServerPlayer player, List<BatchEncodePatterns.Entry> entries) {
            PatternBatchEncoder.run(this, player, entries);
            io.github.madoka520.ae2intelligence.network.records.TreeDataPayload
                    .send(player, this.serializeTree());
            // 批量会消耗空白样板并向网络投放——顺带推存储清单（与部件版同款）
            PacketDistributor.sendToPlayer(player, new StorageItems(this.collectStorage()));
        }

        boolean viaWut() {
            return this.viaWut;
        }
    }

    // ---------- 管理会话 ----------

    /** 无线管理会话：签名比对防轮询空转，编辑走物品宿主（编辑器状态在物品组件） */
    public static final class ManagerSession implements ManagerTerminalSession {
        private final ServerPlayer player;
        private final boolean viaWut;
        /** 打开本会话的那台无线通用终端的定位器（经 WUT 打开才有；切换按钮用，见 WutCycling） */
        private final ItemMenuHostLocator wutLocator;
        private long viewerSignature = Long.MIN_VALUE;

        ManagerSession(ServerPlayer player, boolean viaWut, @Nullable ItemMenuHostLocator wutLocator) {
            this.player = player;
            this.viaWut = viaWut;
            this.wutLocator = wutLocator;
        }

        @Override
        public TerminalAnchor anchor() {
            return TerminalAnchor.WIRELESS;
        }

        @Override
        public Level level() {
            return this.player.serverLevel();
        }

        @Override
        public IGrid grid() {
            return linkedGrid(this.player, locate(this.player, Kind.MANAGER));
        }

        @Override
        public void sendPatternGraph(ServerPlayer player, boolean refreshOnly) {
            var scan = PatternGraphs.scanPatterns(this.grid(), player.serverLevel());
            long signature = PatternGraphs.signatureOf(scan);
            if (refreshOnly && this.viewerSignature == signature) {
                return;   // 内容未变化：不重发
            }
            this.viewerSignature = signature;
            PatternGraphs.sendChunks(player, this.anchor(), scan);
        }

        /**
         * 双击总览节点 → 就地编辑：<b>物品宿主</b>编辑链——原样板装进本终端物品宿主的
         * "已编码样板槽"（AE2 原生链路，槽位变更自动把样板载入编辑器）→ 落盘组件 →
         * 以 {@code forInventorySlot} 打开 SmartPatternEditMenu（菜单构造再建宿主、从组件
         * 载入——状态经组件往返不丢）。编码保存写回供应器原槽位（见菜单侧）。
         */
        @Override
        public void editExistingPattern(ServerPlayer player, PatternDef target, int index) {
            var scan = PatternGraphs.scanPatterns(this.grid(), player.serverLevel());
            var ref = PatternGraphs.matchPatternRef(scan, target, index);
            ItemStack stack = ref == null ? null : ref.stack();
            if (stack == null) {
                player.sendSystemMessage(Component.translatable(
                                "message.ae2intelligence.manager.pattern_gone")
                        .withStyle(ChatFormatting.RED));
                return;
            }
            var located = locate(player, Kind.MANAGER);
            var host = located == null ? null : WirelessEditorMenuHost.create(player,
                    appeng.menu.locator.MenuLocators.forInventorySlot(located.slot()));
            if (host == null) {
                player.sendSystemMessage(Component.translatable(
                                "message.ae2intelligence.wireless.not_linked")
                        .withStyle(ChatFormatting.RED));
                return;
            }
            var encodedSlot = host.getLogic().getEncodedPatternInv();
            ItemStack existing = encodedSlot.getStackInSlot(0);
            if (!existing.isEmpty()) {
                // 让位：输出槽里原有内容（上次编码的样板/空白）还给玩家，不凭空吞掉
                player.getInventory().placeItemBackInInventory(existing);
            }
            encodedSlot.setItemDirect(0, stack.copy());
            host.markForSave();   // 装载的样板进组件——菜单构造再建宿主时可见
            io.github.madoka520.ae2intelligence.menu.SmartPatternEditMenu.openFor(player,
                    host.locator(), stack, this.anchor(),
                    this.switchableTerminalsFor(player), this.isViaWutSession(player.getUUID()),
                    wutSlot(this.wutLocator));
        }

        @Override
        public void takePattern(ServerPlayer player, PatternDef target, int index) {
            var scan = PatternGraphs.scanPatterns(this.grid(), player.serverLevel());
            var ref = PatternGraphs.matchPatternRef(scan, target, index);
            if (ref == null) {
                player.sendSystemMessage(Component.translatable(
                                "message.ae2intelligence.manager.pattern_gone")
                        .withStyle(ChatFormatting.RED));
                return;
            }
            ref.container().getTerminalPatternInventory().setItemDirect(ref.slot(), ItemStack.EMPTY);
            player.getInventory().placeItemBackInInventory(ref.stack());
            this.sendPatternGraph(player, true);
        }

        /**
         * 切换融合终端：<b>全部以物品宿主代开</b>——itemHosted 条目（ae2wtlib 无线管理
         * 终端）找那台无线堆；部件类条目（原版/ExtendedAE 等）以本会话定位堆为宿主
         * （{@code forInventorySlot} → getMenuHost 返回的宿主实现 IPatternAccessTermMenuHost，
         * 对方菜单按公开接口解析宿主，与部件同契约）。
         */
        @Override
        public void switchTerminal(ServerPlayer player, String terminalId) {
            if (!this.switchableTerminalsFor(player).contains(terminalId)) {
                return;
            }
            var entry = FusableTerminals.byId(terminalId);
            if (entry == null) {
                player.sendSystemMessage(Component.translatable(
                                "message.ae2intelligence.manager.mod_missing")
                        .withStyle(ChatFormatting.RED));
                return;
            }
            if (entry.itemHosted()) {
                var inv = player.getInventory();
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    if (io.github.madoka520.ae2intelligence.compat.WirelessSmartAccessTerminals
                            .isWirelessSmartAccess(inv.getItem(i))) {
                        appeng.menu.MenuOpener.open(entry.menu(), player,
                                appeng.menu.locator.MenuLocators.forInventorySlot(i));
                        return;
                    }
                }
            }
            // 部件类条目：本会话定位堆当宿主（物品 getMenuHost 提供公开契约宿主）
            var located = locate(player, Kind.MANAGER);
            if (located == null) {
                return;
            }
            appeng.menu.MenuOpener.open(entry.menu(), player,
                    appeng.menu.locator.MenuLocators.forInventorySlot(located.slot()));
        }

        /** 玩家视角切换清单：内置原版 + 背包无线管理终端随身融合（无线无部件融合） */
        @Override
        public List<String> switchableTerminalsFor(Player player) {
            var out = new ArrayList<String>();
            out.add(FusableTerminals.BUILTIN);
            for (String id : io.github.madoka520.ae2intelligence.compat.WirelessSmartAccessTerminals
                    .fusedIdsIn(player)) {
                if (!out.contains(id)) {
                    out.add(id);
                }
            }
            return out;
        }

        @Override
        public boolean isViaWutSession(UUID player) {
            return this.viaWut;
        }
    }
}

package io.github.madoka520.ae2intelligence.parts;

import appeng.api.networking.IGrid;
import appeng.parts.reporting.PatternAccessTerminalPart;
import io.github.madoka520.ae2intelligence.network.TerminalAnchor;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternManager;
import io.github.madoka520.ae2intelligence.network.records.PatternDef;
/**
 * 智能样板管理终端的部件本体。
 * <p>
 * 继承 AE2 的样板管理终端部件（模型/配置/联动行为原版同款）。右键打开<b>样板总览</b>：
 * 节点 = 网络里的<b>每条样板</b>（图标 = 产物），按<b>产物模组</b>分组框展示（每模组一框），
 * 同模组样板间"产物 → 输入"的关系连线。服务端只发样板清单 + 下标对连线
 * （PatternGraph 分块），客户端自建视图——不复用合成树的行协议/节点构建。
 * <p>
 * 双击样板节点 = <b>就地编辑</b>该条样板（{@link #editExistingPattern}）：重扫匹配出真实样板堆，
 * 载入同网络的样板编码终端（AE2 原生"已编码样板槽"编辑链路）并打开 SmartPatternEditMenu——
 * 编码保存写回供应器原槽位，原样板被更新而非复制。
 * 左键单击样板节点 = <b>取出</b>该条样板（{@link #takePattern}）：从供应器槽位移除放入背包。
 * <p>
 * 2026-12-07 无线自持改造：实现 {@link ManagerTerminalSession}——扫描/匹配/签名/分块推送
 * 纯逻辑上移 {@link PatternGraphs}，与无线会话共享；部件本体只保留生命周期/NBT/实例侧逻辑。
 */
public class PartSmartPatternAccessTerminal extends PatternAccessTerminalPart
        implements ManagerTerminalSession {

    /**
     * 每个查看者（开着管理界面）上次下发的清单签名：轮询请求时内容未变化不重发
     * （客户端 2s 一次心跳轮询；初始打开强制全量）。每次请求顺带清理离线查看者
     */
    private final Map<UUID, Long> viewerSignatures = new LinkedHashMap<>();

    /**
     * <b>融合终端清单</b>（合成叠加而来，见 crafting/SmartTerminalFusionRecipe）：
     * 界面出现"切换终端"按钮，点击以本部件为宿主代开对应终端的菜单（继承 AE2
     * 样板访问终端部件 = 天然 {@code IPatternAccessTermMenuHost}，AE2 家族菜单都能挂）。
     * 物品放置时经 importSettings 从物品组件读入、拆除时经 exportSettings 写回，
     * 世界里走部件 NBT
     */
    private final List<String> fusedTerminals = new ArrayList<>();

    /** 当前处于"经万能终端打开"会话的玩家（WUT 切换按钮可见性；非 WUT 打开即移除） */
    private final java.util.Set<java.util.UUID> viaWutViewers = new java.util.HashSet<>();

    /** AE2 部件框架要求的构造（PartItem 工厂创建部件实例时调用） */
    public PartSmartPatternAccessTerminal(appeng.api.parts.IPartItem<?> partItem) {
        super(partItem);
    }

    // ---------- ManagerTerminalSession：锚点与网格 ----------

    /** 有线锚 = 部件的世界坐标 */
    @Override
    public TerminalAnchor anchor() {
        var tile = this.getHost().getBlockEntity();
        return TerminalAnchor.of(tile.getBlockPos(), this.getSide());
    }

    @Override
    public net.minecraft.world.level.Level level() {
        return this.getLevel();
    }

    @Override
    public IGrid grid() {
        return this.getMainNode().getGrid();
    }

    /** 频道门禁 = 主节点 isActive（有电+有频道） */
    @Override
    public boolean channelActive() {
        return this.getMainNode().isActive();
    }

    @Override
    public boolean isViaWutSession(UUID player) {
        return this.viaWutViewers.contains(player);
    }

    // ---------- 打开/重开 ----------

    /** 玩家空手右键部件（服务端，有线路径）：打开样板管理界面（非万能终端会话） */
    @Override
    public boolean onUseWithoutItem(Player player, Vec3 pos) {
        if (player instanceof ServerPlayer serverPlayer) {
            this.openManager(serverPlayer, false);
        }
        return true;
    }

    /**
     * 打开样板管理总览（服务端统一入口）：{@code viaWut} = 本次经万能终端分派打开
     * ——界面只在该会话显示 WUT 切换按钮（2026-09-12 用户定稿"普通终端不应有"）。
     * 会话标记按玩家记忆，供返回按钮/编辑回切等重开链路保持一致；非 WUT 打开即清除。
     */
    public void openManager(ServerPlayer player, boolean viaWut) {
        if (viaWut) {
            this.viaWutViewers.add(player.getUUID());
        } else {
            this.viaWutViewers.remove(player.getUUID());
        }
        PacketDistributor.sendToPlayer(player, new OpenPatternManager(
                this.anchor(), this.switchableTerminalsFor(player), viaWut));
    }

    // ---------- 融合终端（合成叠加的其它样板管理终端） ----------

    /** 当前融合清单（拷贝；空表 = 无切换按钮） */
    public List<String> fusedTerminals() {
        return List.copyOf(this.fusedTerminals);
    }

    /**
     * <b>切换目标清单</b>（内置 + 融合）：内置 = AE2 原版样板访问终端（本部件继承自它，
     * 免费可切，未融合任何终端也存在，界面按钮恒出现）；融合 = 合成叠加的其它终端。
     * 载荷下发与切换校验统一用这份清单。
     */
    public List<String> switchableTerminals() {
        var out = new ArrayList<String>(this.fusedTerminals.size() + 1);
        out.add(io.github.madoka520.ae2intelligence.compat.FusableTerminals.BUILTIN);
        out.addAll(this.fusedTerminals);
        return out;
    }

    /**
     * <b>玩家视角</b>的切换目标清单：部件清单之上，并入玩家背包里无线智能样板管理终端
     * 携带的融合清单（无线终端的融合能力随身生效——在背包里就并入，无线远程打开与
     * 部件本体右键同语义；多台无线终端各带各的融合，全部生效）。开屏下发、切换校验、
     * 编辑会话回切总览统一走这份。
     */
    @Override
    public List<String> switchableTerminalsFor(Player player) {
        var out = this.switchableTerminals();
        for (String id : io.github.madoka520.ae2intelligence.item.WirelessSmartAccessTerminals
                .fusedIdsIn(player)) {
            if (!out.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    /**
     * 切换到某个样板管理终端：以<b>本部件为宿主</b>直接代开对方的菜单（对方菜单
     * 按 {@code IPatternAccessTermMenuHost} 解析宿主——本部件继承 AE2 样板访问终端
     * 部件天然满足；菜单经 MenuOpener 打开，AE2 家族菜单各自注册过 opener）。
     * 切回 = 关掉对方界面重新右键本部件。
     */
    @Override
    public void switchTerminal(ServerPlayer player, String terminalId) {
        if (!this.switchableTerminalsFor(player).contains(terminalId)) {
            return;
        }
        var entry = io.github.madoka520.ae2intelligence.compat.FusableTerminals.byId(terminalId);
        if (entry == null) {
            player.sendSystemMessage(Component.translatable(
                            "message.ae2intelligence.manager.mod_missing")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        // 物品宿主菜单（2026-10-20，如 ae2wtlib 无线样板管理终端的 WATMenu）：以玩家
        // 背包里的无线智能管理终端堆为宿主 MenuOpener 代开——ae2wtlib 的
        // checkPreconditions 只校验其自家 tryOpen 入口，菜单类型的宿主工厂不挑物品。
        // 背包里没有无线智能管理终端（纯有线融合）时兜底原版样板访问界面（本部件宿主）
        if (entry.itemHosted()) {
            var inv = player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (io.github.madoka520.ae2intelligence.item.WirelessSmartAccessTerminals
                        .isWirelessSmartAccess(inv.getItem(i))) {
                    appeng.menu.MenuOpener.open(entry.menu(), player,
                            appeng.menu.locator.MenuLocators.forInventorySlot(i));
                    return;
                }
            }
            appeng.menu.MenuOpener.open(
                    appeng.menu.implementations.PatternAccessTermMenu.TYPE, player,
                    appeng.menu.locator.MenuLocators.forPart(this));
            return;
        }
        appeng.menu.MenuOpener.open(entry.menu(), player,
                appeng.menu.locator.MenuLocators.forPart(this));
    }

    /** 重开样板管理总览（返回按钮/编码完成回切用；锚点部件仍在才回；清单按玩家视角
     *  合并——无线携带的融合同样生效；WUT 会话标记沿用部件记忆保持按钮可见性一致） */
    public static void reopenManager(ServerPlayer player, TerminalAnchor anchor) {
        if (!anchor.wireless() && player.level().getBlockEntity(anchor.pos()) instanceof appeng.blockentity.networking.CableBusBlockEntity bus
                && bus.getPart(anchor.side()) instanceof PartSmartPatternAccessTerminal part) {
            PacketDistributor.sendToPlayer(player, new OpenPatternManager(
                    anchor, part.switchableTerminalsFor(player), part.isViaWutSession(player.getUUID())));
        }
    }

    // ---------- NBT 持久化 ----------

    /** 载入部件 NBT：融合清单（世界里走部件存储，物品形态在物品组件） */
    @Override
    public void readFromNBT(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.readFromNBT(tag, registries);
        this.fusedTerminals.clear();
        for (Tag t : tag.getList("FusedTerminals", Tag.TAG_STRING)) {
            this.fusedTerminals.add(t.getAsString());
        }
    }

    /** 写出部件 NBT：融合清单 */
    @Override
    public void writeToNBT(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.writeToNBT(tag, registries);
        var list = new net.minecraft.nbt.ListTag();
        for (String id : this.fusedTerminals) {
            list.add(net.minecraft.nbt.StringTag.valueOf(id));
        }
        tag.put("FusedTerminals", list);
    }

    /** 放置：从物品组件读入融合清单（AE2 放置链路自动带物品组件调用） */
    @Override
    public void importSettings(appeng.util.SettingsFrom mode,
                               net.minecraft.core.component.DataComponentMap input,
                               @Nullable Player player) {
        super.importSettings(mode, input, player);
        if (mode == appeng.util.SettingsFrom.DISMANTLE_ITEM) {
            var data = input.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            if (data != null) {
                this.fusedTerminals.clear();
                for (Tag t : data.copyTag().getList(
                        io.github.madoka520.ae2intelligence.compat.FusableTerminals.TAG, Tag.TAG_STRING)) {
                    this.fusedTerminals.add(t.getAsString());
                }
                this.getHost().markForSave();
            }
        }
    }

    /** 拆除/掉落：融合清单写回物品组件（AE2 掉落链路自动调用） */
    @Override
    public void exportSettings(appeng.util.SettingsFrom mode,
                               net.minecraft.core.component.DataComponentMap.Builder builder) {
        super.exportSettings(mode, builder);
        if (mode == appeng.util.SettingsFrom.DISMANTLE_ITEM && !this.fusedTerminals.isEmpty()) {
            var tag = new net.minecraft.nbt.CompoundTag();
            var list = new net.minecraft.nbt.ListTag();
            for (String id : this.fusedTerminals) {
                list.add(net.minecraft.nbt.StringTag.valueOf(id));
            }
            tag.put(io.github.madoka520.ae2intelligence.compat.FusableTerminals.TAG, list);
            builder.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                    net.minecraft.world.item.component.CustomData.of(tag));
        }
    }

    // ---------- 总览推送 / 编辑 / 取出 ----------

    /**
     * 扫描网络全部样板（类型/产物/输入）→ 分块推送。
     * <b>变化感知</b>（2026-09-10，用户实锤"加了样板不刷新"）：轮询请求
     * （refreshOnly）时按查看者上次下发的清单签名比对——内容没变不重发，
     * 变了（增删样板/改样板输入）全量重发；初始打开强制全量。
     */
    @Override
    public void sendPatternGraph(ServerPlayer player, boolean refreshOnly) {
        // 清理离线查看者的签名（防长期泄漏）
        if (player.server != null) {
            this.viewerSignatures.keySet().removeIf(
                    uuid -> player.server.getPlayerList().getPlayer(uuid) == null);
        }
        var scan = PatternGraphs.scanPatterns(this.grid(), player.serverLevel());
        long signature = PatternGraphs.signatureOf(scan);
        if (!refreshOnly) {
            var byMod = new LinkedHashMap<String, Integer>();
            for (var def : scan.defs()) {
                byMod.merge(PatternGraphs.namespaceOf(def.outputItemId()), 1, Integer::sum);
            }
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[样板管理] 打开扫描: 样板容器 {} 个(可见 {}), 样板槽 {} 格, 解码成功 {} 条(失败 {}), 模组 {} 个, 连线 {} 条: {}",
                    scan.containers(), scan.visible(), scan.slots(), scan.decoded(), scan.failed(),
                    byMod.size(), scan.links().size(), byMod);
        }
        Long lastSent = this.viewerSignatures.get(player.getUUID());
        if (refreshOnly && lastSent != null && lastSent == signature) {
            return;   // 内容未变化：不重发，客户端界面保持现状
        }
        if (refreshOnly) {
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug(
                    "[样板管理] 清单变化，重发: 样板 {} 条, 连线 {} 条", scan.defs().size(), scan.links().size());
        }
        this.viewerSignatures.put(player.getUUID(), signature);
        PatternGraphs.sendChunks(player, this.anchor(), scan);
    }

    /**
     * 双击总览节点 → <b>就地编辑</b>该条已有样板：重扫网络按下标/内容匹配出真实样板堆，
     * 放进同网络样板编码终端的"已编码样板槽"——AE2 原生编辑链路（槽位变更自动把
     * 样板的输入/输出/模式载入编辑器），随后打开 {@link io.github.madoka520.ae2intelligence.menu.SmartPatternEditMenu}：
     * 编码保存时把新样板<b>写回供应器里原样板所在槽位</b>（不耗空白样板、原样板被更新
     * 而非复制一份）。
     */
    @Override
    public void editExistingPattern(ServerPlayer player, PatternDef target, int index) {
        var scan = PatternGraphs.scanPatterns(this.grid(), player.serverLevel());
        PatternGraphs.PatternRef ref = PatternGraphs.matchPatternRef(scan, target, index);
        ItemStack stack = ref == null ? null : ref.stack();
        if (stack == null) {
            player.sendSystemMessage(Component.translatable(
                            "message.ae2intelligence.manager.pattern_gone")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        var editor = findEncodingTerminal();
        if (editor == null) {
            player.sendSystemMessage(Component.translatable(
                            "message.ae2intelligence.manager.no_editor")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        var encodedSlot = editor.getLogic().getEncodedPatternInv();
        ItemStack existing = encodedSlot.getStackInSlot(0);
        if (!existing.isEmpty()) {
            // 让位：输出槽里原有内容（上次编码的样板/空白）还给玩家，不凭空吞掉
            player.getInventory().placeItemBackInInventory(existing);
        }
        encodedSlot.setItemDirect(0, stack.copy());
        io.github.madoka520.ae2intelligence.menu.SmartPatternEditMenu.openFor(player,
                appeng.menu.locator.MenuLocators.forPart(editor), stack, this.anchor(),
                this.switchableTerminalsFor(player), this.isViaWutSession(player.getUUID()), -1);
    }

    /**
     * 单击总览节点 → <b>取出该条样板</b>：重扫匹配出真实样板定位，从供应器槽位移除
     * 整堆并放进玩家背包（背包满则掉落在脚下）。移除经供应器库存监听自动存档 +
     * 网络即刻不再供应该样板；移除后<b>立即重发总览清单</b>（节点即刻消失，
     * 不等 2s 轮询）。
     */
    @Override
    public void takePattern(ServerPlayer player, PatternDef target, int index) {
        var scan = PatternGraphs.scanPatterns(this.grid(), player.serverLevel());
        PatternGraphs.PatternRef ref = PatternGraphs.matchPatternRef(scan, target, index);
        if (ref == null) {
            player.sendSystemMessage(Component.translatable(
                            "message.ae2intelligence.manager.pattern_gone")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        // 先匹配后移除：同一次扫描的定位就是当前真实槽位，清空即"取出"
        ref.container().getTerminalPatternInventory().setItemDirect(ref.slot(), ItemStack.EMPTY);
        player.getInventory().placeItemBackInInventory(ref.stack());
        // 立即重发总览：清单签名已变，直接推送新清单（节点即刻消失，不等 2s 轮询）
        this.sendPatternGraph(player, true);
    }

    /** 找同网络可用的样板编码终端：智能样板编码终端优先（自家终端），AE2 原版样板编码终端兜底 */
    @Nullable
    private appeng.parts.encoding.PatternEncodingTerminalPart findEncodingTerminal() {
        var grid = this.grid();
        if (grid == null) {
            return null;
        }
        appeng.parts.encoding.PatternEncodingTerminalPart fallback = null;
        for (Class<?> machineClass : grid.getMachineClasses()) {
            if (!appeng.parts.encoding.PatternEncodingTerminalPart.class.isAssignableFrom(machineClass)) {
                continue;
            }
            for (var machine : grid.getMachines(machineClass)) {
                if (machine instanceof PartSmartPatternEncodingTerminal smart) {
                    return smart;
                }
                if (machine instanceof appeng.parts.encoding.PatternEncodingTerminalPart part && fallback == null) {
                    fallback = part;
                }
            }
        }
        return fallback;
    }
}

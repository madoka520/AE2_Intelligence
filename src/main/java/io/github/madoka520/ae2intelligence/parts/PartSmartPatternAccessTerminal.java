package io.github.madoka520.ae2intelligence.parts;

import appeng.api.networking.IGridNode;
import appeng.helpers.patternprovider.PatternContainer;
import appeng.parts.reporting.PatternAccessTerminalPart;
import io.github.madoka520.ae2intelligence.crafting.PatternTypeInference;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternManager;
import io.github.madoka520.ae2intelligence.network.records.PatternDef;
import io.github.madoka520.ae2intelligence.network.records.PatternLink;
import io.github.madoka520.ae2intelligence.network.records.PatternGraph;
import io.github.madoka520.ae2intelligence.network.records.RequestPatternList;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;
/**
 * 智能样板管理终端的部件本体。
 * <p>
 * 继承 AE2 的样板管理终端部件（模型/配置/联动行为原版同款）。右键打开<b>样板总览</b>：
 * 节点 = 网络里的<b>每条样板</b>（图标 = 产物），按<b>产物模组</b>分组框展示（每模组一框），
 * 同模组样板间"产物 → 输入"的关系连线。服务端只发样板清单 + 下标对连线
 * （PatternGraph 分块），客户端自建视图——不复用合成树的行协议/节点构建。
 * <p>
 * 样板类型（配方类型：压印/合成/熔炼…）仅作节点 tooltip 的说明：合成系样板
 * （合成/锻造/切石）直接按样板类判型；处理样板不存配方 id，按"产物 + 输入物品集合"
 * 反查配方索引（{@link PatternTypeInference}），未命中显示为"自定义样板"。
 * <p>
 * 双击样板节点 = <b>就地编辑</b>该条样板（{@link #editExistingPattern}）：重扫匹配出真实样板堆，
 * 载入同网络的样板编码终端（AE2 原生"已编码样板槽"编辑链路）并打开 SmartPatternEditMenu——
 * 编码保存写回供应器原槽位，原样板被更新而非复制。
 * 左键单击样板节点 = <b>取出</b>该条样板（{@link #takePattern}）：从供应器槽位移除放入背包。
 */
public class PartSmartPatternAccessTerminal extends PatternAccessTerminalPart
        implements SmartTreeHost, io.github.madoka520.ae2intelligence.crafting.PatternCaches.Anchor {

    /** 样板数上限（超限截断并告警） */
    private static final int MAX_PATTERNS = 2000;
    /** 单包样板数上限 */
    private static final int PATTERNS_PER_PACKET = 128;
    /** 连线数上限（随末块发送，超限截断） */
    private static final int MAX_LINKS = 2000;

    /** 收割暂存（SmartTreeHost 契约要求；本视图不消费，保持空实现） */
    private final Map<Item, List<io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver.ExternalRecipe>>
            externalRecipes = new LinkedHashMap<>();
    private final Map<String, Map<String, List<io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef>>>
            materialRecipes = new LinkedHashMap<>();

    /**
     * 每个查看者（开着管理界面）上次下发的清单签名：轮询请求时内容未变化不重发
     * （客户端 2s 一次心跳轮询；初始打开强制全量）。每次请求顺带清理离线查看者
     */
    private final Map<java.util.UUID, Long> viewerSignatures = new LinkedHashMap<>();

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
     * （无线物品的 open() 以"定位器指向 WUT"判定）——界面只在该会话显示 WUT 切换
     * 按钮（2026-09-12 用户定稿"普通终端不应有"）。会话标记按玩家记忆，供返回
     * 按钮/编辑回切等重开链路保持一致；非 WUT 打开即清除。
     */
    public void openManager(ServerPlayer player, boolean viaWut) {
        if (viaWut) {
            this.viaWutViewers.add(player.getUUID());
        } else {
            this.viaWutViewers.remove(player.getUUID());
        }
        var tile = this.getHost().getBlockEntity();
        PacketDistributor.sendToPlayer(player, new OpenPatternManager(
                tile.getBlockPos(), this.getSide(), this.switchableTerminalsFor(player), viaWut));
    }

    /** 该玩家当前是否处于"经万能终端打开"的会话（重开链路沿用同一按钮可见性） */
    public boolean isViaWutSession(java.util.UUID player) {
        return this.viaWutViewers.contains(player);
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
        appeng.menu.MenuOpener.open(entry.menu(), player,
                appeng.menu.locator.MenuLocators.forPart(this));
    }

    /** 重开样板管理总览（返回按钮/编码完成回切用；锚点部件仍在才回；清单按玩家视角
     *  合并——无线携带的融合同样生效；WUT 会话标记沿用部件记忆保持按钮可见性一致） */
    public static void reopenManager(ServerPlayer player, net.minecraft.core.BlockPos pos,
            net.minecraft.core.Direction side) {
        if (player.level().getBlockEntity(pos) instanceof appeng.blockentity.networking.CableBusBlockEntity bus
                && bus.getPart(side) instanceof PartSmartPatternAccessTerminal part) {
            PacketDistributor.sendToPlayer(player, new OpenPatternManager(
                    pos, side, part.switchableTerminalsFor(player), part.isViaWutSession(player.getUUID())));
        }
    }

    /** 缓存网络 UUID（样板缓存网络分份的身份，见 PatternCaches；null = 从未参与收敛） */
    @javax.annotation.Nullable
    private java.util.UUID cacheUuid;

    /** {@link io.github.madoka520.ae2intelligence.crafting.PatternCaches.Anchor} */
    @Override
    @javax.annotation.Nullable
    public java.util.UUID rawCacheUuid() {
        return this.cacheUuid;
    }

    /** {@link io.github.madoka520.ae2intelligence.crafting.PatternCaches.Anchor}：写回并标脏宿主 */
    @Override
    public void setCacheUuid(java.util.UUID uuid) {
        this.cacheUuid = uuid;
        this.getHost().markForSave();
    }

    /** 载入部件 NBT：融合清单（世界里走部件存储，物品形态在物品组件） */
    @Override
    public void readFromNBT(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.readFromNBT(tag, registries);
        if (tag.hasUUID(io.github.madoka520.ae2intelligence.crafting.PatternCaches.TAG_UUID)) {
            this.cacheUuid = tag.getUUID(io.github.madoka520.ae2intelligence.crafting.PatternCaches.TAG_UUID);
        }
        this.fusedTerminals.clear();
        for (Tag t : tag.getList("FusedTerminals", Tag.TAG_STRING)) {
            this.fusedTerminals.add(t.getAsString());
        }
    }

    /** 写出部件 NBT：融合清单 */
    @Override
    public void writeToNBT(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.writeToNBT(tag, registries);
        if (this.cacheUuid != null) {
            tag.putUUID(io.github.madoka520.ae2intelligence.crafting.PatternCaches.TAG_UUID, this.cacheUuid);
        }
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
                               @javax.annotation.Nullable Player player) {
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

    /** 客户端收割的外部机器配方暂存（SmartTreeHost 契约，按产出物品分组） */
    @Override
    public Map<Item, List<io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver.ExternalRecipe>> externalRecipes() {
        return this.externalRecipes;
    }

    /** 客户端收割的材料配方暂存（键空间 → 材料键两级分组） */
    @Override
    public Map<String, Map<String, List<io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef>>> materialRecipes() {
        return this.materialRecipes;
    }

    /** 重发样板关系图（编辑/取出后的即时刷新走这里） */
    @Override
    public void resendTree(ServerPlayer player) {
        this.sendPatternGraph(player, true);
    }

    /**
     * 扫描网络全部样板（类型/产物/输入）→ 分块推送。
     * <b>变化感知</b>（2026-09-10，用户实锤"加了样板不刷新"）：轮询请求
     * （refreshOnly）时按查看者上次下发的清单签名比对——内容没变不重发，
     * 变了（增删样板/改样板输入）全量重发；初始打开强制全量。
     */
    public void sendPatternGraph(ServerPlayer player, boolean refreshOnly) {
        // 清理离线查看者的签名（防长期泄漏）
        if (player.server != null) {
            this.viewerSignatures.keySet().removeIf(
                    uuid -> player.server.getPlayerList().getPlayer(uuid) == null);
        }
        var scan = scanPatterns(this.getMainNode().getNode(), player.serverLevel());
        long signature = 31L * scan.defs().hashCode() + scan.links().hashCode();
        if (!refreshOnly) {
            var byMod = new LinkedHashMap<String, Integer>();
            for (var def : scan.defs()) {
                byMod.merge(namespaceOf(def.outputItemId()), 1, Integer::sum);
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
        var pos = this.getHost().getBlockEntity().getBlockPos();
        Direction side = this.getSide();
        if (scan.defs().isEmpty()) {
            PacketDistributor.sendToPlayer(player, new PatternGraph(
                    pos, side, true, 0, List.of(), List.of()));
            return;
        }
        var links = scan.links().size() > MAX_LINKS ? scan.links().subList(0, MAX_LINKS) : scan.links();
        for (int from = 0; from < scan.defs().size(); from += PATTERNS_PER_PACKET) {
            var chunk = scan.defs().subList(from, Math.min(scan.defs().size(), from + PATTERNS_PER_PACKET));
            boolean last = from + PATTERNS_PER_PACKET >= scan.defs().size();
            PacketDistributor.sendToPlayer(player, new PatternGraph(
                    pos, side, last, from, new ArrayList<>(chunk), last ? new ArrayList<>(links) : List.of()));
        }
    }

    /**
     * 双击总览节点 → <b>就地编辑</b>该条已有样板：重扫网络按下标/内容匹配出真实样板堆，
     * 放进同网络样板编码终端的"已编码样板槽"——AE2 原生编辑链路（槽位变更自动把
     * 样板的输入/输出/模式载入编辑器），随后打开 {@link io.github.madoka520.ae2intelligence.menu.SmartPatternEditMenu}：
     * 编码保存时把新样板<b>写回供应器里原样板所在槽位</b>（不耗空白样板、原样板被更新
     * 而非复制一份）。
     */
    public void editExistingPattern(ServerPlayer player, PatternDef target, int index) {
        var scan = scanPatterns(this.getMainNode().getNode(), player.serverLevel());
        PatternRef ref = matchPatternRef(scan, target, index);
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
        io.github.madoka520.ae2intelligence.menu.SmartPatternEditMenu.openFor(player, editor, stack,
                this.getHost().getBlockEntity().getBlockPos(), this.getSide(),
                this.switchableTerminalsFor(player), this.isViaWutSession(player.getUUID()));
    }

    /** 匹配点击目标的真实样板定位：下标命中且内容一致优先（扫描输出稳定排序，双端一致）；
     *  失配（两次轮询间清单变了）回退按内容匹配——内容相同的多条样板取出其一即可，
     *  匹配不到返回 null */
    @Nullable
    private static PatternRef matchPatternRef(PatternScan scan, PatternDef target, int index) {
        if (index >= 0 && index < scan.defs().size() && scan.defs().get(index).equals(target)) {
            return scan.refs().get(index);
        }
        for (int i = 0; i < scan.defs().size(); i++) {
            if (scan.defs().get(i).equals(target)) {
                return scan.refs().get(i);
            }
        }
        return null;
    }

    /**
     * 单击总览节点 → <b>取出该条样板</b>：重扫匹配出真实样板定位，从供应器槽位移除
     * 整堆并放进玩家背包（背包满则掉落在脚下）。移除经供应器库存监听自动存档 +
     * 网络即刻不再供应该样板；移除后<b>立即重发总览清单</b>（节点即刻消失，
     * 不等 2s 轮询）。
     */
    public void takePattern(ServerPlayer player, PatternDef target, int index) {
        var scan = scanPatterns(this.getMainNode().getNode(), player.serverLevel());
        PatternRef ref = matchPatternRef(scan, target, index);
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
        var node = this.getMainNode().getNode();
        if (node == null || node.getGrid() == null) {
            return null;
        }
        var grid = node.getGrid();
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

    /** 扫描命中的一条样板定位：所在供应器容器 + 槽位 + 样板堆拷贝
     *  （双击编辑载入 / 单击取出都经它反取真实样板） */
    private record PatternRef(PatternContainer container, int slot, ItemStack stack) {
    }

    /** 一次网络扫描的结果：样板清单（含对齐的样板定位）+ 同类型连线 + 诊断计数 */
    private record PatternScan(List<PatternDef> defs, List<PatternRef> refs, List<PatternLink> links,
                               int containers, int visible, int slots, int decoded, int failed) {
    }

    /** 扫描中一条样板的中间形态（含物品对象集合，判型用；stack = 供应器里那条样板的拷贝） */
    private record Collected(String typeId, String recipeId, String outputItemId, int outputAmount,
                             PatternContainer container, int slot, ItemStack stack,
                             LinkedHashSet<String> inputIds) {
    }

    /**
     * 枚举网格全部样板容器（与原版样板访问终端同口径：可见性过滤），解码每条样板 →
     * 判型 + 产物 + 输入物品清单。按 类型/产物 排序稳定输出（签名与连线下标都依赖稳定序），
     * 再按"同类型内 from 的产物 ∈ to 的输入"生成连线。
     */
    private static PatternScan scanPatterns(IGridNode node, net.minecraft.world.level.Level level) {
        var collected = new ArrayList<Collected>();
        int containers = 0;
        int visible = 0;
        int slots = 0;
        int decoded = 0;
        int failed = 0;
        if (node != null && node.getGrid() != null) {
            var grid = node.getGrid();
            for (Class<?> machineClass : grid.getMachineClasses()) {
                if (!PatternContainer.class.isAssignableFrom(machineClass)) {
                    continue;
                }
                for (var machine : grid.getMachines(machineClass)) {
                    if (!(machine instanceof PatternContainer container)) {
                        continue;
                    }
                    containers++;
                    if (!container.isVisibleInTerminal()) {
                        continue;
                    }
                    visible++;
                    var inv = container.getTerminalPatternInventory();
                    for (int slot = 0; slot < inv.size(); slot++) {
                        slots++;
                        ItemStack stack = inv.getStackInSlot(slot);
                        if (stack.isEmpty()) {
                            continue;
                        }
                        var details = appeng.api.crafting.PatternDetailsHelper.decodePattern(stack, level);
                        var output = details == null ? null : details.getPrimaryOutput();
                        if (output == null || output.amount() <= 0
                                || !(output.what() instanceof appeng.api.stacks.AEItemKey outKey)) {
                            failed++;
                            continue;
                        }
                        // 输入：物品输入去重清单（possibleInputs 首个物品；流体/化学品不进物品图）
                        var inputItems = new LinkedHashSet<Item>();
                        var inputIds = new LinkedHashSet<String>();
                        for (var input : details.getInputs()) {
                            var possible = input.getPossibleInputs();
                            if (possible.length == 0 || !(possible[0].what() instanceof appeng.api.stacks.AEItemKey inKey)) {
                                continue;
                            }
                            if (inputItems.add(inKey.getItem())) {
                                inputIds.add(BuiltInRegistries.ITEM.getKey(inKey.getItem()).toString());
                            }
                        }
                        // 类型：合成系样板按样板类直接判型；处理样板按 产物+输入集合 反查配方索引
                        String typeId;
                        String recipeId = "";
                        // 合成系样板按样板类直接判型（Java 21 模式 switch——原 instanceof
                        // 链）；处理样板按 产物+输入集合 反查配方索引；null 选择器并入
                        // 反查分支（原 instanceof 链天然 null 安全，switch 需 case null）
                        switch (details) {
                            case appeng.crafting.pattern.AECraftingPattern crafting ->
                                    typeId = "minecraft:crafting";
                            case appeng.crafting.pattern.AESmithingTablePattern smithing ->
                                    typeId = "minecraft:smithing";
                            case appeng.crafting.pattern.AEStonecuttingPattern stonecutting ->
                                    typeId = "minecraft:stonecutting";
                            case null, default -> {
                                var match = PatternTypeInference.infer(level, outKey.getItem(), inputItems);
                                if (match != null) {
                                    typeId = match.typeId();
                                    recipeId = match.recipeId() == null ? "" : match.recipeId();
                                } else {
                                    typeId = "ae2intelligence:custom";
                                }
                            }
                        }
                        collected.add(new Collected(typeId, recipeId,
                                BuiltInRegistries.ITEM.getKey(outKey.getItem()).toString(),
                                (int) Math.min(Integer.MAX_VALUE, output.amount()),
                                container, slot, stack.copy(), inputIds));
                        decoded++;
                    }
                }
            }
        }
        if (collected.size() > MAX_PATTERNS) {
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.warn(
                    "[样板管理] 样板数超过上限 {}，截断", MAX_PATTERNS);
            collected = new ArrayList<>(collected.subList(0, MAX_PATTERNS));
        }
        collected.sort(Comparator.comparing(Collected::outputItemId).thenComparing(Collected::typeId));
        var defs = new ArrayList<PatternDef>(collected.size());
        var refs = new ArrayList<PatternRef>(collected.size());
        for (var c : collected) {
            defs.add(new PatternDef(c.typeId(), c.recipeId(), c.outputItemId(),
                    c.outputAmount(), List.copyOf(c.inputIds())));
            refs.add(new PatternRef(c.container(), c.slot(), c.stack()));
        }
        // 连线：同模组（产物物品命名空间）内 feeder 的产物是 consumer 的输入 →
        // consumer 在上、feeder 在下（"产物在上、材料在下"，与合成树同构）。
        // 命名空间预计算一份，不在 O(n²) 循环里逐对重复解析
        var mods = new String[collected.size()];
        for (int i = 0; i < collected.size(); i++) {
            mods[i] = namespaceOf(collected.get(i).outputItemId());
        }
        var links = new ArrayList<PatternLink>();
        for (int consumer = 0; consumer < collected.size(); consumer++) {
            for (int feeder = 0; feeder < collected.size(); feeder++) {
                if (consumer == feeder) {
                    continue;
                }
                if (mods[consumer].equals(mods[feeder])
                        && collected.get(consumer).inputIds().contains(collected.get(feeder).outputItemId())) {
                    links.add(new PatternLink(consumer, feeder));
                }
            }
        }
        return new PatternScan(defs, refs, links, containers, visible, slots, decoded, failed);
    }

    /** 物品 id → 命名空间（模组 id）；解析失败回 unknown */
    private static String namespaceOf(String itemId) {
        var loc = ResourceLocation.tryParse(itemId);
        return loc != null ? loc.getNamespace() : "unknown";
    }
}

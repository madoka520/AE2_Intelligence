package io.github.madoka520.ae2intelligence.parts;

import appeng.api.networking.IGridNode;
import appeng.api.stacks.AEItemKey;
import appeng.parts.encoding.PatternEncodingTerminalPart;
import io.github.madoka520.ae2intelligence.SmartTreeConfig;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory;
import io.github.madoka520.ae2intelligence.crafting.TreeData;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import io.github.madoka520.ae2intelligence.network.records.OpenScreen;
import io.github.madoka520.ae2intelligence.network.records.StorageItems;
import io.github.madoka520.ae2intelligence.crafting.RecipeNode;
import io.github.madoka520.ae2intelligence.crafting.records.ResolverResult;/**
import io.github.madoka520.ae2intelligence.network.records.BatchEncodePatterns;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;
 * 智能样板编码终端的部件本体。
 * <p>
 * 继承 AE2 的样板编码终端部件（编码逻辑与样板库存保留，供阶段 C 批量编码）。
 * 右键打开客户端智能合成树界面（纯屏幕 + 网络载荷，无容器菜单）。
 * 目标物品与截断集合持久化在部件 NBT 中，重开界面不丢失。
 */
public class PartSmartPatternEncodingTerminal extends PatternEncodingTerminalPart
        implements SmartTreeHost {

    private static final String TAG_TARGET = "smart_target";
    private static final String TAG_TRUNCATIONS = "smart_truncations";
    private static final String TAG_BLACKLIST = "smart_blacklist";
    private static final String TAG_RECIPE_SELECTIONS = "smart_recipe_selections";
    private static final String TAG_BANNED_MODS = "smart_banned_mods"; // 兼容旧存档，读入后并入配置

    public Item target = null;
    public final Set<Item> truncations = new HashSet<>();
    public final Set<Item> blacklist = new HashSet<>();
    private final Set<String> bannedMods = new HashSet<>();
    /** 多配方物品的手动配方选择（物品 → 配方 id），序列化为 #sel 行 */
    public final LinkedHashMap<Item, ResourceLocation> recipeSelections = new LinkedHashMap<>();
    /**
     * 外部配方（客户端经 JEI 收割的任意模组机器配方），按产出物品分组。
     * 会话级暂存不落盘：客户端每次打开/换目标时重新收割，JEI 缺席则自动退回原版数据。
     */
    public final Map<Item, List<RecipeTreeResolver.ExternalRecipe>> externalRecipes = new LinkedHashMap<>();
    /**
     * 材料配方（客户端收割的"产出材料"的机器配方，如 溶解室：矿石→脏浆液、洗矿机），按
     * 键空间 → 材料键两级分组。会话级暂存不落盘：树上材料叶子据此上溯展开成完整材料链。
     */
    public final Map<String, Map<String, List<MaterialRecipeDef>>> materialRecipes = new LinkedHashMap<>();
    /** 当前处于"经万能终端打开"会话的玩家（WUT 切换按钮可见性；非 WUT 打开即移除） */
    private final java.util.Set<java.util.UUID> viaWutViewers = new java.util.HashSet<>();
    /** AE2 部件框架要求的构造（PartItem 经反射/工厂创建部件实例时调用） */
    public PartSmartPatternEncodingTerminal(appeng.api.parts.IPartItem<?> partItem) {
        super(partItem);
    }

    /** 玩家空手右键部件（服务端，有线路径）：打开合成树界面（非万能终端会话） */
    @Override
    public boolean onUseWithoutItem(Player player, Vec3 pos) {
        if (player instanceof ServerPlayer serverPlayer) {
            this.openTree(serverPlayer, false);
        }
        return true;
    }

    /**
     * 打开合成树（服务端统一入口，连发三连载荷——打开界面/网络存储清单/当前树）：
     * {@code viaWut} = 经万能终端分派打开（无线物品 open() 以"定位器指向 WUT"判定）
     * ——界面只在该会话显示 WUT 切换按钮（2026-09-12 用户定稿"普通终端不应有"）。
     * 会话标记按玩家记忆，供返回按钮等重开链路保持一致；非 WUT 打开即清除
     * （与管理终端同款）。
     */
    public void openTree(ServerPlayer serverPlayer, boolean viaWut) {
        if (viaWut) {
            this.viaWutViewers.add(serverPlayer.getUUID());
        } else {
            this.viaWutViewers.remove(serverPlayer.getUUID());
        }
        var tile = this.getHost().getBlockEntity();
        // 只发开屏包（2026-09-19 客户端驱动定稿）：面板渲染出带加载动画的第一帧后，
        // 屏幕 render 首帧主动发 C2S RequestTree，服务端再采集存储 + 解析发树——
        // 此前的"三连同刻推送"与"TickTask 下一刻推送"都败给了同帧到达/同线程内联执行
        //（用户实锤"加载动画根本不会被看到"）
        // 编码侧切换清单（2026-10-19 用户定稿"无线智能编码终端也可经合成添加同类
        // 编码终端"）：玩家背包里的无线智能编码终端携带的融合清单（与管理侧
        // switchableTerminalsFor 的玩家视角合并同口径）；内置原版编码终端由客户端自带
        var encodingTerminals = new java.util.ArrayList<String>();
        var inv = serverPlayer.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            var carried = inv.getItem(i);
            if (io.github.madoka520.ae2intelligence.item.WirelessSmartTerminals
                    .isWirelessSmartEncoding(carried)) {
                for (String id : io.github.madoka520.ae2intelligence.compat.FusableTerminals
                        .fusedIds(carried)) {
                    if (io.github.madoka520.ae2intelligence.compat.FusableEncodingTerminals.byId(id) != null
                            && !encodingTerminals.contains(id)) {
                        encodingTerminals.add(id);
                    }
                }
            }
        }
        PacketDistributor.sendToPlayer(serverPlayer, new OpenScreen(
                tile.getBlockPos(), this.getSide(), viaWut, encodingTerminals));
    }

    /** 该玩家当前是否处于"经万能终端打开"的会话（重开链路沿用同一按钮可见性） */
    public boolean isViaWutSession(java.util.UUID player) {
        return this.viaWutViewers.contains(player);
    }

    /**
     * 切换到原版样板编码终端界面（2026-09-12 用户定稿，参考管理终端切换）：本部件
     * 继承 AE2 原版编码终端部件（宿主契约天然满足），以<b>本部件为宿主</b>代开原版
     * {@code PatternEncodingTermMenu}——原版界面原生工作（样板槽/已编码槽/空白存量），
     * 补齐"手动自由挑输入做自定义样板"的缺口。切回 = 关掉原版界面重新右键本部件
     * （或注入的返回按钮，见 TerminalBackButtonHook）。
     */
    public void switchToVanillaEncoding(ServerPlayer player) {
        appeng.menu.MenuOpener.open(
                appeng.menu.me.items.PatternEncodingTermMenu.TYPE, player,
                appeng.menu.locator.MenuLocators.forPart(this));
    }

    /** 重开合成树（原版编码界面的返回按钮用；锚点部件仍在才回，WUT 会话标记沿用
     *  部件记忆保持切换按钮可见性一致） */
    public static void reopenTree(ServerPlayer player, BlockPos pos, Direction side) {
        if (player.level().getBlockEntity(pos) instanceof appeng.blockentity.networking.CableBusBlockEntity bus
                && bus.getPart(side) instanceof PartSmartPatternEncodingTerminal part) {
            part.openTree(player, part.isViaWutSession(player.getUUID()));
        }
    }

    /** 从部件 NBT 恢复全部状态（目标/截断/黑名单/配方选择/可见深度），并把旧格式数据迁移进全局记忆与配置 */
    @Override
    public void readFromNBT(CompoundTag data, HolderLookup.Provider provider) {
        super.readFromNBT(data, provider);
        this.target = null;
        if (data.contains(TAG_TARGET)) {
            this.target = BuiltInRegistries.ITEM.get(ResourceLocation.parse(data.getString(TAG_TARGET)));
        }
        readItemIdList(data, TAG_TRUNCATIONS, this.truncations);
        readItemIdList(data, TAG_BLACKLIST, this.blacklist);
        this.recipeSelections.clear();
        ListTag sList = data.getList(TAG_RECIPE_SELECTIONS, Tag.TAG_COMPOUND);
        for (int i = 0; i < sList.size(); i++) {
            var entry = sList.getCompound(i);
            this.recipeSelections.put(
                    BuiltInRegistries.ITEM.get(ResourceLocation.parse(entry.getString("item"))),
                    ResourceLocation.parse(entry.getString("recipe")));
        }
        // 旧 NBT 中的模组屏蔽并入全局配置（单一数据源）
        mergeLegacyBannedMods(data);
    }

    /** 读"物品 id 字符串列表"NBT 到集合（清空后填充；注册表缺项解析为 AIR，历史容忍） */
    private static void readItemIdList(CompoundTag data, String key, Set<Item> out) {
        out.clear();
        ListTag list = data.getList(key, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            out.add(BuiltInRegistries.ITEM.get(ResourceLocation.parse(list.getString(i))));
        }
    }

    /** 旧部件 NBT 的模组屏蔽列表并入全局配置（只在配置中尚无该模组时追加） */
    private static void mergeLegacyBannedMods(CompoundTag data) {
        ListTag mList = data.getList(TAG_BANNED_MODS, Tag.TAG_STRING);
        if (mList.isEmpty()) {
            return;
        }
        var current = new ArrayList<String>(SmartTreeConfig.BANNED_MODS.get());
        for (int i = 0; i < mList.size(); i++) {
            if (!current.contains(mList.getString(i))) {
                current.add(mList.getString(i));
            }
        }
        SmartTreeConfig.BANNED_MODS.set(current);
        SmartTreeConfig.SPEC.save();
    }

    /** 部件状态写入 NBT（区块卸载/存档时由 AE2 部件框架调用；全量覆盖写） */
    @Override
    public void writeToNBT(CompoundTag data, HolderLookup.Provider provider) {
        super.writeToNBT(data, provider);
        if (this.target != null) {
            data.putString(TAG_TARGET, BuiltInRegistries.ITEM.getKey(this.target).toString());
        }
        writeItemIdList(data, TAG_TRUNCATIONS, this.truncations);
        writeItemIdList(data, TAG_BLACKLIST, this.blacklist);
        ListTag sList = new ListTag();
        for (var entry : this.recipeSelections.entrySet()) {
            var tag = new CompoundTag();
            tag.putString("item", BuiltInRegistries.ITEM.getKey(entry.getKey()).toString());
            tag.putString("recipe", entry.getValue().toString());
            sList.add(tag);
        }
        data.put(TAG_RECIPE_SELECTIONS, sList);
    }

    /** 把集合写成"物品 id 字符串列表"NBT */
    private static void writeItemIdList(CompoundTag data, String key, Set<Item> items) {
        ListTag list = new ListTag();
        for (Item item : items) {
            list.add(StringTag.valueOf(BuiltInRegistries.ITEM.getKey(item).toString()));
        }
        data.put(key, list);
    }

    /** 序列化当前树（行格式见 {@link TreeData}，服务端编码/客户端解码共用） */
    public String serializeTree() {
        var level = this.getLevel();
        if (this.target == null || level == null || level.isClientSide() || level.getServer() == null) {
            return "";
        }
        var resolved = this.resolveTree(level);
        // 机器选择（同配方下"用哪台机器"）直接读全局记忆，编码进 #sel 第 4 列
        var memory = SmartTreeMemory.get(level.getServer());
        var machines = memory.machinesView();
        return TreeData.encode(resolved.root(), resolved.definitions(), this.blacklist,
                memory.machineBlacklistView(),
                resolved.selections(), resolved.materialSelections(), machines);
    }

    // ---------- SmartTreeHost：收割合并处理器经此重发本部件的树视图 ----------

    @Override
    public Map<Item, List<RecipeTreeResolver.ExternalRecipe>> externalRecipes() {
        return this.externalRecipes;
    }

    /** 客户端收割的材料配方暂存（键空间 → 材料键两级分组，化学品链上溯用） */
    @Override
    public Map<String, Map<String, List<MaterialRecipeDef>>> materialRecipes() {
        return this.materialRecipes;
    }

    /** 重解析目标并整树重发（超长由 SmartTreeNetwork 分块） */
    @Override
    public void resendTree(ServerPlayer player) {
        SmartTreeNetwork.sendTreeData(player, this.serializeTree());
    }

    /** 一次解析的结果：树 + 独立函数定义组 + 参与解析的生效配方选择（物品与材料两套，#sel 头行用） */
    private record ResolvedTree(RecipeNode root, List<RecipeNode> definitions,
                                Map<Item, ResourceLocation> selections,
                                Map<String, ResourceLocation> materialSelections) {
    }

    /**
     * 按"部件自身状态 ∪ 全局记忆/配置"的生效状态解析当前目标树
     * （序列化与测深共用：全局缓存记忆的播种/读取 + 黑名单/模组屏蔽合并 + 解析）。
     */
    private ResolvedTree resolveTree(Level level) {
        var effectiveSelections = new LinkedHashMap<Item, ResourceLocation>();
        var effectiveMaterialSelections = new LinkedHashMap<String, ResourceLocation>();
        var effectiveTruncations = new HashSet<Item>();
        var effectiveMaterialTruncations = new HashSet<String>();
        this.applyMemory(level, effectiveSelections, effectiveMaterialSelections,
                effectiveTruncations, effectiveMaterialTruncations);

        // 生效集合 = 部件自身状态 ∪ 全局配置（模组屏蔽 / 物品黑名单）
        var effectiveMods = new HashSet<>(SmartTreeConfig.bannedModSet());
        effectiveMods.addAll(this.bannedMods);
        var effectiveItems = new HashSet<>(this.blacklist);
        for (String id : SmartTreeConfig.bannedItemSet()) {
            var rl = ResourceLocation.tryParse(id);
            if (rl != null) {
                effectiveItems.add(BuiltInRegistries.ITEM.get(rl));
            }
        }

        var memory = SmartTreeMemory.get(level.getServer());
        var effectiveMachineBlacklist = memory.machineBlacklistView();
        ResolverResult resolved = RecipeTreeResolver.resolve(
                level.getServer().getRecipeManager(), level.registryAccess(), this.target,
                effectiveTruncations, effectiveMaterialTruncations, effectiveItems,
                effectiveMachineBlacklist, effectiveMods,
                effectiveSelections, effectiveMaterialSelections,
                this.externalRecipes, this.materialRecipes, this.buildPatternState(level, true));
        return new ResolvedTree(resolved.root(), resolved.definitions(),
                effectiveSelections, effectiveMaterialSelections);
    }

    /**
     * 读取全局缓存记忆（配方选择/截断）到传出集合——记忆是唯一权威，
     * 部件字段只是处理器同步写入的镜像，不再参与解析（此前的"播种"会把部件
     * 旧数据反复写回记忆，清掉的状态会被复活）。
     * 键按形态路由：自描述材料键（"键空间:id"）走材料通道，其余按注册物品走物品通道——
     * 不靠注册表嗅探（材料 id 撞物品 id 会误路由）；既非材料键也非注册物品的
     * 历史残留（旧版未加前缀的化学品键）直接丢弃，一次性作废。
     */
    private void applyMemory(Level level, LinkedHashMap<Item, ResourceLocation> outSelections,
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
     * 供应器口径（批量编码判重用——缓存器里的样板走"缓存取用"部署链，
     * 提前算已有会把那条链饿死）。
     */
    RecipeTreeResolver.PatternState buildPatternState(Level level) {
        return this.buildPatternState(level, false);
    }

    /**
     * 显示口径（2026-10-18 用户定稿"放入缓存器里的样板也应在节点处显示绿色边框"）：
     * includeCache = true 时把网络上全部样板缓存器里样板的产物物品并入 covered——
     * 绿点与批量判重/缓存部署的整体语义一致：已有样板（无论在供应器还是缓存）。
     * 树解析（serializeTree）用这个口径，批量编码用上面的供应器口径。
     */
    RecipeTreeResolver.PatternState buildPatternState(Level level, boolean includeCache) {
        var memory = SmartTreeMemory.get(level.getServer());
        var covered = new HashSet<Item>();
        var grid = this.getMainNode().getGrid();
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

    // ---------- 实例侧：存储收集与样板编辑 ----------

    /** 网络存储同步的物品种类上限（与网络载荷的列表上限对齐） */
    private static final int STORAGE_ITEM_CAP = 2048;

    /** 收集网络存储的全部物品（含实际数量，按名称排序，上限 STORAGE_ITEM_CAP 种） */
    public List<ItemStack> collectStorage() {
        List<ItemStack> results = new ArrayList<>();
        IGridNode node = this.getMainNode().getNode();
        if (node != null && node.getGrid() != null) {
            var inventory = node.getGrid().getStorageService().getCachedInventory();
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

    /**
     * 双击节点 → 打开处理样板编辑（SmartTreeHandlers 的入口）：
     * 预填/兜底逻辑见 {@link PartPatternEditor}；materialSpec 非空 = 材料节点路径（化学品配方）。
     */
    public void openPatternEditor(ServerPlayer player, String itemId, String recipeId, String materialSpec) {
        PartPatternEditor.open(this, player, itemId, recipeId, materialSpec);
    }

    /** 批量编码样板（阶段 C）：编码投放后重发树（新生效的样板物品变绿） */
    public void batchEncodePatterns(ServerPlayer player,
                                    java.util.List<io.github.madoka520.ae2intelligence.network.records.BatchEncodePatterns.Entry> entries) {
        PatternBatchEncoder.run(this, player, entries);
        this.getHost().markForSave();
        io.github.madoka520.ae2intelligence.network.SmartTreeNetwork.sendTreeData(player, this.serializeTree());
        // 批量会消耗空白样板并向网络投放——顺带推存储清单，空白样板格/底部物品栏即时刷新
        //（不等树屏的 2s 轮询；其余交互不改变存储，不走这条）
        PacketDistributor.sendToPlayer(player,
                new io.github.madoka520.ae2intelligence.network.records.StorageItems(this.collectStorage()));
    }
}

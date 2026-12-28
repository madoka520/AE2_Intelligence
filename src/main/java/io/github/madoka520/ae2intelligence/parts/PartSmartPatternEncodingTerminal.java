package io.github.madoka520.ae2intelligence.parts;

import appeng.api.networking.IGrid;
import appeng.parts.encoding.PatternEncodingTerminalPart;
import io.github.madoka520.ae2intelligence.network.records.TerminalAnchor;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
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
import io.github.madoka520.ae2intelligence.network.records.BatchEncodePatterns;
import io.github.madoka520.ae2intelligence.config.SmartTreeConfig;
/**
 * 智能样板编码终端的部件本体。
 * <p>
 * 继承 AE2 的样板编码终端部件（编码逻辑与样板库存保留，供阶段 C 批量编码）。
 * 右键打开客户端智能合成树界面（纯屏幕 + 网络载荷，无容器菜单）。
 * 目标物品与截断集合持久化在部件 NBT 中，重开界面不丢失。
 * <p>
 * 2026-12-07 无线自持改造：实现 {@link TreeTerminalSession}——树序列化/解析/样板状态/
 * 存储收集等纯逻辑上移 {@link TreeSerialization}，与无线会话共享；部件本体只保留
 * 生命周期/NBT/实例侧逻辑。行为零变化（镜像字段同步语义原样）。
 */
public class PartSmartPatternEncodingTerminal extends PatternEncodingTerminalPart
        implements TreeTerminalSession, PatternEditorHost {

    private static final String TAG_TARGET = "smart_target";
    private static final String TAG_TRUNCATIONS = "smart_truncations";
    private static final String TAG_BLACKLIST = "smart_blacklist";
    private static final String TAG_RECIPE_SELECTIONS = "smart_recipe_selections";
    private static final String TAG_BANNED_MODS = "smart_banned_mods"; // 兼容旧存档，读入后并入配置

    /**
     * 当前合成树目标键：物品 id（单冒号）或自描述材料键（{@code fluid:…}/{@code chem:…}，
     * 流体/化学品可作顶级目标，2026-10-23 用户定稿）。解析器按键形态路由主体
     * （{@link io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec#isMaterialKey}），
     * 与截断/选择的记忆键同一键空间。旧存档存的物品 id 直接兼容（形态即物品键）。
     */
    private String targetKey = null;
    public final Set<Item> truncations = new HashSet<>();
    public final Set<Item> blacklist = new HashSet<>();
    /** 多配方物品的手动配方选择（物品 → 配方 id），序列化为 #sel 行 */
    public final LinkedHashMap<Item, ResourceLocation> recipeSelections = new LinkedHashMap<>();
    /** 手动加载的节点键（S-58 未加载节点）：会话级不落盘，换目标清空 */
    public final Set<String> expansions = new HashSet<>();
    /**
     * 外部配方（客户端经 JEI 收割的任意模组机器配方），按产出物品分组。
     * 会话级暂存不落盘：客户端每次打开/换目标时重新收割，JEI 缺席则自动退回原版数据。
     */
    private final Map<Item, List<RecipeTreeResolver.ExternalRecipe>> externalRecipes = new LinkedHashMap<>();
    /**
     * 材料配方（客户端收割的"产出材料"的机器配方，如 溶解室：矿石→脏浆液、洗矿机），按
     * 键空间 → 材料键两级分组。会话级暂存不落盘：树上材料叶子据此上溯展开成完整材料链。
     */
    private final Map<String, Map<String, List<MaterialRecipeDef>>> materialRecipes = new LinkedHashMap<>();
    /** 当前处于"经万能终端打开"会话的玩家（WUT 切换按钮可见性；非 WUT 打开即移除） */
    private final java.util.Set<java.util.UUID> viaWutViewers = new java.util.HashSet<>();
    /** AE2 部件框架要求的构造（PartItem 经反射/工厂创建部件实例时调用） */
    public PartSmartPatternEncodingTerminal(appeng.api.parts.IPartItem<?> partItem) {
        super(partItem);
    }

    // ---------- TreeTerminalSession：锚点与状态 ----------

    /** 有线锚 = 部件的世界坐标 */
    @Override
    public TerminalAnchor anchor() {
        var tile = this.getHost().getBlockEntity();
        return TerminalAnchor.of(tile.getBlockPos(), this.getSide());
    }

    @Override
    public Level level() {
        return this.getLevel();
    }

    @Override
    public IGrid grid() {
        return this.getMainNode().getGrid();
    }

    @Override
    public String targetKey() {
        return this.targetKey;
    }

    @Override
    public void setTargetKey(String targetKey) {
        this.targetKey = targetKey;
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

    /** 部件状态持久化 = 标记宿主方块实体待存档 */
    @Override
    public void persist() {
        this.getHost().markForSave();
    }

    /** 频道门禁 = 主节点 isActive（有电+有频道） */
    @Override
    public boolean channelActive() {
        return this.getMainNode().isActive();
    }

    @Override
    public Map<Item, List<RecipeTreeResolver.ExternalRecipe>> ownExternalRecipes() {
        return this.externalRecipes;
    }

    @Override
    public Map<String, Map<String, List<MaterialRecipeDef>>> materialRecipes() {
        return this.materialRecipes;
    }

    // ---------- 打开/重开 ----------

    /** 玩家空手右键部件（服务端，有线路径）：打开合成树界面（非万能终端会话） */
    @Override
    public boolean onUseWithoutItem(Player player, Vec3 pos) {
        if (player instanceof ServerPlayer serverPlayer) {
            this.openTree(serverPlayer, false);
        }
        return true;
    }

    /**
     * 打开合成树（服务端统一入口）：{@code viaWut} = 经万能终端分派打开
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
        // 只发开屏包（2026-09-19 客户端驱动定稿）：面板渲染出带加载动画的第一帧后，
        // 屏幕 render 首帧主动发 C2S RequestTree，服务端再采集存储 + 解析发树——
        // 此前的"三连同刻推送"与"TickTask 下一刻推送"都败给了同帧到达/同线程内联执行
        //（用户实锤"加载动画根本不会被看到"）
        PacketDistributor.sendToPlayer(serverPlayer, new OpenScreen(this.anchor(), viaWut));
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
    @Override
    public void switchToVanillaEncoding(ServerPlayer player) {
        appeng.menu.MenuOpener.open(
                appeng.menu.me.items.PatternEncodingTermMenu.TYPE, player,
                appeng.menu.locator.MenuLocators.forPart(this));
    }

    /** 重开合成树（原版编码界面的返回按钮用；锚点部件仍在才回，WUT 会话标记沿用
     *  部件记忆保持切换按钮可见性一致） */
    public static void reopenTree(ServerPlayer player, TerminalAnchor anchor) {
        if (!anchor.wireless() && player.level().getBlockEntity(anchor.pos()) instanceof appeng.blockentity.networking.CableBusBlockEntity bus
                && bus.getPart(anchor.side()) instanceof PartSmartPatternEncodingTerminal part) {
            part.openTree(player, part.isViaWutSession(player.getUUID()));
        }
    }

    // ---------- NBT 持久化 ----------

    /** 从部件 NBT 恢复全部状态（目标/截断/黑名单/配方选择/可见深度），并把旧格式数据迁移进全局记忆与配置 */
    @Override
    public void readFromNBT(CompoundTag data, HolderLookup.Provider provider) {
        super.readFromNBT(data, provider);
        this.targetKey = data.contains(TAG_TARGET) ? data.getString(TAG_TARGET) : null;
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
        if (this.targetKey != null) {
            data.putString(TAG_TARGET, this.targetKey);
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

    // ---------- 实例侧：样板编辑与批量编码 ----------

    /**
     * 双击节点 → 打开处理样板编辑（SmartTreeHandlers 的入口）：
     * 预填/兜底逻辑见 {@link PartPatternEditor}；materialSpec 非空 = 材料节点路径（化学品配方）。
     */
    @Override
    public void openPatternEditor(ServerPlayer player, String itemId, String recipeId, String materialSpec) {
        PartPatternEditor.open(this, this, player, itemId, recipeId, materialSpec);
    }

    // ---------- 样板编辑宿主（有线：用部件自身的编码逻辑，以部件身份开原版编码终端菜单） ----------

    @Override
    public appeng.parts.encoding.PatternEncodingLogic logic() {
        return this.getLogic();
    }

    @Override
    public void markForSave() {
        this.getHost().markForSave();
    }

    @Override
    public void openMenu(ServerPlayer player) {
        appeng.menu.MenuOpener.open(this.getMenuType(player), player,
                appeng.menu.locator.MenuLocators.forPart(this));
    }

    /** 批量编码样板（阶段 C）：编码投放后重发树（新生效的样板物品变绿） */
    @Override
    public void batchEncodePatterns(ServerPlayer player,
                                    java.util.List<BatchEncodePatterns.Entry> entries) {
        PatternBatchEncoder.run(this, player, entries);
        this.persist();
        io.github.madoka520.ae2intelligence.network.records.TreeDataPayload.send(player, this.serializeTree());
        // 批量会消耗空白样板并向网络投放——顺带推存储清单，空白样板格/底部物品栏即时刷新
        //（不等树屏的 2s 轮询；其余交互不改变存储，不走这条）
        PacketDistributor.sendToPlayer(player,
                new StorageItems(this.collectStorage()));
    }
}

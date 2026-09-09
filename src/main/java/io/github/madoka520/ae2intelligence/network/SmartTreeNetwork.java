package io.github.madoka520.ae2intelligence.network;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen;
import io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreenHooks;
import io.github.madoka520.ae2intelligence.crafting.ExternalRecipeDef;
import io.github.madoka520.ae2intelligence.crafting.MaterialRecipeDef;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.List;

/**
 * 智能合成树界面的网络载荷。
 * <p>
 * 界面为纯客户端屏幕（无容器菜单），与服务端部件的交互全部经由这些载荷：
 * C2S 携带部件位置（方块坐标 + 朝向）定位服务端部件实例。
 */
@EventBusSubscriber(modid = AE2Intelligence.MOD_ID)
public final class SmartTreeNetwork {

    /** 工具类只放静态成员，禁止实例化 */
    private SmartTreeNetwork() {
    }

    // ---------- S2C：打开界面 ----------

    public record OpenScreen(BlockPos pos, Direction side) implements CustomPacketPayload {
        public static final Type<OpenScreen> TYPE = new Type<>(AE2Intelligence.id("smart_tree_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenScreen> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, OpenScreen::pos,
                Direction.STREAM_CODEC, OpenScreen::side,
                OpenScreen::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- S2C：网络存储物品全量清单 ----------

    public record StorageItems(List<ItemStack> stacks) implements CustomPacketPayload {
        public static final Type<StorageItems> TYPE = new Type<>(AE2Intelligence.id("smart_tree_storage"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StorageItems> CODEC = StreamCodec.composite(
                ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list(2048)), StorageItems::stacks,
                StorageItems::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- C2S：请求网络存储清单 ----------

    public record RequestStorage(BlockPos pos, Direction side) implements CustomPacketPayload {
        public static final Type<RequestStorage> TYPE = new Type<>(AE2Intelligence.id("smart_tree_req_storage"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestStorage> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, RequestStorage::pos,
                Direction.STREAM_CODEC, RequestStorage::side,
                RequestStorage::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- S2C：树数据（序列化字符串，超长时分块传输） ----------

    /**
     * 树数据载荷。单字符串超过 32767 字符会让 STRING_UTF8 编码抛异常、直接踢掉连接
     * （2026-09-05 赛特斯环配方展开后树膨胀到 38K 字符触发过），
     * 因此服务端统一经 {@link #sendTreeData} 按 ~30000 字符分块发送，客户端组装。
     */
    public record TreeData(String data, int partIndex, int partCount) implements CustomPacketPayload {
        public static final Type<TreeData> TYPE = new Type<>(AE2Intelligence.id("smart_tree_data"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TreeData> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, TreeData::data,
                ByteBufCodecs.VAR_INT, TreeData::partIndex,
                ByteBufCodecs.VAR_INT, TreeData::partCount,
                TreeData::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 单块字符数（低于 32767 的 STRING_UTF8 硬上限，留出余量） */
    private static final int TREE_CHUNK = 30000;

    /** 服务端发送树数据的唯一入口：超长自动分块 */
    public static void sendTreeData(ServerPlayer player, String data) {
        if (data.length() <= TREE_CHUNK) {
            PacketDistributor.sendToPlayer(player, new TreeData(data, 0, 1));
            return;
        }
        int count = (data.length() + TREE_CHUNK - 1) / TREE_CHUNK;
        for (int i = 0; i < count; i++) {
            PacketDistributor.sendToPlayer(player, new TreeData(
                    data.substring(i * TREE_CHUNK, Math.min(data.length(), (i + 1) * TREE_CHUNK)), i, count));
        }
    }

    // ---------- C2S：设置目标 ----------

    public record SetTarget(BlockPos pos, Direction side, String itemId) implements CustomPacketPayload {
        public static final Type<SetTarget> TYPE = new Type<>(AE2Intelligence.id("smart_tree_target"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SetTarget> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SetTarget::pos,
                Direction.STREAM_CODEC, SetTarget::side,
                ByteBufCodecs.STRING_UTF8, SetTarget::itemId,
                SetTarget::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- C2S：切换截断 ----------

    /**
     * 切换截断（物品或材料节点）。itemId 为<b>自描述键</b>：物品 id（"命名空间:路径"）
     * 或材料键（"键空间:id"，如 "chem:mekanism:hydrogen"）——服务端按
     * {@link io.github.madoka520.ae2intelligence.crafting.MaterialSpec#isMaterialKey} 路由，
     * 不再需要 boolean 类型标记（第三个键空间也能表达）。
     */
    public record ToggleTruncation(BlockPos pos, Direction side, String itemId) implements CustomPacketPayload {
        public static final Type<ToggleTruncation> TYPE = new Type<>(AE2Intelligence.id("smart_tree_toggle"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ToggleTruncation> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, ToggleTruncation::pos,
                Direction.STREAM_CODEC, ToggleTruncation::side,
                ByteBufCodecs.STRING_UTF8, ToggleTruncation::itemId,
                ToggleTruncation::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- C2S：切换黑名单 ----------

    public record ToggleBlacklist(BlockPos pos, Direction side, String itemId) implements CustomPacketPayload {
        public static final Type<ToggleBlacklist> TYPE = new Type<>(AE2Intelligence.id("smart_tree_blacklist"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ToggleBlacklist> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, ToggleBlacklist::pos,
                Direction.STREAM_CODEC, ToggleBlacklist::side,
                ByteBufCodecs.STRING_UTF8, ToggleBlacklist::itemId,
                ToggleBlacklist::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- C2S：切换机器黑名单（TREE_SPEC S-20） ----------

    /** 切换机器黑名单：machineKey = 配方 id 或工作台位物品 id；命中的机器从树里消失（黑名单弹窗可移除） */
    public record ToggleMachineBlacklist(BlockPos pos, Direction side, String machineKey) implements CustomPacketPayload {
        public static final Type<ToggleMachineBlacklist> TYPE = new Type<>(AE2Intelligence.id("smart_tree_machine_blacklist"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ToggleMachineBlacklist> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, ToggleMachineBlacklist::pos,
                Direction.STREAM_CODEC, ToggleMachineBlacklist::side,
                ByteBufCodecs.STRING_UTF8, ToggleMachineBlacklist::machineKey,
                ToggleMachineBlacklist::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- C2S：选择配方（多配方物品手动指定；recipeId 空 = 清除；machineId = 机器级选择，空 = 清除） ----------

    public record SelectRecipe(BlockPos pos, Direction side, String itemId, String recipeId, String machineId) implements CustomPacketPayload {
        public static final Type<SelectRecipe> TYPE = new Type<>(AE2Intelligence.id("smart_tree_select_recipe"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SelectRecipe> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SelectRecipe::pos,
                Direction.STREAM_CODEC, SelectRecipe::side,
                ByteBufCodecs.STRING_UTF8, SelectRecipe::itemId,
                ByteBufCodecs.STRING_UTF8, SelectRecipe::recipeId,
                ByteBufCodecs.STRING_UTF8, SelectRecipe::machineId,
                SelectRecipe::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- C2S：双击节点 → 打开处理样板编辑（输入/输出按该节点已确定的配方预填） ----------

    /** 双击节点 → 打开处理样板编辑（itemId/recipeId 为物品路径；materialSpec 非空 = 材料节点路径，按化学品配方填充） */
    public record OpenPatternEditor(BlockPos pos, Direction side, String itemId, String recipeId,
                                    String materialSpec) implements CustomPacketPayload {
        public static final Type<OpenPatternEditor> TYPE = new Type<>(AE2Intelligence.id("smart_tree_open_editor"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenPatternEditor> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, OpenPatternEditor::pos,
                Direction.STREAM_CODEC, OpenPatternEditor::side,
                ByteBufCodecs.STRING_UTF8, OpenPatternEditor::itemId,
                ByteBufCodecs.STRING_UTF8, OpenPatternEditor::recipeId,
                ByteBufCodecs.STRING_UTF8, OpenPatternEditor::materialSpec,
                OpenPatternEditor::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- C2S：绿色样板节点的手动展开/收起（网络已有样板的物品默认折叠） ----------

    public record TogglePatternExpand(BlockPos pos, Direction side, String itemId) implements CustomPacketPayload {
        public static final Type<TogglePatternExpand> TYPE = new Type<>(AE2Intelligence.id("smart_tree_pattern_expand"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TogglePatternExpand> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, TogglePatternExpand::pos,
                Direction.STREAM_CODEC, TogglePatternExpand::side,
                ByteBufCodecs.STRING_UTF8, TogglePatternExpand::itemId,
                TogglePatternExpand::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- 样板管理终端：打开 / 样板列表（分块） / 刷新请求 ----------

    /** S2C 打开智能样板管理界面（部件位置随行，后续 C2S 定位回部件） */
    public record OpenPatternManager(BlockPos pos, Direction side) implements CustomPacketPayload {
        public static final Type<OpenPatternManager> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenPatternManager> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, OpenPatternManager::pos,
                Direction.STREAM_CODEC, OpenPatternManager::side,
                OpenPatternManager::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 一条样板概要（列表行）：样板物品 id + 主产物 id/数量 + 输入摘要（tooltip 用）。
     *  按模组分组由客户端按主产物命名空间自行完成（模组显示名客户端解析，不进协议） */
    public record PatternRowDef(String patternItemId, String outputItemId, int outputCount,
                                 String inputsSummary) {
        public static final StreamCodec<RegistryFriendlyByteBuf, PatternRowDef> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, PatternRowDef::patternItemId,
                ByteBufCodecs.STRING_UTF8, PatternRowDef::outputItemId,
                ByteBufCodecs.VAR_INT, PatternRowDef::outputCount,
                ByteBufCodecs.STRING_UTF8, PatternRowDef::inputsSummary,
                PatternRowDef::new);
    }

    /** S2C 样板列表分块（last = 末块；客户端累积到 last 再重建视图）。单包行数上限 240 */
    public record PatternList(BlockPos pos, Direction side, boolean last,
                               java.util.List<PatternRowDef> rows) implements CustomPacketPayload {
        public static final Type<PatternList> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_list"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PatternList> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, PatternList::pos,
                Direction.STREAM_CODEC, PatternList::side,
                ByteBufCodecs.BOOL, PatternList::last,
                PatternRowDef.CODEC.apply(ByteBufCodecs.list(240)), PatternList::rows,
                PatternList::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** C2S 请求（重发）样板列表 */
    public record RequestPatternList(BlockPos pos, Direction side) implements CustomPacketPayload {
        public static final Type<RequestPatternList> TYPE = new Type<>(AE2Intelligence.id("pattern_manager_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestPatternList> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, RequestPatternList::pos,
                Direction.STREAM_CODEC, RequestPatternList::side,
                RequestPatternList::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- C2S：查看器（EMI/JEI）收割的外部配方（任意模组机器配方，客户端经查看器索引/布局提取） ----------
    // 定义记录在 crafting 包（域）：ExternalRecipeDef / MaterialRecipeDef；本类只负责运输与注册。

    public record ExternalRecipes(BlockPos pos, Direction side, List<ExternalRecipeDef> defs) implements CustomPacketPayload {
        public static final Type<ExternalRecipes> TYPE = new Type<>(AE2Intelligence.id("smart_tree_external"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ExternalRecipes> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, ExternalRecipes::pos,
                Direction.STREAM_CODEC, ExternalRecipes::side,
                ExternalRecipeDef.CODEC.apply(ByteBufCodecs.list(256)), ExternalRecipes::defs,
                ExternalRecipes::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ChemicalRecipes(BlockPos pos, Direction side, List<MaterialRecipeDef> defs) implements CustomPacketPayload {
        public static final Type<ChemicalRecipes> TYPE = new Type<>(AE2Intelligence.id("smart_tree_chemical"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ChemicalRecipes> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, ChemicalRecipes::pos,
                Direction.STREAM_CODEC, ChemicalRecipes::side,
                MaterialRecipeDef.CODEC.apply(ByteBufCodecs.list(64)), ChemicalRecipes::defs,
                ChemicalRecipes::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- 注册 ----------

    /** C2S 处理器入口统一解包玩家（playToServer 的 player 必为服务端玩家） */
    private static ServerPlayer serverPlayer(IPayloadContext ctx) {
        return ctx.player() instanceof ServerPlayer sp ? sp : null;
    }

    /**
     * 注册全部载荷与处理器（协议版本 "8"：新增 ToggleMachineBlacklist + #mbl 头行；
     * v7 曾改自描述键路由/材料配方 kind 列；C2S 侧统一经 serverPlayer 解包出服务端玩家）
     */
    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("8");
        registrar.playToClient(OpenScreen.TYPE, OpenScreen.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeScreen.open(payload)));
        registrar.playToClient(StorageItems.TYPE, StorageItems.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeScreenHooks.storageItems(payload)));
        registrar.playToClient(TreeData.TYPE, TreeData.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeScreenHooks.treeData(payload)));
        registrar.playToServer(RequestStorage.TYPE, RequestStorage.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleRequestStorage(serverPlayer(ctx), payload)));
        registrar.playToServer(SetTarget.TYPE, SetTarget.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleSetTarget(serverPlayer(ctx), payload)));
        registrar.playToServer(ToggleTruncation.TYPE, ToggleTruncation.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleToggleTruncation(serverPlayer(ctx), payload)));
        registrar.playToServer(ToggleBlacklist.TYPE, ToggleBlacklist.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleToggleBlacklist(serverPlayer(ctx), payload)));
        registrar.playToServer(ToggleMachineBlacklist.TYPE, ToggleMachineBlacklist.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleToggleMachineBlacklist(serverPlayer(ctx), payload)));
        registrar.playToServer(SelectRecipe.TYPE, SelectRecipe.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleSelectRecipe(serverPlayer(ctx), payload)));
        registrar.playToServer(TogglePatternExpand.TYPE, TogglePatternExpand.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleTogglePatternExpand(serverPlayer(ctx), payload)));
        registrar.playToServer(OpenPatternEditor.TYPE, OpenPatternEditor.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleOpenPatternEditor(serverPlayer(ctx), payload)));
        registrar.playToServer(ExternalRecipes.TYPE, ExternalRecipes.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleExternalRecipes(serverPlayer(ctx), payload)));
        registrar.playToServer(ChemicalRecipes.TYPE, ChemicalRecipes.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleChemicalRecipes(serverPlayer(ctx), payload)));
        // 样板管理终端
        registrar.playToClient(OpenPatternManager.TYPE, OpenPatternManager.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.client.gui.PatternManageScreen.open(payload)));
        registrar.playToClient(PatternList.TYPE, PatternList.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.client.gui.PatternManageScreen.onPatternList(payload)));
        registrar.playToServer(RequestPatternList.TYPE, RequestPatternList.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleRequestPatternList(serverPlayer(ctx), payload)));
    }
}

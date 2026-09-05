package io.github.madoka520.ae2intelligence.network;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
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

    private SmartTreeNetwork() {
    }

    // ---------- 通用：部件定位编解码 ----------

    private static void writePos(RegistryFriendlyByteBuf buf, BlockPos pos, Direction side) {
        buf.writeBlockPos(pos);
        buf.writeByte(side.get3DDataValue());
    }

    private static BlockPos readPos(RegistryFriendlyByteBuf buf) {
        return buf.readBlockPos();
    }

    private static Direction readSide(RegistryFriendlyByteBuf buf) {
        return Direction.from3DDataValue(buf.readByte());
    }

    // ---------- S2C：打开界面 ----------

    public record OpenScreen(BlockPos pos, Direction side) implements CustomPacketPayload {
        public static final Type<OpenScreen> TYPE = new Type<>(AE2Intelligence.id("smart_tree_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenScreen> CODEC = new StreamCodec<>() {
            @Override
            public OpenScreen decode(RegistryFriendlyByteBuf buf) {
                var pos = readPos(buf);
                return new OpenScreen(pos, readSide(buf));
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, OpenScreen payload) {
                writePos(buf, payload.pos, payload.side);
            }
        };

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

    // ---------- C2S：选择配方（多配方物品手动指定；recipeId 为空串 = 清除选择） ----------

    public record SelectRecipe(BlockPos pos, Direction side, String itemId, String recipeId) implements CustomPacketPayload {
        public static final Type<SelectRecipe> TYPE = new Type<>(AE2Intelligence.id("smart_tree_select_recipe"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SelectRecipe> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SelectRecipe::pos,
                Direction.STREAM_CODEC, SelectRecipe::side,
                ByteBufCodecs.STRING_UTF8, SelectRecipe::itemId,
                ByteBufCodecs.STRING_UTF8, SelectRecipe::recipeId,
                SelectRecipe::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- C2S：双击节点 → 打开处理样板编辑（输入/输出按该节点已确定的配方预填） ----------

    public record OpenPatternEditor(BlockPos pos, Direction side, String itemId, String recipeId) implements CustomPacketPayload {
        public static final Type<OpenPatternEditor> TYPE = new Type<>(AE2Intelligence.id("smart_tree_open_editor"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenPatternEditor> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, OpenPatternEditor::pos,
                Direction.STREAM_CODEC, OpenPatternEditor::side,
                ByteBufCodecs.STRING_UTF8, OpenPatternEditor::itemId,
                ByteBufCodecs.STRING_UTF8, OpenPatternEditor::recipeId,
                OpenPatternEditor::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- C2S：依次截断/展开（树的收起按钮；delta<0 = 再截一层，delta>0 = 展开一层） ----------

    public record ToggleCollapse(BlockPos pos, Direction side, byte delta) implements CustomPacketPayload {
        public static final Type<ToggleCollapse> TYPE = new Type<>(AE2Intelligence.id("smart_tree_collapse"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ToggleCollapse> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, ToggleCollapse::pos,
                Direction.STREAM_CODEC, ToggleCollapse::side,
                ByteBufCodecs.BYTE, ToggleCollapse::delta,
                ToggleCollapse::new);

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

    // ---------- C2S：JEI 收割的外部配方（任意模组机器配方，客户端经各模组 JEI 插件提取） ----------

    /** 一条外部配方：产出物品 + 数量 + 输入材料 + JEI 分类 uid（客户端查机器名/图标用） */
    public record ExternalDef(String outputItemId, int outputCount, List<ItemStack> inputs, String category) {
        public static final StreamCodec<RegistryFriendlyByteBuf, ExternalDef> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, ExternalDef::outputItemId,
                ByteBufCodecs.VAR_INT, ExternalDef::outputCount,
                ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list(64)), ExternalDef::inputs,
                ByteBufCodecs.STRING_UTF8, ExternalDef::category,
                ExternalDef::new);
    }

    public record ExternalRecipes(BlockPos pos, Direction side, List<ExternalDef> defs) implements CustomPacketPayload {
        public static final Type<ExternalRecipes> TYPE = new Type<>(AE2Intelligence.id("smart_tree_external"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ExternalRecipes> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, ExternalRecipes::pos,
                Direction.STREAM_CODEC, ExternalRecipes::side,
                ExternalDef.CODEC.apply(ByteBufCodecs.list(256)), ExternalRecipes::defs,
                ExternalRecipes::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------- 注册 ----------

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("3");
        registrar.playToClient(OpenScreen.TYPE, OpenScreen.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen.open(payload)));
        registrar.playToClient(StorageItems.TYPE, StorageItems.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeScreenHooks.storageItems(payload)));
        registrar.playToClient(TreeData.TYPE, TreeData.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeScreenHooks.treeData(payload)));
        registrar.playToServer(RequestStorage.TYPE, RequestStorage.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.handleRequestStorage(
                        ctx.player() instanceof ServerPlayer sp ? sp : null, payload)));
        registrar.playToServer(SetTarget.TYPE, SetTarget.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> handleTarget(ctx.player() instanceof ServerPlayer sp ? sp : null, payload)));
        registrar.playToServer(ToggleTruncation.TYPE, ToggleTruncation.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> handleToggle(ctx.player() instanceof ServerPlayer sp ? sp : null, payload)));
        registrar.playToServer(ToggleBlacklist.TYPE, ToggleBlacklist.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.handleToggleBlacklist(
                        ctx.player() instanceof ServerPlayer sp ? sp : null, payload)));
        registrar.playToServer(SelectRecipe.TYPE, SelectRecipe.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.handleSelectRecipe(
                        ctx.player() instanceof ServerPlayer sp ? sp : null, payload)));
        registrar.playToServer(ToggleCollapse.TYPE, ToggleCollapse.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.handleToggleCollapse(
                        ctx.player() instanceof ServerPlayer sp ? sp : null, payload)));
        registrar.playToServer(TogglePatternExpand.TYPE, TogglePatternExpand.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.handleTogglePatternExpand(
                        ctx.player() instanceof ServerPlayer sp ? sp : null, payload)));
        registrar.playToServer(OpenPatternEditor.TYPE, OpenPatternEditor.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.handleOpenPatternEditor(
                        ctx.player() instanceof ServerPlayer sp ? sp : null, payload)));
        registrar.playToServer(ExternalRecipes.TYPE, ExternalRecipes.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.handleExternalRecipes(
                        ctx.player() instanceof ServerPlayer sp ? sp : null, payload)));
    }

    private static void handleTarget(ServerPlayer player, SetTarget payload) {
        io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.handleSetTarget(player, payload);
    }

    private static void handleToggle(ServerPlayer player, ToggleTruncation payload) {
        io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.handleToggle(player, payload);
    }
}

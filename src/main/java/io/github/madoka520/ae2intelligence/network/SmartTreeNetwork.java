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

    // ---------- S2C：树数据（序列化字符串） ----------

    public record TreeData(String data) implements CustomPacketPayload {
        public static final Type<TreeData> TYPE = new Type<>(AE2Intelligence.id("smart_tree_data"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TreeData> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, TreeData::data,
                TreeData::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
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

    // ---------- C2S：为物品指定配方 ----------

    public record SelectRecipe(BlockPos pos, Direction side, String itemId, String recipeId) implements CustomPacketPayload {
        public static final Type<SelectRecipe> TYPE = new Type<>(AE2Intelligence.id("smart_tree_select"));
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

    // ---------- 注册 ----------

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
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
        registrar.playToServer(SelectRecipe.TYPE, SelectRecipe.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.handleSelectRecipe(
                        ctx.player() instanceof ServerPlayer sp ? sp : null, payload)));
        registrar.playToServer(ToggleTruncation.TYPE, ToggleTruncation.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> handleToggle(ctx.player() instanceof ServerPlayer sp ? sp : null, payload)));
        registrar.playToServer(ToggleBlacklist.TYPE, ToggleBlacklist.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.handleToggleBlacklist(
                        ctx.player() instanceof ServerPlayer sp ? sp : null, payload)));
    }

    private static void handleTarget(ServerPlayer player, SetTarget payload) {
        io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.handleSetTarget(player, payload);
    }

    private static void handleToggle(ServerPlayer player, ToggleTruncation payload) {
        io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.handleToggle(player, payload);
    }
}

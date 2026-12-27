package io.github.madoka520.ae2intelligence.network;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.client.gui.MiscCellConfigScreen;
import io.github.madoka520.ae2intelligence.client.gui.PatternManageScreen;
import io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen;
import io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreenHooks;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.records.BatchEncodePatterns;
import io.github.madoka520.ae2intelligence.network.records.EditExistingPattern;
import io.github.madoka520.ae2intelligence.network.records.ExternalRecipes;
import io.github.madoka520.ae2intelligence.network.records.ChemicalRecipes;
import io.github.madoka520.ae2intelligence.network.records.OpenMiscCellConfig;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternCache;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternEditor;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternManager;
import io.github.madoka520.ae2intelligence.network.records.OpenScreen;
import io.github.madoka520.ae2intelligence.network.records.PatternGraph;
import io.github.madoka520.ae2intelligence.network.records.RequestPatternList;
import io.github.madoka520.ae2intelligence.network.records.RequestStorage;
import io.github.madoka520.ae2intelligence.network.records.RequestTree;
import io.github.madoka520.ae2intelligence.network.records.ReturnToManager;
import io.github.madoka520.ae2intelligence.network.records.ReturnToTree;
import io.github.madoka520.ae2intelligence.network.records.SelectRecipe;
import io.github.madoka520.ae2intelligence.network.records.SetCacheScroll;
import io.github.madoka520.ae2intelligence.network.records.SetMiscCellThreshold;
import io.github.madoka520.ae2intelligence.network.records.SetTarget;
import io.github.madoka520.ae2intelligence.network.records.StorageItems;
import io.github.madoka520.ae2intelligence.network.records.SwitchEncodingTerminal;
import io.github.madoka520.ae2intelligence.network.records.SwitchPatternTerminal;
import io.github.madoka520.ae2intelligence.network.records.TakePattern;
import io.github.madoka520.ae2intelligence.network.records.ToggleBlacklist;
import io.github.madoka520.ae2intelligence.network.records.ToggleMachineBlacklist;
import io.github.madoka520.ae2intelligence.network.records.TogglePatternExpand;
import io.github.madoka520.ae2intelligence.network.records.ToggleTruncation;
import io.github.madoka520.ae2intelligence.network.records.TreeDataPayload;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 智能合成树界面的网络载荷<b>注册中枢</b>与树分块工具。
 * <p>
 * 各载荷定义已拆分至本包<b>一载荷一文件</b>（S2C/C2S 见各自类注释）；
 * 界面为纯客户端屏幕（无容器菜单），与服务端部件的交互全部经由这些载荷：
 * C2S 携带部件位置（方块坐标 + 朝向）定位服务端部件实例。
 * <p>
 * <b>1.20.1 版本线</b>：Forge 1.20.1 没有 NeoForge 的 {@code RegisterPayloadHandlersEvent}，
 * 走 {@link SimpleChannel}——{@link #register()} 由主类构造器调用，按登记顺序给载荷编号
 * （客户端 / 服务端各自按同一顺序登记，编号自然对齐），处理器一律在主线程执行
 * （对应 main 分支的 {@code ctx.enqueueWork}）。载荷与编解码的写法不变，见
 * {@link io.github.madoka520.ae2intelligence.network.codec}。
 */
public final class SmartTreeNetwork {

    /** 工具类只放静态成员，禁止实例化 */
    private SmartTreeNetwork() {
    }

    /** 协议版本号：两边不一致时 Forge 拒绝连接，不会带着对不上的载荷格式进游戏。
     *  <p>
     *  本分支（1.20.1）不带无线终端：v12 里的 SelectWutTerminal / CycleWutTerminal 两个载荷
     *  不在本线（协议号沿用主线，不另起号）；ChemicalRecipes 保留——材料配方收割
     *  （流体上溯）仍走它，本分支不带化学品，化学品键自然不再产生。 */
    private static final String PROTOCOL = "12";

    /** 收发本模组全部载荷的通道（Forge 1.20.1 的 newSimpleChannel 带 4 参：
     *  通道名 + 版本 + 双侧版本兼容谓词——acceptMissingOr 允许"对面没声明"通过） */
    public static final SimpleChannel CHANNEL =
            NetworkRegistry.newSimpleChannel(AE2Intelligence.id("main"), () -> PROTOCOL,
                    NetworkRegistry.acceptMissingOr(PROTOCOL),
                    NetworkRegistry.acceptMissingOr(PROTOCOL));

    /** 单块字符数（低于 32767 的 STRING_UTF8 硬上限，留出余量） */
    private static final int TREE_CHUNK = 30000;

    /**
     * 服务端发送树数据的唯一入口：超长自动分块（单字符串超过 32767 字符会让
     * STRING_UTF8 编码抛异常、直接踢掉连接，2026-09-05 赛特斯环配方展开后
     * 树膨胀到 38K 字符触发过）
     */
    public static void sendTreeData(ServerPlayer player, String data) {
        if (data.length() <= TREE_CHUNK) {
            PacketDistributor.sendToPlayer(player, new TreeDataPayload(data, 0, 1));
            return;
        }
        int count = (data.length() + TREE_CHUNK - 1) / TREE_CHUNK;
        for (int i = 0; i < count; i++) {
            PacketDistributor.sendToPlayer(player, new TreeDataPayload(
                    data.substring(i * TREE_CHUNK, Math.min(data.length(), (i + 1) * TREE_CHUNK)), i, count));
        }
    }

    /**
     * 注册全部载荷与处理器（协议版本 "12"；锚点对象化——全部载荷的 pos+side 并成
     * {@link TerminalAnchor}，C2S 侧统一收到发包玩家）。
     * <p>
     * 必须在模组构造器里调（SimpleChannel 要求加载期登记完，进世界后不再收新载荷）。
     */
    public static void register() {
        PayloadRegistrar registrar = new PayloadRegistrar();
        registrar.playToClient(OpenScreen.class, OpenScreen.CODEC, payload -> SmartTreeScreen.open(payload));
        registrar.playToClient(StorageItems.class, StorageItems.CODEC, payload -> SmartTreeScreenHooks.storageItems(payload));
        registrar.playToClient(TreeDataPayload.class, TreeDataPayload.CODEC, payload -> SmartTreeScreenHooks.treeData(payload));
        registrar.playToServer(RequestStorage.class, RequestStorage.CODEC,
                (player, payload) -> SmartTreeHandlers.handleRequestStorage(player, payload));
        registrar.playToServer(RequestTree.class, RequestTree.CODEC,
                (player, payload) -> SmartTreeHandlers.handleRequestTree(player, payload));
        registrar.playToServer(SetTarget.class, SetTarget.CODEC,
                (player, payload) -> SmartTreeHandlers.handleSetTarget(player, payload));
        registrar.playToServer(ToggleTruncation.class, ToggleTruncation.CODEC,
                (player, payload) -> SmartTreeHandlers.handleToggleTruncation(player, payload));
        registrar.playToServer(ToggleBlacklist.class, ToggleBlacklist.CODEC,
                (player, payload) -> SmartTreeHandlers.handleToggleBlacklist(player, payload));
        registrar.playToServer(ToggleMachineBlacklist.class, ToggleMachineBlacklist.CODEC,
                (player, payload) -> SmartTreeHandlers.handleToggleMachineBlacklist(player, payload));
        registrar.playToServer(SelectRecipe.class, SelectRecipe.CODEC,
                (player, payload) -> SmartTreeHandlers.handleSelectRecipe(player, payload));
        registrar.playToServer(TogglePatternExpand.class, TogglePatternExpand.CODEC,
                (player, payload) -> SmartTreeHandlers.handleTogglePatternExpand(player, payload));
        registrar.playToServer(OpenPatternEditor.class, OpenPatternEditor.CODEC,
                (player, payload) -> SmartTreeHandlers.handleOpenPatternEditor(player, payload));
        registrar.playToServer(ExternalRecipes.class, ExternalRecipes.CODEC,
                (player, payload) -> SmartTreeHandlers.handleExternalRecipes(player, payload));
        // 材料配方收割（材料链上溯——本分支 1.20.1 只会收到流体侧；载荷名沿用主线）
        registrar.playToServer(ChemicalRecipes.class, ChemicalRecipes.CODEC,
                (player, payload) -> SmartTreeHandlers.handleMaterialRecipes(player, payload));
        // 样板管理终端
        registrar.playToClient(OpenPatternManager.class, OpenPatternManager.CODEC,
                payload -> PatternManageScreen.open(payload));
        registrar.playToClient(PatternGraph.class, PatternGraph.CODEC,
                payload -> PatternManageScreen.onPatternGraph(payload));
        registrar.playToServer(RequestPatternList.class, RequestPatternList.CODEC,
                (player, payload) -> SmartTreeHandlers.handleRequestPatternList(player, payload));
        registrar.playToServer(EditExistingPattern.class, EditExistingPattern.CODEC,
                (player, payload) -> SmartTreeHandlers.handleEditExistingPattern(player, payload));
        registrar.playToServer(TakePattern.class, TakePattern.CODEC,
                (player, payload) -> SmartTreeHandlers.handleTakePattern(player, payload));
        registrar.playToServer(SwitchPatternTerminal.class, SwitchPatternTerminal.CODEC,
                (player, payload) -> SmartTreeHandlers.handleSwitchPatternTerminal(player, payload));
        registrar.playToServer(OpenPatternCache.class, OpenPatternCache.CODEC,
                (player, payload) -> SmartTreeHandlers.handleOpenPatternCache(player, payload));
        registrar.playToServer(BatchEncodePatterns.class, BatchEncodePatterns.CODEC,
                (player, payload) -> SmartTreeHandlers.handleBatchEncode(player, payload));
        registrar.playToServer(SetCacheScroll.class, SetCacheScroll.CODEC,
                (player, payload) -> SmartTreeHandlers.handleSetCacheScroll(player, payload));
        // 杂物存储元件
        registrar.playToClient(OpenMiscCellConfig.class, OpenMiscCellConfig.CODEC,
                payload -> MiscCellConfigScreen.open(payload));
        registrar.playToServer(SetMiscCellThreshold.class, SetMiscCellThreshold.CODEC,
                (player, payload) -> SmartTreeHandlers.handleSetMiscCellThreshold(player, payload));
        registrar.playToServer(ReturnToManager.class, ReturnToManager.CODEC,
                (player, payload) -> SmartTreeHandlers.handleReturnToManager(player, payload));
        registrar.playToServer(SwitchEncodingTerminal.class, SwitchEncodingTerminal.CODEC,
                (player, payload) -> SmartTreeHandlers.handleSwitchEncodingTerminal(player, payload));
        registrar.playToServer(ReturnToTree.class, ReturnToTree.CODEC,
                (player, payload) -> SmartTreeHandlers.handleReturnToTree(player, payload));
    }

    /**
     * 登记器（对应 main 分支 NeoForge 的 {@code PayloadRegistrar}）：把"载荷类型 + 编解码 + 处理器"
     * 按登记顺序登进 {@link #CHANNEL}，并限定方向——客户端方向的包客户端发不出去，服务端方向的反之
     */
    private static final class PayloadRegistrar {

        /** 下一个载荷的编号（登记顺序即编号，收发两端各自按同一顺序登记） */
        private int nextIndex;

        /** 服务端 → 客户端：客户端主线程执行处理器 */
        <T extends CustomPacketPayload> void playToClient(Class<T> type, StreamCodec<FriendlyByteBuf, T> codec,
                                                          Consumer<T> handler) {
            CHANNEL.messageBuilder(type, nextIndex++, NetworkDirection.PLAY_TO_CLIENT)
                    .encoder((payload, buf) -> codec.encode(buf, payload))
                    .decoder(codec::decode)
                    .consumerMainThread((payload, ctx) -> handler.accept(payload))
                    .add();
        }

        /** 客户端 → 服务端：服务端主线程执行处理器，顺带交给它发包的玩家 */
        <T extends CustomPacketPayload> void playToServer(Class<T> type, StreamCodec<FriendlyByteBuf, T> codec,
                                                          BiConsumer<ServerPlayer, T> handler) {
            CHANNEL.messageBuilder(type, nextIndex++, NetworkDirection.PLAY_TO_SERVER)
                    .encoder((payload, buf) -> codec.encode(buf, payload))
                    .decoder(codec::decode)
                    .consumerMainThread((payload, ctx) -> handler.accept(ctx.get().getSender(), payload))
                    .add();
        }
    }
}

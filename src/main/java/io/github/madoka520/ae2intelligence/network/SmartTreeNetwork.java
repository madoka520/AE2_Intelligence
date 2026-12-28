package io.github.madoka520.ae2intelligence.network;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import io.github.madoka520.ae2intelligence.core.ModIds;
import io.github.madoka520.ae2intelligence.network.records.TerminalAnchor;
import io.github.madoka520.ae2intelligence.network.records.TreeDataPayload;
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
import io.github.madoka520.ae2intelligence.network.records.PatternGraph;
import io.github.madoka520.ae2intelligence.network.records.OpenScreen;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternManager;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternEditor;
import io.github.madoka520.ae2intelligence.network.records.OpenMiscCellConfig;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternCache;
import io.github.madoka520.ae2intelligence.network.records.ExternalRecipes;
import io.github.madoka520.ae2intelligence.network.records.EditExistingPattern;
import io.github.madoka520.ae2intelligence.network.records.SelectWutTerminal;
import io.github.madoka520.ae2intelligence.network.records.CycleWutTerminal;
import io.github.madoka520.ae2intelligence.network.records.ChemicalRecipes;
import io.github.madoka520.ae2intelligence.network.records.BatchEncodePatterns;

/**
 * 智能合成树界面的网络载荷<b>注册中枢</b>与树分块工具。
 * <p>
 * 各载荷定义已拆分至本包<b>一载荷一文件</b>（S2C/C2S 见各自类注释）；
 * 界面为纯客户端屏幕（无容器菜单），与服务端部件的交互全部经由这些载荷：
 * C2S 携带部件位置（方块坐标 + 朝向）定位服务端部件实例。
 * <p>
 * <b>本类是公共代码，不引用任何屏幕类</b>：S2C 载荷经 {@link ClientReceiver} 交给界面，
 * 实现由客户端在加载期装进来（{@code client.ClientSetup}）。专用服务端不装——这个 NeoForge
 * 版本（21.1）没有客户端专用的载荷注册事件，发送端也必须本地注册过载荷才有编码器，
 * 所以 S2C 的注册只能留在这份公共代码里，处理器里对落点做空值兜底。
 */
@EventBusSubscriber(modid = ModIds.MOD_ID)
public final class SmartTreeNetwork {

    /** 工具类只放静态成员，禁止实例化 */
    private SmartTreeNetwork() {
    }

    /**
     * S2C 载荷在客户端的落点（开屏、给界面喂数据）。由客户端在加载期经
     * {@link #installClientReceiver} 装入；专用服务端永不安装。
     */
    public interface ClientReceiver {
        void openScreen(OpenScreen payload);

        void storageItems(StorageItems payload);

        void treeData(TreeDataPayload payload);

        void openPatternManager(OpenPatternManager payload);

        void patternGraph(PatternGraph payload);

        void openMiscCellConfig(OpenMiscCellConfig payload);
    }

    /** 客户端落点（客户端加载期写入；S2C 处理器经 enqueueWork 在主线程读） */
    private static volatile ClientReceiver clientReceiver;

    /** S2C 交付：落点没装（只可能是专用服务端）就丢弃 */
    private static void deliver(java.util.function.Consumer<ClientReceiver> action) {
        ClientReceiver receiver = clientReceiver;
        if (receiver != null) {
            action.accept(receiver);
        }
    }

    /** 装入 S2C 的客户端落点（client.ClientSetup 在 FMLClientSetupEvent 调用） */
    public static void installClientReceiver(ClientReceiver receiver) {
        clientReceiver = receiver;
    }

    /** C2S 处理器入口统一解包玩家（playToServer 的 player 必为服务端玩家） */
    private static ServerPlayer serverPlayer(IPayloadContext ctx) {
        return ctx.player() instanceof ServerPlayer sp ? sp : null;
    }

    /**
     * 注册全部载荷与处理器（协议版本 "13"：树新增未加载节点——fn 列取值 "f" + C2S
     * {@code ExpandNode}（TREE_SPEC S-58），两端必须同版；v12 = WUT 切换按 ae2wtlib 版本号分流——
     * v11 删掉的循环切换载荷 {@code CycleWutTerminal} 加回来给旧版 ae2wtlib（&lt;19.5.0）用，
     * 新版（带终端选择）走 {@code SelectWutTerminal}，两个都注册、客户端按版本二选一地发；
     * v11 = 载荷改为 SelectWutTerminal（终端注册名 + 发起侧）；v10 = OpenScreen / OpenPatternManager
     * 增 wutSlot（经 WUT 打开时那台无线通用终端的背包槽位，选择小窗/循环 tooltip 据此取同一台 WUT）；
     * v9 = 锚点对象化——全部载荷的 pos+side 并成 {@link TerminalAnchor}（null 坐标 = 无线会话
     * 哨兵，无线终端物品自持会话不再依赖网络里的有线部件）；v8 曾新增 ToggleMachineBlacklist +
     * #mbl 头行；C2S 侧统一经 serverPlayer 解包出服务端玩家）
     */
    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("13");
        registrar.playToClient(OpenScreen.TYPE, OpenScreen.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> deliver(r -> r.openScreen(payload))));
        registrar.playToClient(StorageItems.TYPE, StorageItems.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> deliver(r -> r.storageItems(payload))));
        registrar.playToClient(TreeDataPayload.TYPE, TreeDataPayload.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> deliver(r -> r.treeData(payload))));
        registrar.playToServer(RequestStorage.TYPE, RequestStorage.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleRequestStorage(serverPlayer(ctx), payload)));
        registrar.playToServer(io.github.madoka520.ae2intelligence.network.records.RequestTree.TYPE,
                io.github.madoka520.ae2intelligence.network.records.RequestTree.CODEC, (payload, ctx) ->
                        ctx.enqueueWork(() -> SmartTreeHandlers.handleRequestTree(serverPlayer(ctx), payload)));
        registrar.playToServer(SetTarget.TYPE, SetTarget.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleSetTarget(serverPlayer(ctx), payload)));
        registrar.playToServer(ExpandNode.TYPE, ExpandNode.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleExpandNode(serverPlayer(ctx), payload)));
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
                ctx.enqueueWork(() -> deliver(r -> r.openPatternManager(payload))));
        registrar.playToClient(PatternGraph.TYPE, PatternGraph.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> deliver(r -> r.patternGraph(payload))));
        registrar.playToServer(RequestPatternList.TYPE, RequestPatternList.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleRequestPatternList(serverPlayer(ctx), payload)));
        registrar.playToServer(EditExistingPattern.TYPE, EditExistingPattern.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleEditExistingPattern(serverPlayer(ctx), payload)));
        registrar.playToServer(TakePattern.TYPE, TakePattern.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleTakePattern(serverPlayer(ctx), payload)));
        registrar.playToServer(SwitchPatternTerminal.TYPE, SwitchPatternTerminal.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleSwitchPatternTerminal(serverPlayer(ctx), payload)));
        registrar.playToServer(OpenPatternCache.TYPE, OpenPatternCache.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleOpenPatternCache(serverPlayer(ctx), payload)));
        registrar.playToServer(BatchEncodePatterns.TYPE, BatchEncodePatterns.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleBatchEncode(serverPlayer(ctx), payload)));
        registrar.playToServer(SetCacheScroll.TYPE, SetCacheScroll.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleSetCacheScroll(serverPlayer(ctx), payload)));
        // 杂物存储元件
        registrar.playToClient(OpenMiscCellConfig.TYPE,
                OpenMiscCellConfig.CODEC, (payload, ctx) ->
                        ctx.enqueueWork(() -> deliver(r -> r.openMiscCellConfig(payload))));
        registrar.playToServer(io.github.madoka520.ae2intelligence.network.records.SetMiscCellThreshold.TYPE,
                io.github.madoka520.ae2intelligence.network.records.SetMiscCellThreshold.CODEC, (payload, ctx) ->
                        ctx.enqueueWork(() -> SmartTreeHandlers.handleSetMiscCellThreshold(serverPlayer(ctx), payload)));
        registrar.playToServer(ReturnToManager.TYPE, ReturnToManager.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleReturnToManager(serverPlayer(ctx), payload)));
        registrar.playToServer(SelectWutTerminal.TYPE, SelectWutTerminal.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleSelectWutTerminal(serverPlayer(ctx), payload)));
        registrar.playToServer(CycleWutTerminal.TYPE, CycleWutTerminal.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleCycleWutTerminal(serverPlayer(ctx), payload)));
        registrar.playToServer(SwitchEncodingTerminal.TYPE, SwitchEncodingTerminal.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleSwitchEncodingTerminal(serverPlayer(ctx), payload)));
        registrar.playToServer(ReturnToTree.TYPE, ReturnToTree.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeHandlers.handleReturnToTree(serverPlayer(ctx), payload)));
    }
}

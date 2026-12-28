package io.github.madoka520.ae2intelligence.network;

import io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen;
import io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreenHooks;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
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
 */
@EventBusSubscriber(modid = ModIds.MOD_ID)
public final class SmartTreeNetwork {

    /** 工具类只放静态成员，禁止实例化 */
    private SmartTreeNetwork() {
    }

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
                ctx.enqueueWork(() -> SmartTreeScreen.open(payload)));
        registrar.playToClient(StorageItems.TYPE, StorageItems.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeScreenHooks.storageItems(payload)));
        registrar.playToClient(TreeDataPayload.TYPE, TreeDataPayload.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> SmartTreeScreenHooks.treeData(payload)));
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
                ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.client.gui.PatternManageScreen.open(payload)));
        registrar.playToClient(PatternGraph.TYPE, PatternGraph.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.client.gui.PatternManageScreen.onPatternGraph(payload)));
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
        registrar.playToClient(io.github.madoka520.ae2intelligence.network.records.OpenMiscCellConfig.TYPE,
                io.github.madoka520.ae2intelligence.network.records.OpenMiscCellConfig.CODEC, (payload, ctx) ->
                        ctx.enqueueWork(() -> io.github.madoka520.ae2intelligence.client.gui.MiscCellConfigScreen.open(payload)));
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

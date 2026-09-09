package io.github.madoka520.ae2intelligence.parts;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.IGridNode;
import appeng.api.stacks.GenericStack;
import appeng.helpers.patternprovider.PatternContainer;
import appeng.parts.reporting.PatternAccessTerminalPart;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * 智能样板管理终端的部件本体。
 * <p>
 * 继承 AE2 的样板管理终端部件（模型/配置/联动行为原版同款）。右键打开本模组的
 * 样板总览界面：<b>按模组分组</b>的只读视图（分组只读；样板本身的取出/放回与
 * 编辑在后续阶段接入），复用树画布呈现：根 → 模组 → 样板。
 */
public class PartSmartPatternAccessTerminal extends PatternAccessTerminalPart {

    /** 样板列表总行数上限（超限截断并告警——成熟网络的样板可能上千条） */
    private static final int MAX_ROWS = 960;
    /** 单包行数上限（PatternList 载荷列表上限同值） */
    private static final int ROWS_PER_PACKET = 240;

    /** AE2 部件框架要求的构造（PartItem 工厂创建部件实例时调用） */
    public PartSmartPatternAccessTerminal(appeng.api.parts.IPartItem<?> partItem) {
        super(partItem);
    }

    /** 玩家空手右键部件（服务端）：打开智能样板管理界面并推送样板列表 */
    @Override
    public boolean onUseWithoutItem(Player player, Vec3 pos) {
        if (player instanceof ServerPlayer serverPlayer) {
            var tile = this.getHost().getBlockEntity();
            BlockPos blockPos = tile.getBlockPos();
            Direction side = this.getSide();
            PacketDistributor.sendToPlayer(serverPlayer, new SmartTreeNetwork.OpenPatternManager(blockPos, side));
            sendPatternList(serverPlayer, blockPos, side);
        }
        return true;
    }

    /** 枚举网络全部样板容器里的样板并分块推送（打开与刷新共用） */
    public void sendPatternList(ServerPlayer player, BlockPos pos, Direction side) {
        List<SmartTreeNetwork.PatternRowDef> rows = collectRows(this.getMainNode().getNode(), player);
        for (int from = 0; from < rows.size(); from += ROWS_PER_PACKET) {
            var chunk = rows.subList(from, Math.min(rows.size(), from + ROWS_PER_PACKET));
            PacketDistributor.sendToPlayer(player, new SmartTreeNetwork.PatternList(
                    pos, side, from + ROWS_PER_PACKET >= rows.size(), new ArrayList<>(chunk)));
        }
        if (rows.isEmpty()) {
            PacketDistributor.sendToPlayer(player, new SmartTreeNetwork.PatternList(pos, side, true, List.of()));
        }
    }

    /**
     * 枚举网格全部样板容器（PatternContainer）的样板，解码为概要行。
     * 枚举口径与原版样板管理终端一致（可见性/排序遵循容器声明）；
     * 解码失败（非样板物品/坏数据）的槽位跳过。
     */
    private static List<SmartTreeNetwork.PatternRowDef> collectRows(IGridNode node, ServerPlayer player) {
        var rows = new ArrayList<SmartTreeNetwork.PatternRowDef>();
        if (node == null || node.getGrid() == null) {
            return rows;
        }
        var level = player.serverLevel();
        var grid = node.getGrid();
        for (Class<?> machineClass : grid.getMachineClasses()) {
            if (!PatternContainer.class.isAssignableFrom(machineClass)) {
                continue;
            }
            for (var machine : grid.getMachines(machineClass)) {
                if (!(machine instanceof PatternContainer container) || !container.isVisibleInTerminal()) {
                    continue;
                }
                var inv = container.getTerminalPatternInventory();
                for (int slot = 0; slot < inv.size(); slot++) {
                    ItemStack stack = inv.getStackInSlot(slot);
                    IPatternDetails details = PatternDetailsHelper.decodePattern(stack, level);
                    if (details == null) {
                        continue;
                    }
                    var output = details.getPrimaryOutput();
                    String outputId = output.what() instanceof appeng.api.stacks.AEItemKey itemKey
                            ? itemKey.getId().toString() : "";
                    if (outputId.isEmpty()) {
                        continue;   // 非物品产物（流体/化学品样板）暂不进总览
                    }
                    rows.add(new SmartTreeNetwork.PatternRowDef(
                            stack.getItem().builtInRegistryHolder().key().location().toString(),
                            outputId,
                            (int) Math.max(1, output.amount()),
                            inputsSummary(details)));
                    if (rows.size() >= MAX_ROWS) {
                        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.warn(
                                "[样板管理] 样板行数超过上限 {}，截断", MAX_ROWS);
                        return rows;
                    }
                }
            }
        }
        rows.sort((a, b) -> a.outputItemId().compareTo(b.outputItemId()));
        return rows;
    }

    /** 样板输入摘要（tooltip 展示）：各输入的可能代表显示名用 + 连接 */
    private static String inputsSummary(IPatternDetails details) {
        var sb = new StringBuilder();
        for (var input : details.getInputs()) {
            var possible = input.getPossibleInputs();
            if (possible.length == 0) {
                continue;
            }
            GenericStack stack = possible[0];
            if (sb.length() > 0) {
                sb.append('+');
            }
            sb.append(stack.what().getDisplayName().getString());
            if (stack.amount() > 1) {
                sb.append('×').append(stack.amount());
            }
        }
        return sb.toString();
    }
}

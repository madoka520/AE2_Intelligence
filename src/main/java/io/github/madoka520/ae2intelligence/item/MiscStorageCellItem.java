package io.github.madoka520.ae2intelligence.item;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.SmartTreeConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Optional;

/**
 * 智能物品存储元件（物品）：261 个 16k 原生元件合并成的单一元件物品——
 * 4,276,224 字节、类型上限精确 16384（AE2 每元件硬钳 63 类型且 63 不整除
 * 16384，页级硬件 16443 槽富余、路由层封顶 16384）。
 * <p>
 * 行为（合并库存 {@link io.github.madoka520.ae2intelligence.cell.MiscCellInventory}）：
 * 网络里尚不存在的新类型物品自动收入（每类型至多阈值数量）；IO 端口可把网络总量
 * &lt; 阈值的物品搬入、≥ 阈值的物品搬出。阈值手持右键调整。
 * 数据为 AE2 原生元件格式（逐页 STORAGE_CELL_INV），可被驱动器/箱子/端口正常识别。
 */
public class MiscStorageCellItem extends Item {

    public MiscStorageCellItem(Properties properties) {
        super(properties);
    }

    /** 手持右键 → 打开阈值配置界面（服务端只发开屏包；手持物品在两手之一） */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            PacketDistributor.sendToPlayer(serverPlayer,
                    new io.github.madoka520.ae2intelligence.network.records.OpenMiscCellConfig(
                            thresholdOf(stack), typeCountOf(stack)));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    /** 当前阈值（组件优先，缺省取全局配置默认） */
    public static int thresholdOf(ItemStack stack) {
        Integer value = stack.get(AE2Intelligence.MISC_CELL_THRESHOLD.get());
        return value != null ? value : SmartTreeConfig.MISC_CELL_DEFAULT_THRESHOLD.get();
    }

    /** 已存类型数（客户端从同步组件直读，不建库存：各页列表长度合计） */
    public static int typeCountOf(ItemStack stack) {
        int count = 0;
        for (ItemStack page : stack.getOrDefault(AE2Intelligence.MISC_CELL_PAGES.get(),
                java.util.List.<ItemStack>of())) {
            count += page.getOrDefault(appeng.api.ids.AEComponents.STORAGE_CELL_INV,
                    java.util.List.<appeng.api.stacks.GenericStack>of()).size();
        }
        return count;
    }

    /** 已用字节数（逐页按 AE2 原生口径合计：类型×每类型字节 + 物品数/8 每页向上取整。
     *  每类型字节成本随页档位走（1k 页 8 / 16k 页 128——从页堆物品的 IBasicCellItem
     *  实时读，历史遗留 1k 页组件也算得准）；物品 8 个/字节是 AEKeyType 基类默认 */
    public static long usedBytesOf(ItemStack stack) {
        long bytes = 0;
        for (ItemStack page : stack.getOrDefault(AE2Intelligence.MISC_CELL_PAGES.get(),
                java.util.List.<ItemStack>of())) {
            var list = page.getOrDefault(appeng.api.ids.AEComponents.STORAGE_CELL_INV,
                    java.util.List.<appeng.api.stacks.GenericStack>of());
            long items = 0;
            for (var genericStack : list) {
                items += genericStack.amount();
            }
            int bytesPerType = page.getItem() instanceof appeng.api.storage.cells.IBasicCellItem basicCell
                    ? basicCell.getBytesPerType(page) : 8;
            bytes += list.size() * (long) bytesPerType + (items + 7) / 8;
        }
        return bytes;
    }

    /** tooltip：与 AE2 原生元件完全同款（同 Tooltips 助手/同本地化/同比率配色，
     *  2026-10-25 用户定稿"tooltip 应和 ae 系列同类型物品相同"）+ 阈值一行专属数据；
     *  使用说明只在 AE2 指南页 */
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(appeng.core.localization.Tooltips.bytesUsed(
                usedBytesOf(stack),
                io.github.madoka520.ae2intelligence.cell.MiscCellInventory.TOTAL_BYTES));
        lines.add(appeng.core.localization.Tooltips.typesUsed(
                typeCountOf(stack),
                io.github.madoka520.ae2intelligence.cell.MiscCellInventory.TOTAL_TYPES));
        lines.add(Component.translatable("gui.ae2intelligence.misc_cell.threshold")
                .append(": ")
                .append(io.github.madoka520.ae2intelligence.cell.MiscCellInventory.formatAmount(
                        thresholdOf(stack))));
    }

    /** tooltip 图标区：与 AE2 原生元件同款（同一 StorageCellTooltipComponent——内容按数量降序
     *  取前 N 个物品图标，随 AE2 的 tooltip 配置；本元件无升级卡槽传空表，showAmounts 同款），
     *  渲染器复用 AE2 为该组件注册的客户端渲染 */
    @Override
    public Optional<net.minecraft.world.inventory.tooltip.TooltipComponent> getTooltipImage(ItemStack stack) {
        var inventory = io.github.madoka520.ae2intelligence.cell.MiscCellHandler.INSTANCE
                .getCellInventory(stack, null);
        var content = new java.util.ArrayList<appeng.api.stacks.GenericStack>();
        boolean hasMoreContent = false;
        if (appeng.core.AEConfig.instance().isTooltipShowCellContent()) {
            var available = inventory.getAvailableStacks();
            for (var entry : available) {
                content.add(new appeng.api.stacks.GenericStack(entry.getKey(), entry.getLongValue()));
            }
            content.sort(java.util.Comparator.comparingLong(appeng.api.stacks.GenericStack::amount).reversed());
            int maxShown = appeng.core.AEConfig.instance().getTooltipMaxCellContentShown();
            hasMoreContent = content.size() > maxShown;
            if (hasMoreContent) {
                content.subList(maxShown, content.size()).clear();
            }
        }
        return Optional.of(new appeng.items.storage.StorageCellTooltipComponent(
                java.util.List.of(), content, hasMoreContent, true));
    }
}

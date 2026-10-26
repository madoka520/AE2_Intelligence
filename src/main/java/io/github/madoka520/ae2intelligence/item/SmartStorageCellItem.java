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
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Optional;

/**
 * ME 智能存储元件（物品族，2026-10-25 用户定稿分档家族+升级链）：每档是若干
 * 16k 原生元件页的合并体（见 {@link io.github.madoka520.ae2intelligence.cell.MiscCellInventory}），
 * 命名与定价随 AE2 元件档位风格——
 * <pre>16k(1页/63型) → 64k(4页/252) → 256k(16页/1008) → 1m(64页/4032) → 4m(261页/16384)</pre>
 * 16k = 元件外壳 + 16k 存储组件 + 智能处理器（基础配方）；每上一档 = 低档元件 ×1 +
 * 同档存储组件 ×3（字节严格 ×4，镜像 AE2 组件档位定价）；4m = 1m 元件 ×4。
 * 升级配方（{@link io.github.madoka520.ae2intelligence.crafting.SmartCellUpgradeRecipe}）
 * 保留低档元件内的页数据与 Limit，升级不吞内容。
 * <p>
 * 行为：网络里尚不存在的新类型物品自动收入（每类型至多 Limit 数量）；IO 端口可把
 * 网络总量 &lt; Limit 的物品搬入、≥ Limit 的物品搬出。Limit 手持右键调整。
 * 数据为 AE2 原生元件格式（逐页 STORAGE_CELL_INV），可被驱动器/箱子/端口正常识别。
 */
public class SmartStorageCellItem extends Item {

    /** 整族类型上限硬顶（1m 起为 16384——任何整合包的物品种类实际封顶） */
    public static final int TYPE_CAP = 16384;
    /** AE2 原生每页（每元件）的 63 类型硬上限 */
    public static final int TYPES_PER_PAGE = 63;

    private final int pageCount;
    private final long bytesPerPage;
    private final java.util.function.Supplier<net.minecraft.world.item.Item> pageItem;
    private final int totalTypes;

    /**
     * 类型上限 = 页数 × 63 封顶 16384（<b>物理满额</b>，2026-10-25 用户定稿"杂物元件类型少+贵没意义"
     * ——门槛不再另设：合并的本意就是"N 个原版元件压进一个元件位"，类型给满，
     * 每 1k 组件当量的类型槽与原版元件恒等=63，价值=类型平价+元件位压缩+智能功能；
     * 4k 起用 1k 元件做页即为此——同字节下类型槽密度是 16k 页的 4 倍）。
     *
     * @param pageCount    合并页数
     * @param bytesPerPage 每页字节数（随页元件规格：1k/16k = 1024/16384）
     * @param pageItem     页元件物品（懒取——物品注册期不可直接 .get()，运行期解析）
     */
    public SmartStorageCellItem(Properties properties, int pageCount, long bytesPerPage,
                                java.util.function.Supplier<net.minecraft.world.item.Item> pageItem) {
        super(properties);
        this.pageCount = pageCount;
        this.bytesPerPage = bytesPerPage;
        this.pageItem = pageItem;
        this.totalTypes = (int) Math.min((long) pageCount * TYPES_PER_PAGE, TYPE_CAP);
    }

    /** 该档合并页数 */
    public int pageCount() {
        return this.pageCount;
    }

    /** 该档类型上限（页数×63，封顶 16384） */
    public int totalTypes() {
        return this.totalTypes;
    }

    /** 该档字节预算（页数 × 每页字节数） */
    public long totalBytes() {
        return (long) this.pageCount * this.bytesPerPage;
    }

    /** 该档页元件物品（懒解析） */
    public net.minecraft.world.item.Item pageItem() {
        return this.pageItem.get();
    }

    /** 手持右键 → 打开 Limit 配置界面（服务端只发开屏包；手持物品在两手之一） */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            PacketDistributor.sendToPlayer(serverPlayer,
                    new io.github.madoka520.ae2intelligence.network.records.OpenMiscCellConfig(
                            thresholdOf(stack)));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    /** 当前 Limit（组件优先，缺省取全局配置默认；单一实现，开屏载荷/tooltip/库存判定共用） */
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
     *  每类型字节成本随页档位走（16k 页 128——从页堆物品的 IBasicCellItem 实时读，
     *  历史遗留 1k 页组件也算得准）；物品 8 个/字节是 AEKeyType 基类默认 */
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
     *  2026-10-25 用户定稿"tooltip 应和 ae 系列同类型物品相同"）+ Limit 一行专属数据；
     *  使用说明只在 AE2 指南页 */
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var cell = (SmartStorageCellItem) stack.getItem();
        lines.add(appeng.core.localization.Tooltips.bytesUsed(usedBytesOf(stack), cell.totalBytes()));
        lines.add(appeng.core.localization.Tooltips.typesUsed(typeCountOf(stack), cell.totalTypes()));
        lines.add(Component.translatable("gui.ae2intelligence.misc_cell.threshold")
                .append(": ")
                .append(io.github.madoka520.ae2intelligence.cell.MiscCellInventory.formatAmount(
                        thresholdOf(stack))));
    }

    /** tooltip 图标区：与 AE2 原生元件同款（同一 StorageCellTooltipComponent——内容按数量降序
     *  取前 N 个物品图标，随 AE2 的 tooltip 配置；本元件无升级卡槽传空表，showAmounts 同款），
     *  渲染器复用 AE2 为该组件注册的客户端渲染 */
    @Override
    public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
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

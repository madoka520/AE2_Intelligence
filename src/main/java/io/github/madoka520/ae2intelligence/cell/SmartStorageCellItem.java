package io.github.madoka520.ae2intelligence.cell;

import io.github.madoka520.ae2intelligence.config.SmartTreeConfig;
import io.github.madoka520.ae2intelligence.core.ModDataComponents;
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

    private final long totalBytes;

    /**
     * 扁平引擎 + <b>动态类型上限 + 空置锁定</b>（2026-10-25 用户第四轮定稿：
     * 定死版在低 Limit 下浪费物品位（64k 档 Limit 64 只用一半），改为动态导出 +
     * 空置门禁）：<b>物品位 = 字节 × 8（类型不占字节）；类型上限 = 物品位 ÷ Limit
     * （至少 1，封顶 16,384）；每种 ≤ Limit；Limit 只在元件空置时可改</b>——
     * 存续期间类型上限稳定不动，空置调整即时跟随。
     *
     * @param totalBytes 该档字节预算（1k=1024 … 256m=268435456）
     */
    public SmartStorageCellItem(Properties properties, long totalBytes) {
        super(properties);
        this.totalBytes = totalBytes;
    }

    /** 该档字节预算 */
    public long totalBytes() {
        return this.totalBytes;
    }

    /** 该堆的类型上限（物品位 ÷ Limit，至少 1 封顶 16,384；tooltip/界面共用——
     *  Limit 仅空置可改，存续期间本值稳定） */
    public static int typeCapOf(ItemStack stack) {
        long bytes = stack.getItem() instanceof SmartStorageCellItem cell ? cell.totalBytes() : 4_194_304L;
        long limit = Math.max(1, thresholdOf(stack));
        return (int) Math.max(1, Math.min(bytes * 8 / limit, 16384));
    }

    /** 当前状态下允许的 Limit 上限（双重钳幅）：①恒 ≤ 元件<b>字节数</b>（2026-10-27 用户定稿
     *  "物品数量上限不应该超过元件的字节数"——超过字节数的量物理不可达，且会把类型上限压成
     *  1 个，丧失杂物抽屉意义；附带保证类型上限 ≥ 8）；②物品位 ÷ 已存类型数（保证按新
     *  Limit 导出的类型上限不低于已存类型数，存量永不被设置失效）。下调与设 0（清空模式）
     *  恒在范围内——误设清空模式直接改回原值即可，无需先清空 */
    public static long maxLimitOf(ItemStack stack) {
        long bytes = stack.getItem() instanceof SmartStorageCellItem cell ? cell.totalBytes() : 4_194_304L;
        long cap = Math.min(bytes, 1_000_000_000L);
        int stored = typeCountOf(stack);
        if (stored > 0) {
            cap = Math.min(cap, bytes * 8 / stored);
        }
        return cap;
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

    /**
     * 当前 Limit（组件优先，缺省取全局配置默认；单一实现，开屏载荷/tooltip/库存判定共用）。
     * 读取即钳到元件字节数（2026-10-27 用户定稿"物品数量上限不应该超过元件的字节数"——
     * 超过字节数的 Limit 物理上不可达且会把类型上限压成 1 个；历史超设值读取时自动收敛，
     * 无需迁移）。附带不变量：Limit ≤ 字节数 ⇒ 类型上限 = 物品位÷Limit ≥ 8——元件永远
     * 至少是个 8 类杂物抽屉；默认 1000 在最小元件（1k=1024 字节）上也合法。
     */
    public static int thresholdOf(ItemStack stack) {
        long bound = stack.getItem() instanceof SmartStorageCellItem cell
                ? cell.totalBytes() : 1_000_000_000L;
        Integer value = stack.get(ModDataComponents.MISC_CELL_THRESHOLD.get());
        long raw = value != null ? value : SmartTreeConfig.MISC_CELL_DEFAULT_THRESHOLD.get();
        return (int) Math.max(0, Math.min(raw, bound));
    }

    /** 已存类型数（客户端从同步组件直读，不建库存；扁平 STORAGE_CELL_INV 优先，
     *  旧页格式兜底——迁移前 tooltip 也算得准） */
    public static int typeCountOf(ItemStack stack) {
        var flat = stack.get(appeng.api.ids.AEComponents.STORAGE_CELL_INV);
        if (flat != null) {
            return flat.size();
        }
        int count = 0;
        for (ItemStack page : stack.getOrDefault(ModDataComponents.MISC_CELL_PAGES.get(),
                java.util.List.<ItemStack>of())) {
            count += page.getOrDefault(appeng.api.ids.AEComponents.STORAGE_CELL_INV,
                    java.util.List.<appeng.api.stacks.GenericStack>of()).size();
        }
        return count;
    }

    /** 已用字节数（扁平引擎统一口径：类型数×8 + 物品数向上取整/8；
     *  旧页格式兜底按各页元件规格算——迁移前 tooltip 也算得准） */
    public static long usedBytesOf(ItemStack stack) {
        var flat = stack.get(appeng.api.ids.AEComponents.STORAGE_CELL_INV);
        if (flat != null) {
            long items = 0;
            for (var genericStack : flat) {
                items += genericStack.amount();
            }
            return flat.size() * 8L + (items + 7) / 8;
        }
        long bytes = 0;
        for (ItemStack page : stack.getOrDefault(ModDataComponents.MISC_CELL_PAGES.get(),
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
        lines.add(appeng.core.localization.Tooltips.typesUsed(typeCountOf(stack), typeCapOf(stack)));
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

package io.github.madoka520.ae2intelligence.compat;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;

/**
 * MEGA Cells（大宗存储）可选联动（2026-10-22 用户定稿"兼容一下 mega"）：大宗压缩链的
 * 树上可见化。
 * <p>
 * <b>为什么需要联动</b>：大宗压缩（锭/粒/块自动互转）是 MEGA 的<b>运行时服务</b>
 * （{@code CompressionService} 扫原版 9x 合成表攒链，大宗元件存取时直接换算）——全程不产生
 * 配方对象、MEGA 无查看器插件，本模组的两条配方通道（原版索引 / EMI·JEI 收割）结构上都
 * 看不见它。联动的呈现方式：产物为压缩链<b>非基础档</b>变体（红石块这类）且材料摘要含
 * 低档位来源物品的配方行，并入"大宗存储元件"机器位（{@code TreeEntries.machineSlots}）——
 * 同一 9x 转换的"无工作台自动执行方"可见化；点击可选作机器（合成样板的投放不看机器清单，
 * 语义无害），机器黑名单照常按机器键过滤。
 * <p>
 * 查询走 MEGA 公开的静态 API（{@code CompressionService.getChain}），链在客户端也有
 * 同步副本（其 cutoff 功能需要），服务端/客户端同一路径；megacells 不在场时本类的一切
 * 判别恒空（Holder 隔离，缺库不加载其类）。
 */
public final class MegaCompatibility {

    /** 工具类只放静态成员，禁止实例化 */
    private MegaCompatibility() {
    }

    /** megacells 是否在场 */
    public static boolean enabled() {
        return net.neoforged.fml.ModList.get().isLoaded("megacells");
    }

    /** 大宗存储元件物品（压缩行并入的"机器"图标；megacells 不在场 = EMPTY） */
    public static ItemStack bulkCellIcon() {
        if (!enabled()) {
            return ItemStack.EMPTY;
        }
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse("megacells:bulk_item_cell"));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    /**
     * 产物物品的大宗压缩<b>低档位来源</b>物品 id（如 红石块 → {@code minecraft:redstone}；
     * 取链内该物品的下一档）。不在任何链 / 本身就是链的基础档（最低位，没有更低的来源）
     * 返回 null。调用方用配方行的材料摘要 {@code contains(来源id)} 精确匹配 9x 行，
     * 避免误并入同产物的无关配方行。
     */
    @Nullable
    public static String bulkSourceId(Item output) {
        if (!enabled() || output == Items.AIR) {
            return null;
        }
        return Holder.bulkSourceId(output);
    }

    /** 类加载隔离层：megacells 缺库时本嵌套类不被加载（对齐 AmCompatibility 的 holder 范式） */
    private static final class Holder {

        @Nullable
        static String bulkSourceId(Item output) {
            var chain = gripe._90.megacells.misc.CompressionService.getChain(
                    appeng.api.stacks.AEItemKey.of(new ItemStack(output)));
            if (chain.isEmpty()) {
                return null;
            }
            for (int i = 1; i < chain.size(); i++) {
                // 非基础档：有低一档的来源（基础档 i=0 没有，天然跳过）
                if (chain.getItem(i).is(output)) {
                    var lower = chain.getItem(i - 1).getItem();
                    return BuiltInRegistries.ITEM.getKey(lower).toString();
                }
            }
            return null;
        }
    }
}

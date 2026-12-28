package io.github.madoka520.ae2intelligence.compat;

import io.github.madoka520.ae2intelligence.compat.FusableTerminals;
import io.github.madoka520.ae2intelligence.core.ModIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 无线智能样板管理终端的<b>公共侧工具</b>：物品本身（{@code WirelessSmartAccessTerminalItem}）
 * 继承 ae2wtlib 的 {@code ItemWT}——缺库时该类不可加载，而融合配方/部件切换清单等
 * common 代码仍要判别这种物品，统一走这里（只经注册表/物品 id，<b>零 ItemWT 类型引用</b>）。
 * <ul>
 * <li>融合：无线智能样板管理终端也可作为 {@code SmartTerminalFusionRecipe} 的"智能端"，
 * 融合清单存物品 CUSTOM_DATA（{@link FusableTerminals#TAG}），随物品走；</li>
 * <li>随身生效：玩家背包里带着它，其融合终端就并入管理总览的切换目标清单
 * （{@code PartSmartPatternAccessTerminal#switchableTerminalsFor} 按玩家视角合并）。</li>
 * </ul>
 */
public final class WirelessSmartAccessTerminals {

    /** 工具类只放静态成员，禁止实例化 */
    private WirelessSmartAccessTerminals() {
    }

    /** 无线智能样板管理终端的物品 id（物品由 wireless.WirelessTerminalHooks 注册；这里按 id 查注册表，不引用它） */
    private static final ResourceLocation ITEM_ID = ModIds.id("wireless_smart_pattern_access_terminal");

    /** 无线终端是否在场可用（ae2wtlib 不在则物品未注册，一切判别恒 false） */
    public static boolean enabled() {
        return net.neoforged.fml.ModList.get().isLoaded("ae2wtlib");
    }

    /** 该堆是否为无线智能样板管理终端（物品未注册时恒 false；enabled() 先行守卫，缺库时不查注册表） */
    public static boolean isWirelessSmartAccess(ItemStack stack) {
        return enabled() && !stack.isEmpty()
                && stack.getItem() == BuiltInRegistries.ITEM.get(ITEM_ID);
    }

    /** 无线智能样板管理终端物品堆（未注册时 EMPTY——展示配方侧跳过无线变体用） */
    public static ItemStack stack() {
        return enabled() ? new ItemStack(BuiltInRegistries.ITEM.get(ITEM_ID)) : ItemStack.EMPTY;
    }

    /** 玩家背包（全部隔层含主背包/盔甲/副手——getContainerSize 覆盖 compartments 全部）
     *  里所有无线智能样板管理终端携带的融合清单，按背包出现序去重合并——多台各带
     *  各的融合，全部生效 */
    public static List<String> fusedIdsIn(Player player) {
        var out = new ArrayList<String>();
        if (!enabled()) {
            return out;
        }
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (isWirelessSmartAccess(stack)) {
                for (String id : FusableTerminals.fusedIds(stack)) {
                    if (!out.contains(id)) {
                        out.add(id);
                    }
                }
            }
        }
        return out;
    }
}

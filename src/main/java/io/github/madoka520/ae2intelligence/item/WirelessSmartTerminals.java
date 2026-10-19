package io.github.madoka520.ae2intelligence.item;

import io.github.madoka520.ae2intelligence.compat.WirelessTerminalHooks;
import net.minecraft.world.item.ItemStack;

/**
 * 无线智能样板<b>编码</b>终端的公共侧工具（镜像 {@link WirelessSmartAccessTerminals}）：
 * 物品本身（{@code WirelessSmartTerminalItem}）继承 ae2wtlib 的 {@code ItemWT}——
 * 缺库时该类不可加载，而融合配方/切换清单等 common 代码仍要判别这种物品，统一走
 * 这里（只经注册表/物品 id，<b>零 ItemWT 类型引用</b>）。
 * <ul>
 * <li>融合（2026-10-19 用户定稿"无线智能编码终端也可经合成添加同类编码终端"）：
 * 无线智能编码终端可作为 {@code SmartTerminalFusionRecipe} 的"智能端"，与
 * {@code FusableEncodingTerminals} 里的编码终端合成吸收对方，融合清单存物品
 * CUSTOM_DATA（{@code FusableTerminals.TAG}，随物品走）；</li>
 * <li>切换：树屏"切换终端"按钮按 [内置原版编码终端 + 玩家携带的融合清单] 轮换，
 * 融合目标以本物品堆为宿主经 {@code MenuOpener} 代开。</li>
 * </ul>
 */
public final class WirelessSmartTerminals {

    /** 工具类只放静态成员，禁止实例化 */
    private WirelessSmartTerminals() {
    }

    /** 无线终端是否在场可用（ae2wtlib 不在则物品未注册，一切判别恒 false） */
    public static boolean enabled() {
        return net.neoforged.fml.ModList.get().isLoaded("ae2wtlib");
    }

    /** 该堆是否为无线智能样板编码终端（物品未注册时恒 false——绝不触碰未绑定 Holder） */
    public static boolean isWirelessSmartEncoding(ItemStack stack) {
        return enabled() && !stack.isEmpty()
                && stack.is(WirelessTerminalHooks.WIRELESS_SMART_PATTERN_ENCODING_TERMINAL);
    }
}

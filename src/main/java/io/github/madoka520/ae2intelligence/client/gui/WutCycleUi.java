package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.ui.ItemSlot;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * <b>无线通用终端切换按钮</b>（客户端）：逻辑与 ae2wtlib 新版终端界面里的切换按钮一致
 * ——点一下<b>打开终端选择小窗</b>（{@link WutSelectPanel}：列出这台无线通用终端装了的全部
 * 终端，点一台切过去），不再直接切下一台（2026-12-14 用户定稿"新版本的无线终端是可以点开
 * 一个小窗口自行选择的"）。图标按物品 id 字符串取（构造路径零 ae2wtlib 类引用，缺库安全）；
 * tooltip = 物品名 + 这台 WUT 装了的终端（✔ = 当前），对齐新版按钮报"当前终端"的提示语义
 * （2026-09-12 用户定稿：术语与文案跟 ae2wtlib 对齐，不自造"万能终端"）。
 * <p>
 * 服务端逻辑在 compat/WutCycling（逐行对应 ae2wtlib 新版的 SelectTerminalPacket）；
 * ae2wtlib 自带的那个包在服务端要求"当前菜单是 AE2 菜单"，本模组两个自研界面（合成树/
 * 样板管理总览）是空壳菜单——直接发它会被静默忽略（2026-09-12 用户实锤"没法切换成别的
 * 终端"），所以走自有载荷。
 */
public final class WutCycleUi {

    /** 工具类只放静态成员，禁止实例化 */
    private WutCycleUi() {
    }

    /**
     * 这台无线通用终端里的一台终端（选择小窗与按钮 tooltip 的数据）；
     * 零 ae2wtlib 类型——与库相关的组装收在 {@link Names}
     *
     * @param name    终端注册名（ae2wtlib WTDefinition.terminalName，C2S 载荷原样带回）
     * @param title   本地化终端名
     * @param icon    终端物品的图标堆
     * @param current 是否 WUT 的当前终端
     */
    public record Terminal(String name, Component title, ItemStack icon, boolean current) {
    }

    /** ae2wtlib 是否在场（按钮出现条件） */
    public static boolean present() {
        return net.neoforged.fml.ModList.get().isLoaded("ae2wtlib");
    }

    /** 这台 WUT 装了的终端（含当前，按 ae2wtlib 注册序）；槽位上不是 WUT / 缺库 = 空表。
     *  选择小窗与按钮 tooltip 共用同一份 */
    public static List<Terminal> installedTerminals(int wutSlot) {
        ItemStack wut = ItemStack.EMPTY;
        var player = Minecraft.getInstance().player;
        if (player != null && wutSlot >= 0 && wutSlot < player.getInventory().getContainerSize()) {
            wut = player.getInventory().getItem(wutSlot);
        }
        return present() ? Names.installedTerminals(wut) : List.of();
    }

    /**
     * 无线通用终端切换按钮（缺库返回 null 不入行）；左键/右键都是 onPress（ae2wtlib 新版
     * 按钮不分左右键，点一下开面板）
     *
     * @param terminals 这台 WUT 装了的终端（tooltip 用）
     * @param onPress   点击动作（宿主屏幕打开终端选择小窗）
     */
    @Nullable
    public static ItemSlot button(List<Terminal> terminals, Runnable onPress) {
        if (!present()) {
            return null;
        }
        var button = new ItemSlot(icon(), UiStyle.HUB);
        button.tooltip(tooltipLines(terminals));
        button.onLeftClick(onPress);
        button.mouseDown().subscribe((x, y, btn) -> {
            if (btn == 1) {
                onPress.run();
                return true;
            }
            return false;
        });
        return button;
    }

    /** tooltip 行（物品名 + 已装终端，✔ = 当前）——button() 自带，行内 ItemSlot 直接生效 */
    public static List<Component> tooltipLines(List<Terminal> terminals) {
        var lines = new ArrayList<Component>();
        lines.add(icon().getHoverName());
        for (Terminal terminal : terminals) {
            lines.add(Component.literal((terminal.current() ? "✔ " : "· ") + terminal.title().getString())
                    .withStyle(terminal.current() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY));
        }
        return lines;
    }

    /** 画布悬浮外层容器的 tooltip（悬浮位 ItemSlot 自带 tooltip 不显示，外包容器带同一份） */
    public static List<Component> floatingTooltip(List<Terminal> terminals) {
        return tooltipLines(terminals);
    }

    /** 无线通用终端物品的图标堆（按注册表字符串取，库不在场 = 空） */
    private static ItemStack icon() {
        var item = BuiltInRegistries.ITEM.get(
                ResourceLocation.parse("ae2wtlib:wireless_universal_terminal"));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    /** holder：ae2wtlib 类型（ItemWUT/WUTHandler/WTDefinition）只在库在场时类加载 */
    private static final class Names {

        /** 镜像 ae2wtlib 新版 TerminalSelectionButton.installedTerminals：这台 WUT 装了的全部
         *  终端，按注册序；当前终端按 ae2wtlib 同款规则取（CURRENT_TERMINAL，缺省取首个已装） */
        private static List<Terminal> installedTerminals(ItemStack wut) {
            if (wut.isEmpty() || !(wut.getItem() instanceof de.mari_023.ae2wtlib.api.terminal.ItemWUT)) {
                return List.of();
            }
            var current = de.mari_023.ae2wtlib.api.registration.WTDefinition.ofOrNull(wut);
            var out = new ArrayList<Terminal>();
            for (var terminal : de.mari_023.ae2wtlib.api.registration.WTDefinition.wirelessTerminalList) {
                if (de.mari_023.ae2wtlib.api.terminal.WUTHandler.hasTerminal(wut, terminal)) {
                    out.add(new Terminal(terminal.terminalName(), terminal.formattedName(),
                            new ItemStack(terminal.item()), terminal.equals(current)));
                }
            }
            return out;
        }
    }
}

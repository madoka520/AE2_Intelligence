package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.ui.ItemSlot;
import io.github.madoka520.ae2intelligence.compat.WutCycling;
import io.github.madoka520.ae2intelligence.network.records.CycleWutTerminal;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * <b>无线通用终端切换按钮</b>（客户端）：行为与<b>场上那版</b> ae2wtlib 自家终端界面里的切换
 * 按钮一致，按它的版本号分流（{@link WutCycling#hasTerminalSelection}）：
 * <ul>
 * <li><b>新版（≥19.5.0，带终端选择）</b>：点一下（左右键同）打开<b>终端选择小窗</b>
 * （{@link WutSelectPanel}：列出这台 WUT 装了的全部终端，点一台切过去）；tooltip = 物品名 +
 * 已装终端（✔ = 当前）。</li>
 * <li><b>旧版（&lt;19.5.0）</b>：左键 = 下一个、右键 = 上一个，直接循环切换（2026-12-14 用户
 * 定稿"兼容性考虑一下 对于以前版本的无线终端 就按之前的代码来吧 做个判断兜底"）；tooltip
 * 镜像旧版按钮的文案（"打开 下一终端名"/"单击右键打开 上一终端名"）。</li>
 * </ul>
 * 图标按物品 id 字符串取（构造路径零 ae2wtlib 类引用，缺库安全）；术语与文案跟 ae2wtlib
 * 对齐，不自造"万能终端"（2026-09-12 用户定稿）。
 * <p>
 * 服务端逻辑在 compat/WutCycling（新版逐行对应 SelectTerminalPacket、旧版逐行对应
 * CycleTerminalPacket）；ae2wtlib 自带的包在服务端要求"当前菜单是 AE2 菜单"，本模组两个
 * 自研界面（合成树/样板管理总览）是空壳菜单——直接发它会被静默忽略（2026-09-12 用户实锤
 * "没法切换成别的终端"），所以走自有载荷。
 */
public final class WutCycleUi {

    /** 工具类只放静态成员，禁止实例化 */
    private WutCycleUi() {
    }

    /**
     * 这台无线通用终端里的一台终端（选择小窗与新版按钮 tooltip 的数据）；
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
        return net.minecraftforge.fml.ModList.get().isLoaded("ae2wtlib");
    }

    /** 这台 WUT 装了的终端（含当前，按 ae2wtlib 注册序）；槽位上不是 WUT / 缺库 = 空表。
     *  选择小窗与新版按钮 tooltip 共用同一份 */
    public static List<Terminal> installedTerminals(int wutSlot) {
        ItemStack wut = ItemStack.EMPTY;
        var player = Minecraft.getInstance().player;
        if (player != null && wutSlot >= 0 && wutSlot < player.getInventory().getContainerSize()) {
            wut = player.getInventory().getItem(wutSlot);
        }
        return present() ? Names.installedTerminals(wut) : List.of();
    }

    /**
     * 无线通用终端切换按钮（缺库返回 null 不入行）。行为按 ae2wtlib 版本分流（见类注释）：
     * 新版左右键都是 openSelection（打开终端选择小窗，不分左右键）；旧版左键 = 下一个、
     * 右键 = 上一个。
     *
     * @param wutSlot       打开本界面的那台无线通用终端在背包里的槽位（-1 = 无；tooltip 与
     *                      小窗据此取<b>同一台</b>，对齐 ae2wtlib 用菜单宿主堆算）
     * @param manager       发自样板管理总览 = true、合成树 = false（旧版循环载荷据此取对应
     *                      会话记下的那台 WUT）
     * @param openSelection 新版路径的点击动作（宿主屏幕打开终端选择小窗；参数 = 这台 WUT
     *                      已装的终端，含当前）
     */
    @Nullable
    public static ItemSlot button(int wutSlot, boolean manager, Consumer<List<Terminal>> openSelection) {
        if (!present()) {
            return null;
        }
        var button = new ItemSlot(icon(), UiStyle.hub());
        if (WutCycling.hasTerminalSelection()) {
            var terminals = installedTerminals(wutSlot);
            button.tooltip(tooltipLines(terminals));
            button.onLeftClick(() -> openSelection.accept(terminals));
            button.mouseDown().subscribe((x, y, btn) -> {
                if (btn == 1) {
                    openSelection.accept(terminals);
                    return true;
                }
                return false;
            });
        } else {
            button.tooltip(Names.cycleTooltip(wutSlot));
            button.onLeftClick(() -> PacketDistributor.sendToServer(new CycleWutTerminal(false, manager)));
            button.mouseDown().subscribe((x, y, btn) -> {
                if (btn == 1) {
                    PacketDistributor.sendToServer(new CycleWutTerminal(true, manager));
                    return true;
                }
                return false;
            });
        }
        return button;
    }

    /** 画布悬浮外层容器的 tooltip（悬浮位 ItemSlot 自带 tooltip 不显示，外包容器带同一份）——
     *  与 button() 自带的那份同一算法，按 ae2wtlib 版本分流 */
    public static List<Component> floatingTooltip(int wutSlot) {
        return WutCycling.hasTerminalSelection()
                ? tooltipLines(installedTerminals(wutSlot))
                : Names.cycleTooltip(wutSlot);
    }

    /** 新版按钮 tooltip 行：物品名 + 已装终端（✔ = 当前） */
    private static List<Component> tooltipLines(List<Terminal> terminals) {
        var lines = new ArrayList<Component>();
        lines.add(icon().getHoverName());
        for (Terminal terminal : terminals) {
            lines.add(Component.literal((terminal.current() ? "✔ " : "· ") + terminal.title().getString())
                    .withStyle(terminal.current() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY));
        }
        return lines;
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

        /** 镜像<b>旧版</b> ae2wtlib 的循环切换按钮：下一/上一个取自<b>打开本界面的那台</b> WUT
         *  （它取菜单宿主堆，这里取开屏载荷下发的槽位上的堆）；槽位上已不是 WUT = 占位名
         *  （此时服务端同样不动，提示与行为一致） */
        private static List<Component> cycleTooltip(int wutSlot) {
            Component next = fallbackName(), prev = fallbackName();
            var player = Minecraft.getInstance().player;
            ItemStack wut = ItemStack.EMPTY;
            if (player != null && wutSlot >= 0 && wutSlot < player.getInventory().getContainerSize()) {
                wut = player.getInventory().getItem(wutSlot);
            }
            if (!wut.isEmpty() && wut.getItem() instanceof de.mari_023.ae2wtlib.api.terminal.ItemWUT) {
                next = de.mari_023.ae2wtlib.api.terminal.WUTHandler
                        .nextTerminal(wut, false).formattedName();
                prev = de.mari_023.ae2wtlib.api.terminal.WUTHandler
                        .nextTerminal(wut, true).formattedName();
            }
            return List.of(
                    icon().getHoverName(),
                    Component.translatable("gui.ae2wtlib.cycle_terminal.desc", next),
                    Component.translatable("gui.ae2wtlib.cycle_terminal.desc1", prev));
        }

        private static Component fallbackName() {
            return Component.literal("…");   // 异常态（槽位上找不到无线通用终端）的占位名
        }
    }
}

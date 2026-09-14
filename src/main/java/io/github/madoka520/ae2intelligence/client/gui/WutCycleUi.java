package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.ui.ItemSlot;
import io.github.madoka520.ae2intelligence.network.records.CycleWutTerminal;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * <b>无线通用终端切换按钮</b>（客户端）：ae2wtlib 自家终端界面里的循环切换在
 * 本模组的两个自研界面（合成树/样板管理总览）里不可用——它们是空壳菜单，
 * {@code CycleTerminalPacket} 的服务端定位要求 AE2 菜单宿主。本按钮发自有
 * {@link CycleWutTerminal} 载荷（服务端扫背包定位无线通用终端切换+打开，
 * 见 compat/WutCycling）。图标按物品 id 字符串取（构造路径零 ae2wtlib 类引用，
 * 缺库安全）；tooltip 镜像 ae2wtlib 切换按钮的文案（标题=物品名"无线通用终端"，
 * "打开 下一终端名"/"单击右键打开 上一终端名"——经 {@link Names} holder 计算，
 * 2026-09-12 用户定稿：术语与文案跟 ae2wtlib 对齐，不自造"万能终端"）。
 */
public final class WutCycleUi {

    /** 工具类只放静态成员，禁止实例化 */
    private WutCycleUi() {
    }

    /** ae2wtlib 是否在场（按钮出现条件） */
    public static boolean present() {
        return net.neoforged.fml.ModList.get().isLoaded("ae2wtlib");
    }

    /** 无线通用终端切换按钮（缺库返回 null 不入行）；左键=下一个，右键=上一个 */
    @Nullable
    public static ItemSlot button() {
        if (!present()) {
            return null;
        }
        var item = BuiltInRegistries.ITEM.get(
                ResourceLocation.parse("ae2wtlib:wireless_universal_terminal"));
        ItemStack icon = item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
        var button = new ItemSlot(icon, UiStyle.HUB);
        button.tooltip(tooltipLines(icon));
        button.onLeftClick(() -> PacketDistributor.sendToServer(new CycleWutTerminal(false)));
        button.mouseDown().subscribe((x, y, btn) -> {
            if (btn == 1) {
                PacketDistributor.sendToServer(new CycleWutTerminal(true));
                return true;
            }
            return false;
        });
        return button;
    }

    /** tooltip 行（镜像 ae2wtlib 切换按钮文案）——button() 自带，行内 ItemSlot 直接生效 */
    public static List<Component> tooltipLines(ItemStack wutIcon) {
        return Names.tooltip(wutIcon);
    }

    /** 画布悬浮外层容器的 tooltip（悬浮位 ItemSlot 自带 tooltip 不显示，外包容器带同一份） */
    public static List<Component> floatingTooltip() {
        ItemStack icon = ItemStack.EMPTY;
        if (present()) {
            var item = BuiltInRegistries.ITEM.get(
                    ResourceLocation.parse("ae2wtlib:wireless_universal_terminal"));
            icon = item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
        }
        return Names.tooltip(icon);
    }

    /** holder：ae2wtlib 类型（ItemWUT/WUTHandler/WTDefinition）只在库在场时类加载 */
    private static final class Names {

        private static List<Component> tooltip(ItemStack wutIcon) {
            Component next = fallbackName(), prev = fallbackName();
            var player = Minecraft.getInstance().player;
            if (player != null) {
                var inv = player.getInventory();
                ItemStack wut = null;
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    ItemStack stack = inv.getItem(i);
                    if (stack.getItem() instanceof de.mari_023.ae2wtlib.api.terminal.ItemWUT) {
                        if (wut == null) {
                            wut = stack;   // 回退：第一台
                        }
                        // 优先"当前终端是本模组"的那台——按钮只在经它打开的会话出现，
                        // 背包多台 WUT 时第一台可能是别人家的（与服务端 cycle 同口径）
                        var current = stack.get(
                                de.mari_023.ae2wtlib.api.AE2wtlibComponents.CURRENT_TERMINAL);
                        if (current != null && ("smart_pattern_encoding".equals(current.terminalName())
                                || "smart_pattern_access".equals(current.terminalName()))) {
                            wut = stack;
                            break;
                        }
                    }
                }
                if (wut != null) {
                    next = de.mari_023.ae2wtlib.api.terminal.WUTHandler
                            .nextTerminal(wut, false).formattedName();
                    prev = de.mari_023.ae2wtlib.api.terminal.WUTHandler
                            .nextTerminal(wut, true).formattedName();
                }
            }
            return List.of(
                    wutIcon.getHoverName(),
                    Component.translatable("gui.ae2wtlib.cycle_terminal.desc", next),
                    Component.translatable("gui.ae2wtlib.cycle_terminal.desc1", prev));
        }

        private static Component fallbackName() {
            return Component.literal("…");   // 异常态（本地找不到无线通用终端）的占位名
        }
    }
}

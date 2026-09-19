package io.github.madoka520.ae2intelligence.compat;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/**
 * <b>无线通用终端（WUT）切换</b>的服务端处理：本模组两个自研界面（合成树/样板管理总览）
 * 是空壳菜单，ae2wtlib 自带的 {@code CycleTerminalPacket} 在服务端要求"当前菜单是
 * AE2 菜单且宿主为 WUT 物品"——在自研界面里发它会被静默忽略（2026-09-12 用户实锤
 * "没法切换成别的终端"）。本类走自己的链路：扫描背包定位无线通用终端 →
 * {@code WUTHandler.cycle} 切到下一个已注册终端（含客户端物品同步）→
 * {@code WUTHandler.open} 经注册分派打开新终端（对我们自己的终端即各自的 open()）。
 * <p>
 * 另有 {@link #ensureInstalled}：ae2wtlib 的循环/热键只遍历<b>已装进 WUT</b> 的终端
 * （物品组件），仅注册不装配会被循环跳过——"切得出去切不回来"的根因；经 WUT 分派
 * 打开本模组终端时自动补装组件（等价于合成 ae2wtlib:upgrade 升级配方）。
 * <p>
 * ae2wtlib 类型引用全部收在 {@link Impl}（holder 隔离——缺库时不类加载）；
 * 载荷无条件注册，缺库时本入口静默返回。
 */
public final class WutCycling {

    /** 工具类只放静态成员，禁止实例化 */
    private WutCycling() {
    }

    /** C2S 入口（缺库/背包无无线通用终端时提示后返回；backward = 右键反向） */
    public static void handle(ServerPlayer player, boolean backward) {
        if (player == null || !ModList.get().isLoaded("ae2wtlib")) {
            return;
        }
        Impl.cycle(player, backward);
    }

    /** 确保无线通用终端装有本模组的终端（缺组件就补上，幂等；见类注释） */
    public static void ensureInstalled(ServerPlayer player, ItemStack wutStack, String terminalName) {
        if (player == null || !ModList.get().isLoaded("ae2wtlib")) {
            return;
        }
        Impl.ensureInstalled(player, wutStack, terminalName);
    }

    /** holder：只在 ae2wtlib 在场时类加载（引用其 API 类型） */
    private static final class Impl {

        private static void cycle(ServerPlayer player, boolean backward) {
            var inv = player.getInventory();
            // 定位要切的 WUT：优先"当前终端是本模组两台之一"的那台——切换按钮只在经
            // WUT 打开的本模组界面里出现，那台 WUT 的当前终端必然是本模组的；直接取
            // 背包第一台会切错（玩家包里有多台 WUT 时实锤：切到别人家的终端上，
            // 2026-09-12"可以切换到没合成过的终端"的根因）。找不到再回退第一台
            ItemStack wut = null;
            int wutSlot = -1;
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (stack.getItem() instanceof de.mari_023.ae2wtlib.api.terminal.ItemWUT) {
                    if (wut == null) {
                        wut = stack;
                        wutSlot = i;
                    }
                    var current = stack.get(
                            de.mari_023.ae2wtlib.api.AE2wtlibComponents.CURRENT_TERMINAL);
                    if (current != null && isOurs(current.terminalName())) {
                        wut = stack;
                        wutSlot = i;
                        break;
                    }
                }
            }
            if (wut == null) {
                player.sendSystemMessage(Component.translatable("message.ae2intelligence.wut.missing")
                        .withStyle(ChatFormatting.GRAY));
                return;
            }
            var locator = appeng.menu.locator.MenuLocators.forInventorySlot(wutSlot);
            de.mari_023.ae2wtlib.api.terminal.WUTHandler.cycle(player, locator, wut, backward);
            de.mari_023.ae2wtlib.api.terminal.WUTHandler.open(player, locator, false);
        }

        /** 终端名是否属于本模组的两台无线智能终端 */
        private static boolean isOurs(String terminalName) {
            return "smart_pattern_encoding".equals(terminalName)
                    || "smart_pattern_access".equals(terminalName);
        }

        /** 缺组件则装配（幂等）：装上后循环切换/热键都能到达本模组的终端 */
        private static void ensureInstalled(ServerPlayer player, ItemStack wutStack, String terminalName) {
            var definition = de.mari_023.ae2wtlib.api.registration.WTDefinition.of(terminalName);
            if (definition == null
                    || de.mari_023.ae2wtlib.api.terminal.WUTHandler.hasTerminal(wutStack, definition)) {
                return;
            }
            wutStack.set(definition.componentType(), com.mojang.datafixers.util.Unit.INSTANCE);
            player.sendSystemMessage(Component.translatable("message.ae2intelligence.wut.installed",
                            definition.formattedName())
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}

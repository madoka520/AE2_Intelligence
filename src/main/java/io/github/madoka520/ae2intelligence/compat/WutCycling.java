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
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (stack.getItem() instanceof de.mari_023.ae2wtlib.api.terminal.ItemWUT) {
                    var locator = appeng.menu.locator.MenuLocators.forInventorySlot(i);
                    de.mari_023.ae2wtlib.api.terminal.WUTHandler.cycle(player, locator, stack, backward);
                    de.mari_023.ae2wtlib.api.terminal.WUTHandler.open(player, locator, false);
                    return;
                }
            }
            player.sendSystemMessage(Component.literal("[终端] 背包里没有无线通用终端，无法切换")
                    .withStyle(ChatFormatting.GRAY));
        }

        /** 缺组件则装配（幂等）：装上后循环切换/热键都能到达本模组的终端 */
        private static void ensureInstalled(ServerPlayer player, ItemStack wutStack, String terminalName) {
            var definition = de.mari_023.ae2wtlib.api.registration.WTDefinition.of(terminalName);
            if (definition == null
                    || de.mari_023.ae2wtlib.api.terminal.WUTHandler.hasTerminal(wutStack, definition)) {
                return;
            }
            wutStack.set(definition.componentType(), com.mojang.datafixers.util.Unit.INSTANCE);
            player.sendSystemMessage(Component.literal("[终端] 已把 " + definition.formattedName()
                            + " 集成进无线通用终端（此后可循环切换回来）")
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}

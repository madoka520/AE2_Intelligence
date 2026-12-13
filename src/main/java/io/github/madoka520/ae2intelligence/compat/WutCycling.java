package io.github.madoka520.ae2intelligence.compat;

import appeng.menu.locator.ItemMenuHostLocator;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;

/**
 * <b>无线通用终端（WUT）切换</b>的服务端处理：<b>与 ae2wtlib 自家终端的切换按钮同一套逻辑</b>
 * （{@code CycleTerminalPacket.processPacketData}，逐行对应）——定位器定位到<b>打开当前界面
 * 的那台</b>无线通用终端 → {@code WUTHandler.cycle} 切到下一个/上一个已注册终端（含客户端
 * 物品同步）→ {@code WUTHandler.open} 以<b>从子界面返回</b>的方式重新打开。
 * <p>
 * 定位器的来源是唯一的不同：ae2wtlib 从当前菜单取（{@code AEBaseMenu.getLocator()}），本模组
 * 两个自研界面（合成树/样板管理总览）没有服务端菜单，定位器由无线会话在打开时记下
 * （{@link WirelessTerminalSessions}），处理器按发起切换的那一侧会话取回——语义相同：
 * 永远是打开当前界面的那台，不扫背包、不猜。
 * <p>
 * 历史版本（2026-09-12～2026-12-13）是自有链路：扫背包定位 WUT（优先"当前终端是本模组
 * 两台之一"的那台）+ 全新打开（returningFromSubmenu=false）。2026-12-14 用户要求"改成和
 * 别的无线终端的那个按钮一样"后对齐，三处行为差异随之消失：①包里多台 WUT 都指向本模组
 * 终端时，扫背包会切到排在前面的另一台；②切过去的终端原先当"全新打开"（搜索框清空、
 * 按配置清空 EMI/JEI 搜索栏），ae2wtlib 的切换带 returningFromSubmenu=true——新终端
 * 恢复上次搜索词、不动外部搜索栏（AE2 MEStorageScreen 的 isReturnedFromSubScreen 分支）；
 * ③原先找不到 WUT 会发聊天提示，ae2wtlib 在定位到的不是 WUT 时静默不动。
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

    /**
     * C2S 入口（逐行对应 ae2wtlib {@code CycleTerminalPacket.processPacketData}）。
     * 缺库 / 没有定位器（非经 WUT 打开的会话、伪造载荷）时静默返回——与 ae2wtlib 在当前
     * 菜单的宿主不是 WUT 时静默忽略同行为。
     *
     * @param wutLocator 打开当前界面的那台无线通用终端的定位器（无线会话打开时记下）
     * @param backward   true = 反向（上一个；按钮右键）
     */
    public static void handle(ServerPlayer player, @Nullable ItemMenuHostLocator wutLocator, boolean backward) {
        if (player == null || wutLocator == null || !ModList.get().isLoaded("ae2wtlib")) {
            return;
        }
        Impl.cycle(player, wutLocator, backward);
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

        /** ae2wtlib CycleTerminalPacket.processPacketData 的原样逻辑：定位器 → 堆 → 是 WUT 才切 */
        private static void cycle(ServerPlayer player, ItemMenuHostLocator locator, boolean backward) {
            ItemStack item = locator.locateItem(player);
            if (item.getItem() instanceof de.mari_023.ae2wtlib.api.terminal.ItemWUT) {
                de.mari_023.ae2wtlib.api.terminal.WUTHandler.cycle(player, locator, item, backward);
                // true = 从子界面返回：新终端恢复上次搜索词、不清外部搜索栏（ae2wtlib 传的就是 true）
                de.mari_023.ae2wtlib.api.terminal.WUTHandler.open(player, locator, true);
            }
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

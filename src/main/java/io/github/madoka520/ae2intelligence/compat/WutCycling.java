package io.github.madoka520.ae2intelligence.compat;

import appeng.menu.locator.ItemMenuHostLocator;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;

/**
 * <b>无线通用终端（WUT）切换终端</b>的服务端处理：<b>与 ae2wtlib 新版（≥19.5.1）的终端选择
 * 按钮同一套逻辑</b>（{@code SelectTerminalPacket.processPacketData}，逐行对应）——定位器定位
 * 到<b>打开当前界面的那台</b>无线通用终端 → 那台 WUT 装了所选终端才切
 * （{@code WUTHandler.setCurrentTerminal} → {@code WUTHandler.open(…, true)}；true = 从子界面
 * 返回：新终端恢复上次搜索词、不动 EMI/JEI 搜索栏）。新版按钮本身只是"点开面板、点一台"，
 * 循环切换（CycleTerminalPacket）在它那边只剩热键与旧版在用。
 * <p>
 * 定位器的来源是唯一的不同：ae2wtlib 从当前菜单取（{@code AEBaseMenu.getLocator()}），本模组
 * 两个自研界面（合成树/样板管理总览）没有服务端菜单，定位器由无线会话在打开时记下
 * （{@link WirelessTerminalSessions}），处理器按发起切换的那一侧会话取回——语义相同：
 * 永远是打开当前界面的那台，不扫背包、不猜。
 * <p>
 * 历史：2026-09-12～2026-12-13 是自有"循环切换"链路（扫背包定位 WUT + 全新打开）。
 * 2026-12-14 用户要求"切换按钮的逻辑改成和别的无线终端的那个按钮一样"，先对着 dev 钉的
 * 旧版 ae2wtlib 19.2.6 对齐成"直接切下一台"，随即被纠正"新版本的无线终端是可以点开一个小
 * 窗口自行选择的"——她真实环境里的新版按钮早已是"点开面板选终端"。教训：对齐第三方行为前
 * 先确认用户实际运行的是<b>哪个版本</b>，dev 钉的旧版不等于她眼前的那个。
 * <p>
 * 另有 {@link #ensureInstalled}：ae2wtlib 的选择面板/热键只列<b>已装进 WUT</b> 的终端
 * （物品组件），仅注册不装配会被跳过——"切得出去切不回来"的根因；经 WUT 分派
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
     * C2S 入口（逐行对应 ae2wtlib 新版 {@code SelectTerminalPacket.processPacketData}）。
     * 缺库 / 没有定位器（非经 WUT 打开的会话、伪造载荷）时静默返回——与 ae2wtlib 在当前
     * 菜单的宿主不是 WUT 时静默忽略同行为。
     *
     * @param wutLocator  打开当前界面的那台无线通用终端的定位器（无线会话打开时记下）
     * @param terminalName 所选终端的注册名（{@code WTDefinition.terminalName}）
     */
    public static void select(ServerPlayer player, @Nullable ItemMenuHostLocator wutLocator, String terminalName) {
        if (player == null || wutLocator == null || !ModList.get().isLoaded("ae2wtlib")) {
            return;
        }
        Impl.select(player, wutLocator, terminalName);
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

        /** ae2wtlib 新版 SelectTerminalPacket.processPacketData 的原样逻辑：定位器 → 堆 →
         *  是 WUT 且装了所选终端才切（未知终端名多一道 exists 守卫——ae2wtlib 靠解码直接抛） */
        private static void select(ServerPlayer player, ItemMenuHostLocator locator, String terminalName) {
            ItemStack item = locator.locateItem(player);
            if (item.getItem() instanceof de.mari_023.ae2wtlib.api.terminal.ItemWUT
                    && de.mari_023.ae2wtlib.api.registration.WTDefinition.exists(terminalName)) {
                var terminal = de.mari_023.ae2wtlib.api.registration.WTDefinition.of(terminalName);
                if (de.mari_023.ae2wtlib.api.terminal.WUTHandler.hasTerminal(item, terminal)) {
                    de.mari_023.ae2wtlib.api.terminal.WUTHandler.setCurrentTerminal(player, locator, item, terminal);
                    // true = 从子界面返回：新终端恢复上次搜索词、不清外部搜索栏（ae2wtlib 传的就是 true）
                    de.mari_023.ae2wtlib.api.terminal.WUTHandler.open(player, locator, true);
                }
            }
        }

        /** 缺组件则装配（幂等）：装上后选择面板/热键都能到达本模组的终端 */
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

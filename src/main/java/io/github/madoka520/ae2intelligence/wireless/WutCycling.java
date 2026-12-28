package io.github.madoka520.ae2intelligence.wireless;

import appeng.menu.locator.ItemMenuHostLocator;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;

/**
 * 无线通用终端（WUT）切换终端的服务端处理：与 ae2wtlib 自家切换按钮同一套逻辑，
 * 按它的版本分流：
 * ① 新版（≥19.5.0）走 {@link #select}——终端选择小窗里选一台，逐行对应
 * {@code SelectTerminalPacket.processPacketData}：定位器 → 打开当前界面的那台 WUT →
 * 装了所选终端才切（WUTHandler.setCurrentTerminal → WUTHandler.open(…, true)；
 * true = 从子界面返回：新终端恢复上次搜索词、不动 EMI/JEI 搜索栏）；
 * ② 旧版（&lt;19.5.0）走 {@link #cycle}——左键下一个 / 右键上一个，逐行对应旧版的
 * {@code CycleTerminalPacket.processPacketData}（WUTHandler.cycle → open）。
 * 分界版本的依据（1.21.1 线各版本 jar 实测，javap + 类清单对比）：AE2wtlibAPI.selectTerminal
 * 与 SelectTerminalPacket 自 19.5.0 起才有（19.4.1 没有）。两条路径调用的 API
 * （WUTHandler.cycle/nextTerminal/open/hasTerminal/setCurrentTerminal、WTDefinition.*）与
 * 循环按钮的两条语言键在 19.2.6～19.6.1 全部存在——判断失误也不会 NoSuchMethodError，
 * 只是行为与那一版自家按钮不同。
 * 定位器的来源是唯一的不同：ae2wtlib 从当前菜单取（AEBaseMenu.getLocator()），本模组
 * 两个自研界面（合成树/样板管理总览）没有服务端菜单，定位器由无线会话在打开时记下
 * （{@link WirelessTerminalSessions}），处理器按发起切换的那一侧会话取回——语义相同：
 * 永远是打开当前界面的那台，不扫背包、不猜。
 * 另有 {@link #ensureInstalled}：ae2wtlib 的选择面板/循环/热键只列已装进 WUT 的终端
 * （物品组件），仅注册不装配会被跳过——"切得出去切不回来"的根因；经 WUT 分派
 * 打开本模组终端时自动补装组件（等价于合成 ae2wtlib:upgrade 升级配方）。
 * ae2wtlib 类型引用全部收在 {@link Impl}（holder 隔离——缺库时不类加载）；
 * 载荷无条件注册，缺库时两个入口静默返回。
 */
public final class WutCycling {

    /** 终端选择的起始版本：ae2wtlib 从这一版起自家切换按钮是"点开面板选终端"（之前是直接切换） */
    private static final int SELECTION_MAJOR = 19;
    private static final int SELECTION_MINOR = 5;

    /** 工具类只放静态成员，禁止实例化 */
    private WutCycling() {
    }

    /**
     * 场上的 ae2wtlib 是否带终端选择（≥19.5.0）——客户端切换按钮据此分流：true = 点开选择
     * 小窗，false = 旧版的直接循环切换（左键下一个 / 右键上一个）。两条路径的 API 新旧版本
     * 都在，判断只决定"照哪一版自家按钮的样子"。缺库 / 读不到版本号 = true（兜底按新版：
     * 开发期版本号可能是没展开的占位符，而开发期跑的一定是新代码）。
     */
    public static boolean hasTerminalSelection() {
        return ModList.get().getModContainerById("ae2wtlib")
                .map(container -> container.getModInfo().getVersion())
                .map(version -> atLeast(version.getMajorVersion(), version.getMinorVersion()))
                .orElse(true);
    }

    /**
     * 版本号是否不低于终端选择的起始版本。主版本号为 0 = 版本号解析不出数字段
     * （Maven ArtifactVersion 对解析不了的段回 0）——按新版处理，见 {@link #hasTerminalSelection}。
     */
    static boolean atLeast(int major, int minor) {
        return major == 0 || major > SELECTION_MAJOR
                || (major == SELECTION_MAJOR && minor >= SELECTION_MINOR);
    }

    /**
     * C2S 入口·新版路径（逐行对应 ae2wtlib 新版 {@code SelectTerminalPacket.processPacketData}）。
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

    /**
     * C2S 入口·旧版路径（逐行对应 ae2wtlib 旧版 {@code CycleTerminalPacket.processPacketData}）。
     * 守卫同 {@link #select}。
     *
     * @param wutLocator 打开当前界面的那台无线通用终端的定位器（无线会话打开时记下）
     * @param backward   true = 反向（上一个；按钮右键）
     */
    public static void cycle(ServerPlayer player, @Nullable ItemMenuHostLocator wutLocator, boolean backward) {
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

        /** ae2wtlib 旧版 CycleTerminalPacket.processPacketData 的原样逻辑：定位器 → 堆 → 是 WUT 才切 */
        private static void cycle(ServerPlayer player, ItemMenuHostLocator locator, boolean backward) {
            ItemStack item = locator.locateItem(player);
            if (item.getItem() instanceof de.mari_023.ae2wtlib.api.terminal.ItemWUT) {
                de.mari_023.ae2wtlib.api.terminal.WUTHandler.cycle(player, locator, item, backward);
                // true = 从子界面返回：新终端恢复上次搜索词、不清外部搜索栏（ae2wtlib 传的就是 true）
                de.mari_023.ae2wtlib.api.terminal.WUTHandler.open(player, locator, true);
            }
        }

        /** 缺组件则装配（幂等）：装上后选择面板/循环/热键都能到达本模组的终端 */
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

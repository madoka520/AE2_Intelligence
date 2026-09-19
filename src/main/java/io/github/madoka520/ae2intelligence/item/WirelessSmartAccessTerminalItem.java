package io.github.madoka520.ae2intelligence.item;

import appeng.api.networking.IGrid;
import appeng.helpers.WirelessTerminalMenuHost;
import appeng.menu.locator.ItemMenuHostLocator;
import de.mari_023.ae2wtlib.api.terminal.ItemWT;
import io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;

/**
 * 无线智能样板管理终端（AE2WirelessTerminalLibrary 联动物品）：手持右键（或经万能终端/
 * 热键分派）打开<b>链接网络上</b>智能样板管理终端的样板总览——充当那台部件的无线遥控。
 * <p>
 * 继承 {@link ItemWT} 获得 AE2 无线终端全家桶：对接/断开无线访问点（潜行右键，链接存
 * WIRELESS_LINK_TARGET 组件）、能量条、升级卡（含量子桥卡跨维度）。<b>本终端不走 AE2 菜单
 * 路径</b>——{@link #open} 直接复刻部件右键的推送（部件按玩家视角合并本物品携带的融合
 * 清单下发，见 {@code PartSmartPatternAccessTerminal#switchableTerminalsFor}），
 * {@link #getMenuType}/{@link #getMenuHost} 恒空（菜单工厂永不触达）。
 * <p>
 * 本物品也可参与{@link io.github.madoka520.ae2intelligence.crafting.SmartTerminalFusionRecipe
 * 终端融合}：融合清单存在物品 CUSTOM_DATA 里，随身生效（在背包里就以玩家视角并入切换
 * 目标清单，无需放置）。使用前提：已对接无线访问点，且该网络里<b>存在至少一台</b>
 * 智能样板管理终端部件（总览的轮询/取出/编辑/切换都以那台部件为锚点）。
 */
public class WirelessSmartAccessTerminalItem extends ItemWT {

    /**
     * 本终端的配置管理器：镜像 ae2wtlib 自家 WAT 注册 AE2 样板管理菜单每 tick 查询的
     * 设置（TERMINAL_SHOW_PATTERN_PROVIDERS）——本终端没有该菜单，注册纯为防御：
     * 任何残留的 AE2 菜单以本物品为宿主查询设置时不致抛 UnsupportedSettingException。
     */
    @Override
    public appeng.api.util.IConfigManager getConfigManager(
            java.util.function.Supplier<net.minecraft.world.item.ItemStack> stack) {
        return de.mari_023.ae2wtlib.api.terminal.AE2wtlibConfigManager.builder(stack)
                .registerSetting(appeng.api.config.Settings.TERMINAL_SHOW_PATTERN_PROVIDERS,
                        appeng.api.config.ShowPatternProviders.VISIBLE)
                .build();
    }

    /** 构造：继承 ae2wtlib ItemWT 默认属性（界面/注册差异在类与 open() 覆写） */
    public WirelessSmartAccessTerminalItem() {
        super();
    }

    /** 本终端无 AE2 菜单（界面是自研载荷屏）；AE2 菜单打开路径永不可达 */
    @Nullable
    @Override
    public MenuType<?> getMenuType(ItemMenuHostLocator locator, Player player) {
        return null;
    }

    /** 打开：链接网络上的第一台智能样板管理终端 → 复刻其右键推送（开总览；其开屏
     *  清单已按玩家视角合并本物品携带的融合终端） */
    @Override
    public boolean open(Player player, ItemMenuHostLocator locator, boolean returningFromSubmenu) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return true;   // 客户端侧由原版 use() 的 sidedSuccess 兜住
        }
        // 先关掉玩家当前开着的容器菜单：本终端界面是自研载荷屏不走 openMenu——
        // 不关的话前一个 AE2 菜单会成为"僵尸"继续在服务端 tick（循环切换路过本终端时
        // 必然出现），它每 tick 向宿主查询终端设置，而此刻 WUT"当前终端"已切到本终端、
        // 由本物品提供配置管理器——查不到设置就崩服务端线程（ExtendedAE 无线样板管理
        // 终端崩溃案的真正根因，2026-09-12 用户对照实验实锤"不装智能终端就不崩"）。
        // 用 doCloseContainer 无声关（不发客户端关闭包）：关闭包会走 setScreen(null)
        // →grabMouse 把光标拉回窗口中心（WUT 循环切进本终端时鼠标瞬移的根因），
        // 随后的开屏载荷直接顶替旧屏即可
        serverPlayer.doCloseContainer();
        ItemStack stack = locator.locateItem(player);
        var errors = new java.util.ArrayList<Component>();
        IGrid grid = this.getLinkedGrid(stack, serverPlayer.level(), errors::add);
        if (grid == null) {
            errors.forEach(serverPlayer::sendSystemMessage);
            return false;
        }
        // 链接网络上的第一台智能样板管理终端部件（总览以它为锚点）。
        // viaWut：定位器指向的是万能终端 = 本次由 WUT 分派打开（界面才显示 WUT 切换按钮）
        for (Class<?> machineClass : grid.getMachineClasses()) {
            if (!PartSmartPatternAccessTerminal.class.isAssignableFrom(machineClass)) {
                continue;
            }
            for (var machine : grid.getMachines(machineClass)) {
                if (machine instanceof PartSmartPatternAccessTerminal part) {
                    boolean viaWut = stack.getItem() instanceof de.mari_023.ae2wtlib.api.terminal.ItemWUT;
                    if (viaWut) {
                        // 同编码侧：经 WUT 打开时确保本终端已装进 WUT（否则循环切换跳过我们）
                        io.github.madoka520.ae2intelligence.compat.WutCycling.ensureInstalled(
                                serverPlayer, stack, "smart_pattern_access");
                    }
                    part.openManager(serverPlayer, viaWut);
                    return true;
                }
            }
        }
        serverPlayer.sendSystemMessage(Component.translatable(
                        "message.ae2intelligence.wireless.no_manager_terminal")
                .withStyle(ChatFormatting.RED));
        return false;
    }

    /** AE2 菜单宿主工厂——本终端无菜单，防御性恒空（打开路径已被 {@link #open} 接管） */
    @Nullable
    @Override
    public WirelessTerminalMenuHost<?> getMenuHost(Player player, ItemMenuHostLocator locator,
            @Nullable BlockHitResult hitResult) {
        return null;
    }
}

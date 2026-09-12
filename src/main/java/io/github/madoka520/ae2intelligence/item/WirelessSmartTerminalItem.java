package io.github.madoka520.ae2intelligence.item;

import appeng.api.networking.IGrid;
import appeng.helpers.WirelessTerminalMenuHost;
import appeng.menu.locator.ItemMenuHostLocator;
import de.mari_023.ae2wtlib.api.terminal.ItemWT;
import io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;

/**
 * 无线智能样板编码终端（AE2WirelessTerminalLibrary 联动物品）：手持右键（或经万能终端/
 * 热键分派）打开<b>链接网络上</b>智能样板编码终端的合成树界面——充当那台部件的无线遥控。
 * <p>
 * 继承 {@link ItemWT} 获得 AE2 无线终端全家桶：对接/断开无线访问点（潜行右键，链接存
 * WIRELESS_LINK_TARGET 组件）、能量条、升级卡（含量子桥卡跨维度）。<b>本终端不走 AE2 菜单
 * 路径</b>——{@link #open} 直接复刻部件右键的三连推送（开屏 + 存储清单 + 树数据），
 * {@link #getMenuType}/{@link #getMenuHost} 恒空（菜单工厂永不触达；万能终端分派经
 * {@code item::tryOpen}，同样落进本 {@link #open}）。
 * <p>
 * 使用前提：已对接无线访问点，且该网络里<b>存在至少一台</b>智能样板编码终端部件
 * （树解析的收割暂存/部件状态都以那台部件为锚点）。
 */
public class WirelessSmartTerminalItem extends ItemWT {

    public WirelessSmartTerminalItem() {
        super();
    }

    /** 本终端无 AE2 菜单（界面是自研载荷屏）；AE2 菜单打开路径永不可达 */
    @Nullable
    @Override
    public MenuType<?> getMenuType(ItemMenuHostLocator locator, Player player) {
        return null;
    }

    /** 打开：链接网络上的第一台智能样板编码终端 → 复刻其右键推送（开屏/存储/树） */
    @Override
    public boolean open(Player player, ItemMenuHostLocator locator, boolean returningFromSubmenu) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return true;   // 客户端侧由原版 use() 的 sidedSuccess 兜住
        }
        ItemStack stack = locator.locateItem(player);
        var errors = new java.util.ArrayList<Component>();
        IGrid grid = this.getLinkedGrid(stack, serverPlayer.level(), errors::add);
        if (grid == null) {
            errors.forEach(serverPlayer::sendSystemMessage);
            return false;
        }
        // 链接网络上的第一台智能样板编码终端部件（树界面以它为锚点）。
        // viaWut：定位器指向的是万能终端 = 本次由 WUT 分派打开（界面才显示 WUT 切换按钮）
        for (Class<?> machineClass : grid.getMachineClasses()) {
            if (!PartSmartPatternEncodingTerminal.class.isAssignableFrom(machineClass)) {
                continue;
            }
            for (var machine : grid.getMachines(machineClass)) {
                if (machine instanceof PartSmartPatternEncodingTerminal part) {
                    boolean viaWut = stack.getItem() instanceof de.mari_023.ae2wtlib.api.terminal.ItemWUT;
                    if (viaWut) {
                        // ae2wtlib 的循环/热键只遍历"已装进 WUT"的终端——注册≠装配，
                        // 缺组件会被循环跳过（"切得出去切不回来"根因），经 WUT 打开时自动补装
                        io.github.madoka520.ae2intelligence.compat.WutCycling.ensureInstalled(
                                serverPlayer, stack, "smart_pattern_encoding");
                    }
                    part.openTree(serverPlayer, viaWut);
                    return true;
                }
            }
        }
        serverPlayer.sendSystemMessage(Component.literal(
                        "链接的网络中没有智能样板编码终端（树界面以它为锚点，请先放置一台）")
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

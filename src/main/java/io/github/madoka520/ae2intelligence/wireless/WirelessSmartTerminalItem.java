package io.github.madoka520.ae2intelligence.wireless;

import appeng.api.networking.IGrid;
import de.mari_023.ae2wtlib.api.terminal.ItemWT;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import appeng.menu.locator.ItemMenuHostLocator;

import javax.annotation.Nullable;
import java.util.ArrayList;

/**
 * 无线智能样板编码终端（AE2WirelessTerminalLibrary 联动物品）：<b>物品自持会话</b>
 * （2026-12-07 定稿"禁止保留部件依赖"）——手持右键（或经万能终端/热键分派）直接打开
 * <b>链接网络上</b>的合成树界面，<b>不要求网络里存在有线部件</b>：树会话状态随身
 * （目标/黑名单存物品组件），树交互/收割/批量编码/样板缓存全部经链接网格直取；
 * 双击编辑与"切原版编码界面"以本物品堆为菜单宿主（{@code getMenuHost} 提供公开契约
 * 宿主，{@code MenuOpener.forInventorySlot} 代开）。
 * <p>
 * 继承 {@link ItemWT} 获得 AE2 无线终端全家桶：对接/断开无线访问点（潜行右键，链接存
 * WIRELESS_LINK_TARGET 组件）、能量条、升级卡（含量子桥卡跨维度——锚点不再按
 * {@code player.level()} 查方块，跨维度会话天然成立）。
 * <p>
 * 使用前提：已对接无线访问点（链接网络可达）。界面仍是自研载荷屏（open() 覆写），
 * 但 AE2 菜单路径已打开：{@link #getMenuType} 返回原版编码菜单类型（树屏"切换终端"
 * /编辑链以本物品为宿主代开时，MenuOpener 经 {@link #getMenuHost} 解析宿主）。
 */
public class WirelessSmartTerminalItem extends ItemWT {

    /**
     * 本终端的配置管理器：镜像 ae2wtlib 自家 WAT 注册 AE2 样板管理菜单每 tick 查询的
     * 设置（TERMINAL_SHOW_PATTERN_PROVIDERS）——本终端菜单路径可能触达（编辑/切原版），
     * 注册保证宿主查询设置不抛 UnsupportedSettingException。
     */
    @Override
    public appeng.api.util.IConfigManager getConfigManager(
            java.util.function.Supplier<ItemStack> stack) {
        return de.mari_023.ae2wtlib.api.terminal.AE2wtlibConfigManager.builder(stack)
                .registerSetting(appeng.api.config.Settings.TERMINAL_SHOW_PATTERN_PROVIDERS,
                        appeng.api.config.ShowPatternProviders.VISIBLE)
                .build();
    }

    /** 构造：继承 ae2wtlib ItemWT 默认属性（界面/注册差异在类与 open() 覆写） */
    public WirelessSmartTerminalItem() {
        super();
    }

    /**
     * 菜单类型 = AE2 原版样板编码终端菜单：树屏"切换终端"与编辑链以本物品为宿主经
     * {@code MenuOpener.open(PatternEncodingTermMenu.TYPE, forInventorySlot)} 代开。
     * （自研树屏入口不受影响——open() 覆写拦截，WUT 分派走 tryOpen→open。）
     */
    @Nullable
    @Override
    public MenuType<?> getMenuType(ItemMenuHostLocator locator, Player player) {
        return appeng.menu.me.items.PatternEncodingTermMenu.TYPE;
    }

    /** 打开：链接校验 → 建无线树会话 → 发开屏包（无线锚）。不扫网络、不找部件 */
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
        var errors = new ArrayList<Component>();
        IGrid grid = this.getLinkedGrid(stack, serverPlayer.level(), errors::add);
        if (grid == null) {
            errors.forEach(serverPlayer::sendSystemMessage);
            return false;
        }
        io.github.madoka520.ae2intelligence.wireless.WirelessTerminalSessions.openTree(serverPlayer, stack, locator);
        return true;
    }

    /**
     * AE2 菜单宿主工厂：返回<b>物品宿主</b>（实现 IPatternTerminalMenuHost，内持 AE2 原生
     * PatternEncodingLogic，编码槽状态存 {@code pattern_editor_state} 组件）——双击就地
     * 编辑/切原版编码界面以本物品为宿主代开菜单时经此解析。此前恒 null 是"菜单路径
     * 不可达"旧结论（2026-12-07 翻案：AE2 的宿主解析走公开接口，物品宿主同契约）。
     */
    @Nullable
    @Override
    public appeng.helpers.WirelessTerminalMenuHost<?> getMenuHost(Player player, ItemMenuHostLocator locator,
            @Nullable BlockHitResult hitResult) {
        return io.github.madoka520.ae2intelligence.wireless.WirelessEditorMenuHost.create(player, locator);
    }
}

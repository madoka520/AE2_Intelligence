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
 * 无线智能样板管理终端（AE2WirelessTerminalLibrary 联动物品）：<b>物品自持会话</b>
 * （2026-12-07 定稿"禁止保留部件依赖"）——手持右键（或经万能终端/热键分派）直接打开
 * <b>链接网络上</b>的样板总览，<b>不要求网络里存在有线部件</b>：总览轮询/取出/编辑/
 * 切换/样板缓存全部经链接网格直取；双击就地编辑以本物品堆为菜单宿主（编辑器状态存
 * 物品组件）；融合切换的部件类条目同样以本物品宿主代开（公开契约同构）。
 * <p>
 * 继承 {@link ItemWT} 获得 AE2 无线终端全家桶：对接/断开无线访问点、能量条、升级卡
 * （含量子桥卡跨维度）。本物品也可参与
 * {@link io.github.madoka520.ae2intelligence.compat.SmartTerminalFusionRecipe 终端融合}：
 * 融合清单存在物品 CUSTOM_DATA 里，随身生效（在背包里就以玩家视角并入切换目标清单）。
 * 使用前提：已对接无线访问点（链接网络可达）。
 */
public class WirelessSmartAccessTerminalItem extends ItemWT {

    /**
     * 本终端的配置管理器：镜像 ae2wtlib 自家 WAT 注册 AE2 样板管理菜单每 tick 查询的
     * 设置（TERMINAL_SHOW_PATTERN_PROVIDERS）——管理/融合切换的代开菜单以本物品为宿主，
     * 宿主查询设置时必须命中。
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
    public WirelessSmartAccessTerminalItem() {
        super();
    }

    /**
     * 菜单类型 = AE2 原版样板访问终端菜单：融合切换的内置条目（原版样板访问终端）与
     * 部件类条目以本物品为宿主经 MenuOpener 代开时解析宿主用。
     * （自研总览入口不受影响——open() 覆写拦截。）
     */
    @Nullable
    @Override
    public MenuType<?> getMenuType(ItemMenuHostLocator locator, Player player) {
        return appeng.menu.implementations.PatternAccessTermMenu.TYPE;
    }

    /** 打开：链接校验 → 建无线管理会话 → 发开屏包（无线锚 + 玩家视角切换清单）。不扫网络、不找部件 */
    @Override
    public boolean open(Player player, ItemMenuHostLocator locator, boolean returningFromSubmenu) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return true;   // 客户端侧由原版 use() 的 sidedSuccess 兜住
        }
        // 先关掉玩家当前开着的容器菜单（理由同编码侧：防僵尸菜单 tick 崩服务端线程 +
        // 防关闭包把鼠标拉回窗口中心，2026-09-12 双实锤）
        serverPlayer.doCloseContainer();
        ItemStack stack = locator.locateItem(player);
        var errors = new ArrayList<Component>();
        IGrid grid = this.getLinkedGrid(stack, serverPlayer.level(), errors::add);
        if (grid == null) {
            errors.forEach(serverPlayer::sendSystemMessage);
            return false;
        }
        io.github.madoka520.ae2intelligence.wireless.WirelessTerminalSessions.openManager(serverPlayer, stack, locator);
        return true;
    }

    /**
     * AE2 菜单宿主工厂：返回<b>物品宿主</b>（同时实现编码侧 IPatternTerminalMenuHost 与
     * 管理侧 IPatternAccessTermMenuHost 公开契约——就地编辑与融合切换都以本物品为宿主）。
     * 此前恒 null 是"菜单路径不可达"旧结论（2026-12-07 翻案）。
     */
    @Nullable
    @Override
    public appeng.helpers.WirelessTerminalMenuHost<?> getMenuHost(Player player, ItemMenuHostLocator locator,
            @Nullable BlockHitResult hitResult) {
        return io.github.madoka520.ae2intelligence.wireless.WirelessEditorMenuHost.create(player, locator);
    }
}

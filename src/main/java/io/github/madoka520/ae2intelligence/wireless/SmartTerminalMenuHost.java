package io.github.madoka520.ae2intelligence.wireless;

import de.mari_023.ae2wtlib.api.terminal.ItemWT;
import de.mari_023.ae2wtlib.api.terminal.WTMenuHost;
import net.minecraft.world.entity.player.Player;
import appeng.menu.ISubMenu;
import appeng.menu.locator.ItemMenuHostLocator;

import java.util.function.BiConsumer;

/**
 * 本模组两个无线智能终端的 <b>WUT 宿主</b>：本终端没有 AE2 菜单（界面是自研载荷屏），
 * 之前注册的宿主工厂返回 null——但 ae2wtlib 的无线通用终端机制依赖宿主做两件事：
 * ① {@code UpdateWUTPackage} 在客户端按宿主定位 WUT 物品堆打组件补丁（切终端同步）；
 * ② 菜单宿主解析。返回 null = 切走时客户端补丁落空 → CURRENT_TERMINAL 不同步 →
 * 打开下一个终端的菜单时客户端解析宿主失败 → "Couldn't find menu host" 踢连接
 * （2026-09-12 实锤崩溃）。本类因此<b>只为堆定位/组件同步而存在</b>，不参与任何
 * 菜单生命周期（菜单路径对本终端不可达）。
 */
public class SmartTerminalMenuHost extends WTMenuHost {

    /** WTMenuHost 最小子类：只为堆定位/组件同步，无菜单生命周期 */
    public SmartTerminalMenuHost(ItemWT item, Player player, ItemMenuHostLocator locator,
            BiConsumer<Player, ISubMenu> returnToMainMenu) {
        super(item, player, locator, returnToMainMenu);
    }
}

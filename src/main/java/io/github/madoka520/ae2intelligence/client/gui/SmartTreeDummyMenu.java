package io.github.madoka520.ae2intelligence.client.gui;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/**
 * 智能树界面的空容器菜单：界面本体是纯客户端视图（无真实槽位交互，物品栏用 owo 组件自绘），
 * 挂一个空菜单继承 {@code AbstractContainerScreen} 仅为获得查看器对容器界面的全套集成——
 * EMI 1.1.24 在 NeoForge 上的侧边栏初始化/渲染/鼠标输入全部只认容器屏
 * （ScreenMixin/ContainerScreenEvent/MouseMixin 均有 instanceof 检查，非容器屏无官方途径支持）。
 * 菜单不注册类型、不开服务端，纯客户端对象，不参与网络同步。
 */
final class SmartTreeDummyMenu extends AbstractContainerMenu {

    /** 无类型（{@code MenuType} 传 null——vanilla 容器构造器接受，无网络用途） */
    SmartTreeDummyMenu() {
        super(null, 0);
    }

    /** 空菜单无槽可移：恒 EMPTY */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    /** 恒有效：空壳菜单只为让屏幕成为容器屏（EMI 集成硬约束） */
    @Override
    public boolean stillValid(Player player) {
        return true;
    }
}

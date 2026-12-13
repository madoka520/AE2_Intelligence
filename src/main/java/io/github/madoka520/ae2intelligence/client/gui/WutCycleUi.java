package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.ui.ItemSlot;
import io.github.madoka520.ae2intelligence.network.records.CycleWutTerminal;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * <b>无线通用终端切换按钮</b>（客户端）：逻辑与 ae2wtlib 自家终端界面里的切换按钮一致
 * ——点击只发包，服务端定位<b>打开本界面的那台</b>无线通用终端切换、并以"从子界面返回"
 * 的方式重开（compat/WutCycling，逐行对应 ae2wtlib 的 CycleTerminalPacket）；tooltip 的
 * 下一/上一个终端名也和它一样从<b>同一台</b> WUT 算（ae2wtlib 取菜单宿主堆；本模组自研
 * 界面没有服务端菜单，槽位随开屏载荷下发）。
 * <p>
 * ae2wtlib 自带的 CycleTerminalPacket 在服务端要求"当前菜单是 AE2 菜单"，本模组两个自研
 * 界面（合成树/样板管理总览）是空壳菜单——直接发它会被静默忽略（2026-09-12 用户实锤
 * "没法切换成别的终端"），所以走自有载荷、服务端做同款逻辑。图标按物品 id 字符串取
 * （构造路径零 ae2wtlib 类引用，缺库安全）；tooltip 镜像 ae2wtlib 切换按钮的文案
 * （标题=物品名"无线通用终端"，"打开 下一终端名"/"单击右键打开 上一终端名"——经
 * {@link Names} holder 计算，2026-09-12 用户定稿：术语与文案跟 ae2wtlib 对齐，不自造
 * "万能终端"）。
 */
public final class WutCycleUi {

    /** 工具类只放静态成员，禁止实例化 */
    private WutCycleUi() {
    }

    /** ae2wtlib 是否在场（按钮出现条件） */
    public static boolean present() {
        return net.neoforged.fml.ModList.get().isLoaded("ae2wtlib");
    }

    /**
     * 无线通用终端切换按钮（缺库返回 null 不入行）；左键=下一个，右键=上一个。
     *
     * @param wutSlot 打开本界面的那台无线通用终端在背包里的槽位（-1 = 无，tooltip 用占位名）
     * @param manager 发自样板管理总览 = true、合成树 = false（服务端据此取对应会话记下的那台 WUT）
     */
    @Nullable
    public static ItemSlot button(int wutSlot, boolean manager) {
        if (!present()) {
            return null;
        }
        var button = new ItemSlot(icon(), UiStyle.HUB);
        button.tooltip(tooltipLines(wutSlot));
        button.onLeftClick(() -> PacketDistributor.sendToServer(new CycleWutTerminal(false, manager)));
        button.mouseDown().subscribe((x, y, btn) -> {
            if (btn == 1) {
                PacketDistributor.sendToServer(new CycleWutTerminal(true, manager));
                return true;
            }
            return false;
        });
        return button;
    }

    /** tooltip 行（镜像 ae2wtlib 切换按钮文案）——button() 自带，行内 ItemSlot 直接生效 */
    public static List<Component> tooltipLines(int wutSlot) {
        return Names.tooltip(wutSlot);
    }

    /** 画布悬浮外层容器的 tooltip（悬浮位 ItemSlot 自带 tooltip 不显示，外包容器带同一份） */
    public static List<Component> floatingTooltip(int wutSlot) {
        return Names.tooltip(wutSlot);
    }

    /** 无线通用终端物品的图标堆（按注册表字符串取，库不在场 = 空） */
    private static ItemStack icon() {
        var item = BuiltInRegistries.ITEM.get(
                ResourceLocation.parse("ae2wtlib:wireless_universal_terminal"));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    /** holder：ae2wtlib 类型（ItemWUT/WUTHandler）只在库在场时类加载 */
    private static final class Names {

        /** 镜像 ae2wtlib 的 cycleTerminalButton：下一/上一个取自<b>打开本界面的那台</b> WUT
         *  （它取菜单宿主堆，这里取开屏载荷下发的槽位上的堆）；槽位上已不是 WUT = 占位名
         *  （此时服务端同样不动，提示与行为一致） */
        private static List<Component> tooltip(int wutSlot) {
            Component next = fallbackName(), prev = fallbackName();
            var player = Minecraft.getInstance().player;
            ItemStack wut = ItemStack.EMPTY;
            if (player != null && wutSlot >= 0 && wutSlot < player.getInventory().getContainerSize()) {
                wut = player.getInventory().getItem(wutSlot);
            }
            if (!wut.isEmpty() && wut.getItem() instanceof de.mari_023.ae2wtlib.api.terminal.ItemWUT) {
                next = de.mari_023.ae2wtlib.api.terminal.WUTHandler
                        .nextTerminal(wut, false).formattedName();
                prev = de.mari_023.ae2wtlib.api.terminal.WUTHandler
                        .nextTerminal(wut, true).formattedName();
            }
            return List.of(
                    icon().getHoverName(),
                    Component.translatable("gui.ae2wtlib.cycle_terminal.desc", next),
                    Component.translatable("gui.ae2wtlib.cycle_terminal.desc1", prev));
        }

        private static Component fallbackName() {
            return Component.literal("…");   // 异常态（槽位上找不到无线通用终端）的占位名
        }
    }
}

package io.github.madoka520.ae2intelligence.client.gui;

import appeng.client.gui.Icon;
import appeng.client.gui.widgets.IconButton;
import appeng.menu.AEBaseMenu;
import io.github.madoka520.ae2intelligence.network.records.TerminalAnchor;
import io.github.madoka520.ae2intelligence.network.records.ReturnToManager;
import io.github.madoka520.ae2intelligence.network.records.ReturnToTree;
import io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * <b>切换终端后的对方界面注入"返回"按钮</b>（2026-09-12 用户定稿）：对方终端界面
 * （AE2 原版/ExtendedAE 自己的屏幕）无法从内部加按钮——经 NeoForge
 * {@link ScreenEvent.Init.Post} 在屏幕初始化后往里注入一枚 AE2 风格的图标按钮
 * （{@link Icon#BACK}，与对方界面头部按钮同观感）。
 * <p>
 * <b>识别"由本模组终端代开的界面"</b>（双模）：①菜单是 {@link AEBaseMenu} 且其私有
 * {@code part} 字段（反射读取）是本模组部件——有线代开；②菜单宿主（反射 {@code host}
 * 字段）是本模组无线物品宿主（2026-12-07 无线自持：切原版编码/融合切换以无线终端物品
 * 堆为宿主）——无线代开，返回目标按<b>最近打开的自研屏</b>（树屏/管理总览，
 * {@link #noteSelfScreen} 由两屏构造时记录）分派。AE2 原版部件/别家终端正常打开时
 * 不会出现按钮。<b>自家样板编辑菜单除外</b>（SmartPatternEditMenu 有自己的会话/回切
 * 语义，注入会劫持编辑流程）。
 * 按钮定位优先贴着对方界面自有的头部图标按钮排（同一行、排其左侧），找不到则面板右上角。
 * 点击发 C2S {@link ReturnToManager}（管理终端）/{@link ReturnToTree}（编码终端），
 * 关当前界面重开总览/树屏。样板缓存屏的返回按钮复用同一工厂（{@link #backButton}）。
 */
public final class TerminalBackButtonHook {

    /** 最近打开的自研屏类型（无线代开的返回目标分派；由树屏/管理屏构造时记录） */
    public enum SelfScreen {
        TREE, MANAGER
    }

    private static SelfScreen lastSelfScreen = SelfScreen.TREE;

    /** 记录最近打开的自研屏（两屏构造器调用） */
    public static void noteSelfScreen(SelfScreen screen) {
        lastSelfScreen = screen;
    }

    /** 工具类只放静态成员，禁止实例化 */
    private TerminalBackButtonHook() {
    }

    /** 屏幕初始化钩子（ClientSetup 订阅转发） */
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen)
                || !(screen.getMenu() instanceof AEBaseMenu menu)) {
            return;
        }
        if (menu instanceof io.github.madoka520.ae2intelligence.menu.SmartPatternEditMenu) {
            return;   // 自家编辑菜单：宿主同为智能编码终端，但有专属会话/回切语义
        }
        var part = hostPart(menu);
        TerminalAnchor anchor;
        boolean manager;
        if (part != null) {
            var tile = part.getHost().getBlockEntity();
            if (tile == null) {
                return;
            }
            anchor = TerminalAnchor.of(tile.getBlockPos(), part.getSide());
            manager = part instanceof PartSmartPatternAccessTerminal;
        } else {
            // 无线代开（切原版编码/融合切换以无线物品堆为宿主）：返回目标=最近的自研屏
            if (!hostedWireless(menu)) {
                return;
            }
            anchor = TerminalAnchor.WIRELESS;
            manager = lastSelfScreen == SelfScreen.MANAGER;
        }
        var button = backButton(
                manager
                        ? (Runnable) () -> PacketDistributor.sendToServer(new ReturnToManager(anchor))
                        : () -> PacketDistributor.sendToServer(new ReturnToTree(anchor)),
                Component.translatable(manager
                        ? "gui.ae2intelligence.back_manager"
                        : "gui.ae2intelligence.back_tree"));
        // 定位：贴着对方界面头部图标按钮排的左侧同行；找不到则面板右上角——
        // 上缘外侧、底边压进面板 6px（2026-09-12 用户两轮定稿：全悬在外"飘"、
        // 骑线居中"太低"，落点 -12；样板缓存屏同款按钮另定 -9）
        var header = findHeaderRow(screen);
        if (header != null) {
            button.setX(header[0] - 18);
            button.setY(header[1]);
        } else {
            button.setX(screen.getGuiLeft() + screen.getXSize() - 20);
            button.setY(Math.max(2, screen.getGuiTop() - 12));
        }
        event.addListener(button);
    }

    /** AEBaseMenu 的私有 part 字段反射读取——客户端侧就是宿主部件的客户端实例；
     *  非本模组终端宿主（AE2 原版部件/物品宿主）返回 null。返回两型部件之一
     *  （管理终端=回总览 / 编码终端=回合成树），由调用方按类型分派 */
    @Nullable
    private static appeng.parts.AEBasePart hostPart(AEBaseMenu menu) {
        try {
            var field = AEBaseMenu.class.getDeclaredField("part");
            field.setAccessible(true);
            if (field.get(menu) instanceof PartSmartPatternAccessTerminal access) {
                return access;
            }
            if (field.get(menu) instanceof io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal encoding) {
                return encoding;
            }
            return null;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /**
     * 菜单物品宿主（反射 {@code itemMenuHost} 字段）是否本模组无线物品宿主
     * （WirelessEditorMenuHost）——无线代开的对方界面识别。compat 类引用在方法体内
     * （惰性解析，缺 ae2wtlib 不触发加载）。
     */
    private static boolean hostedWireless(AEBaseMenu menu) {
        try {
            var field = AEBaseMenu.class.getDeclaredField("itemMenuHost");
            field.setAccessible(true);
            return field.get(menu) instanceof io.github.madoka520.ae2intelligence.wireless.WirelessEditorMenuHost;
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** 屏幕里现有图标按钮的头部排位置（面板顶部 20px 内取最左者）：[x, y]；无则 null */
    @Nullable
    private static int[] findHeaderRow(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?> acs)) {
            return null;
        }
        int minX = Integer.MAX_VALUE;
        int y = -1;
        Deque<GuiEventListener> queue = new ArrayDeque<>(screen.children());
        while (!queue.isEmpty()) {
            var listener = queue.poll();
            if (listener instanceof IconButton iconButton && iconButton.visible
                    && iconButton.getY() >= acs.getGuiTop() && iconButton.getY() <= acs.getGuiTop() + 20) {
                if (iconButton.getX() < minX) {
                    minX = iconButton.getX();
                    y = iconButton.getY();
                }
            }
            if (listener instanceof ContainerEventHandler handler) {
                queue.addAll(handler.children());
            }
        }
        return minX == Integer.MAX_VALUE ? null : new int[]{minX, y};
    }

    /** AE2 风格图标返回按钮（Icon.BACK，16×16，默认提示"返回样板管理总览"）——
     *  注入按钮与样板缓存屏共用同一工厂保证观感一致 */
    public static IconButton backButton(Runnable action) {
        return backButton(action, Component.translatable("gui.ae2intelligence.back_manager"));
    }

    /** 同上，自定义悬停提示（编码终端侧返回合成树） */
    public static IconButton backButton(Runnable action, Component tooltip) {
        return new IconButton(btn -> action.run()) {
            @Override
            protected Icon getIcon() {
                return Icon.BACK;
            }

            @Override
            public List<Component> getTooltipMessage() {
                return List.of(tooltip);
            }
        };
    }
}

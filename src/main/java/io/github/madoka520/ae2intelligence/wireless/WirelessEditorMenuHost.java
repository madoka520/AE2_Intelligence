package io.github.madoka520.ae2intelligence.wireless;

import io.github.madoka520.ae2intelligence.core.ModDataComponents;
import appeng.helpers.IPatternTerminalLogicHost;
import appeng.helpers.IPatternTerminalMenuHost;
import appeng.parts.encoding.PatternEncodingLogic;
import de.mari_023.ae2wtlib.api.terminal.ItemWT;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import appeng.menu.ISubMenu;
import appeng.menu.locator.ItemMenuHostLocator;

import java.util.function.BiConsumer;

/**
 * 无线智能终端的<b>菜单宿主</b>（2026-12-07 物品自持会话）：以无线物品堆为宿主承载
 * AE2 原生菜单——双击就地编辑（SmartPatternEditMenu）、切换原版编码终端界面、
 * 管理屏融合切换（部件类条目），全部<b>不再依赖网络里的有线部件</b>。
 * <p>
 * 两份 AE2 公开宿主契约一次实现（接口面正交）：
 * <ul>
 * <li>{@link IPatternTerminalMenuHost}（编码侧，只需 {@link #getLogic()}——基类已白送
 * getInventory/getLinkStatus/getConfigManager/returnToMainMenu 等）：本宿主持有 AE2 原生
 * {@link PatternEncodingLogic} 编码引擎；</li>
 * <li>{@code IPatternAccessTermMenuHost}（管理侧，只需 getGridNode/getLinkStatus——
 * getGridNode 转发基类 getActionableNode，量子桥卡跨维度优先）。</li>
 * </ul>
 * 宿主生命周期：AE2 {@code MenuOpener} 经 {@code MenuLocators.forInventorySlot} 定位
 * 物品、调 {@code IMenuItem.getMenuHost} 每次新建本类——编码槽状态经物品组件
 * {@code pattern_editor_state} 往返（构造载入 / {@link #markForSave} 落盘），
 * 预填（PartPatternEditor）与菜单打开（MenuOpener 再建宿主）之间状态不丢——
 * ae2wtlib 无线样板编码终端同款范式。
 */
public class WirelessEditorMenuHost extends SmartTerminalMenuHost
        implements IPatternTerminalMenuHost, IPatternTerminalLogicHost,
        io.github.madoka520.ae2intelligence.parts.PatternEditorHost,
        appeng.api.storage.IPatternAccessTermMenuHost {

    private final Player player;
    private final ItemMenuHostLocator locator;
    private final PatternEncodingLogic logic;

    /** Player 而非 ServerPlayer：AE2 客户端构造菜单时同样经 locator.locate → getMenuHost
     *  解析宿主（客户端实例），两端都要能建 */
    public WirelessEditorMenuHost(ItemWT item, Player player, ItemMenuHostLocator locator,
            BiConsumer<Player, ISubMenu> returnToMainMenu) {
        super(item, player, locator, returnToMainMenu);
        this.player = player;
        this.locator = locator;
        // 逻辑宿主三契约（getLogic/getLevel/markForSave）由本类自身提供
        this.logic = new PatternEncodingLogic(this);
        // 从物品组件恢复上次编辑器状态（编码槽/模式/替换标志）
        ItemStack stack = locator.locateItem(player);
        if (stack != null && !stack.isEmpty()) {
            var data = stack.get(ModDataComponents.PATTERN_EDITOR_STATE.get());
            if (data != null) {
                this.logic.readFromNBT(data.copyTag(), player.registryAccess());
            }
        }
    }

    /** 供 C2S 侧（无需菜单上下文）直接创建宿主：编辑槽装载/预填/落盘一体。
     *  定位器任意形态可用（forInventorySlot/forHand/forCurio…），须能定位到本模组无线物品堆 */
    public static WirelessEditorMenuHost create(Player player, ItemMenuHostLocator locator) {
        ItemStack stack = locator.locateItem(player);
        if (stack == null || !(stack.getItem() instanceof ItemWT item)) {
            return null;
        }
        return new WirelessEditorMenuHost(item, player, locator, (p, menu) -> {
        });
    }

    // ---------- IPatternTerminalMenuHost / IPatternTerminalLogicHost ----------

    @Override
    public PatternEncodingLogic getLogic() {
        return this.logic;
    }

    // ---------- 样板编辑宿主（parts.PatternEditorHost：预填写 logic，落盘后以物品堆开原版编码终端菜单） ----------

    @Override
    public PatternEncodingLogic logic() {
        return this.logic;
    }

    @Override
    public void openMenu(net.minecraft.server.level.ServerPlayer player) {
        appeng.menu.MenuOpener.open(appeng.menu.me.items.PatternEncodingTermMenu.TYPE, player, this.locator());
    }

    @Override
    public net.minecraft.world.level.Level getLevel() {
        return this.player.level();
    }

    // ---------- IPatternAccessTermMenuHost（管理侧融合切换：部件类条目以本物品为宿主） ----------

    @Override
    public appeng.api.networking.IGridNode getGridNode() {
        return getActionableNode();   // 基类：量子桥卡跨维度优先，否则无线访问点
    }

    /** 菜单所知的定位器（打开菜单 / 再定位堆用） */
    public ItemMenuHostLocator locator() {
        return this.locator;
    }

    /**
     * 编码槽状态落盘：序列化 logic → 写定位堆的 pattern_editor_state 组件。
     * 堆按定位器现取（玩家可能移动过槽位；找不到堆则本轮不落盘，与部件被拆同语义）
     */
    @Override
    public void markForSave() {
        ItemStack stack = this.locator.locateItem(this.player);
        if (stack == null || stack.isEmpty()) {
            return;
        }
        HolderLookup.Provider registries = this.player.registryAccess();
        CompoundTag tag = new CompoundTag();
        this.logic.writeToNBT(tag, registries);
        stack.set(ModDataComponents.PATTERN_EDITOR_STATE.get(),
                net.minecraft.world.item.component.CustomData.of(tag));
    }
}

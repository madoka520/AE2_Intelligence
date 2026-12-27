package io.github.madoka520.ae2intelligence.api;

import appeng.api.networking.IGrid;
import io.github.madoka520.ae2intelligence.compat.FusableTerminals;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;

import java.util.function.Supplier;
import io.github.madoka520.ae2intelligence.network.records.SetTarget;

/**
 * AE2 Intelligence 对外 API（其它模组可调用；注册类入口建议在模组构造器里调，
 * 打开类入口在服务端逻辑里调）。
 * <p>
 * <b>终端融合</b>：智能样板管理终端（ae2intelligence:smart_pattern_access_terminal）
 * 可与样板管理终端类物品在合成格里融合——对方被吸收，智能终端的界面出现
 * "切换终端"按钮，点击直达对方的界面。切换的实现是以本模组部件为宿主直接打开
 * 对方菜单，因此<b>菜单必须按 {@code IPatternAccessTermMenuHost} 解析宿主</b>
 * （AE2 公开 API 接口；AE2 家族用 {@code MenuTypeBuilder.create(..., IPatternAccessTermMenuHost.class)}
 * 构建的菜单天然满足）。
 * <p>
 * 自动检测：物品注册表里凡 {@code IPartItem} 的部件类实现
 * {@code IPatternAccessTermMenuHost} 的终端自动可融合，无需注册；其切换菜单
 * 依次按 <i>本 API 注册 → 部件 {@code getMenuType(Player)}（反射）→ 原版样板
 * 访问终端界面</i> 三层解析。需要贵模组<b>增强界面</b>而非原版兜底的，用
 * {@link #registerFusableTerminal} 指定菜单。
 * <p>
 * <b>打开合成树</b>：{@link #openSmartTree} 以指定 ME 网络上的智能样板编码终端
 * 为锚点，为玩家打开目标物品的合成树界面（任务/指南/查看器类集成的常用入口）。
 */
public final class AE2IntelligenceAPI {

    /** 工具类只放静态成员，禁止实例化 */
    private AE2IntelligenceAPI() {
    }

    /**
     * 注册（或覆盖）一个可融合样板终端的切换菜单。
     * <p>
     * 两种用法：
     * <ul>
     * <li>物品已被自动检测到（部件类实现了 {@code IPatternAccessTermMenuHost}），
     * 但菜单硬编码在部件 {@code onUseWithoutItem} 里解析不到——注册后切换直达
     * 贵模组的真实界面；</li>
     * <li>物品未被自动检测到（部件类没实现该接口，但菜单能以本模组部件为宿主打开）
     * ——注册后该物品整体加入可融合清单。</li>
     * </ul>
     * 模组不在场时物品/菜单查不到，条目自动缺席，注册本身无副作用。
     *
     * @param itemId 终端物品的注册表 id（如 {@code extendedae:ex_pattern_access_part}）
     * @param menu   切换时打开的菜单供给（延迟求值——注册常发生在菜单注册完成之前，
     *               供给内部自行处理查不到（返回 null）即可，条目会自动缺席）
     */
    public static void registerFusableTerminal(ResourceLocation itemId, Supplier<MenuType<?>> menu) {
        FusableTerminals.register(itemId, menu);
    }

    /**
     * 为玩家打开<b>合成树</b>界面（服务端调用；树界面以网络上的智能样板编码终端为锚点）。
     * <p>
     * 在指定 ME 网络上找第一台智能样板编码终端，把目标设为 {@code target}（null = 保持
     * 终端当前目标）后打开合成树——目标/截断/选择等状态与玩家手动操作完全同源（跨终端
     * 共享记忆）。适合任务书"在合成树中查看 ××"、指南跳转这类集成。
     *
     * @param grid   玩家所在/要查看的 ME 网络（如从方块节点 {@code IGridNode#getGrid()} 取得）
     * @param player 要打开界面的玩家（服务端玩家）
     * @param target 合成树的目标物品；null = 不换目标直接打开当前树
     * @return 网络上找不到智能样板编码终端时返回 false（此时没有任何副作用）
     */
    public static boolean openSmartTree(IGrid grid, ServerPlayer player, Item target) {
        if (grid == null || player == null) {
            return false;
        }
        // 部件按父类注册进机器表（本部件继承原版样板编码终端部件），遍历机器类过滤子类
        for (Class<?> machineClass : grid.getMachineClasses()) {
            if (!io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal.class
                    .isAssignableFrom(machineClass)) {
                continue;
            }
            for (var machine : grid.getMachines(machineClass)) {
                if (machine instanceof io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal part) {
                    if (target != null) {
                        part.setTargetKey(net.minecraft.core.registries.BuiltInRegistries.ITEM
                                .getKey(target).toString());
                        part.getHost().markForSave();   // 与 SetTarget 载荷同语义（状态落存档）
                    }
                    part.openTree(player, false);
                    return true;
                }
            }
        }
        return false;
    }
}

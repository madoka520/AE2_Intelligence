package io.github.madoka520.ae2intelligence.compat;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.item.WirelessSmartAccessTerminalItem;
import io.github.madoka520.ae2intelligence.item.WirelessSmartTerminalItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * ae2wtlib 可选联动的<b>引导 holder</b>：无线终端的物品注册表（{@link #WT_ITEMS} + 两个
 * {@link DeferredItem} 字段）与 WUT 终端对接/GridLinkables 注册全部收在这里。
 * <p>
 * <b>类加载契约（2026-10-12 无 ae2wtlib 环境启动即崩的根因修复）</b>：本类字节码直接引用
 * ItemWT 与无线物品类（其父类即 ItemWT）。FML 反射模组主类构造器（{@code getConstructors}）
 * 会对主类做 JVM 链接期<b>校验</b>，校验会静态解析字节码引用的类——{@code isLoaded} 运行时
 * 守卫挡得住执行、挡不住校验，因此这串引用绝不能出现在主类里；<b>调用方必须先
 * {@code ModList.get().isLoaded("ae2wtlib")} 守卫再触碰本类</b>（守卫是本类不被加载的唯一
 * 防线——缺库时本类永不加载，其自身校验也就永不发生）。common 侧的字段访问一律经
 * {@code item/WirelessSmartAccessTerminals}（自身零 wtlib 类型引用）转达。
 * </p>
 */
public final class WirelessTerminalHooks {

    /** 工具类只放静态成员，禁止实例化 */
    private WirelessTerminalHooks() {
    }

    /** 无线终端的物品注册表（与主 ITEMS 分表：只在 ae2wtlib 在场时挂到总线） */
    public static final DeferredRegister.Items WT_ITEMS = DeferredRegister.createItems(AE2Intelligence.MOD_ID);

    /** 无线智能样板编码终端（物品类 extends ItemWT，缺库不可加载——见类注释的加载契约） */
    public static final DeferredItem<Item> WIRELESS_SMART_PATTERN_ENCODING_TERMINAL =
            WT_ITEMS.registerItem("wireless_smart_pattern_encoding_terminal",
                    props -> new WirelessSmartTerminalItem());

    /** 无线智能样板管理终端（同样仅 ae2wtlib 在场时注册）：远程打开链接网络上的
     *  智能样板管理终端总览；自身也可参与终端融合，融合清单随物品生效 */
    public static final DeferredItem<Item> WIRELESS_SMART_PATTERN_ACCESS_TERMINAL =
            WT_ITEMS.registerItem("wireless_smart_pattern_access_terminal",
                    props -> new WirelessSmartAccessTerminalItem());

    /** 引导入口：挂物品总线 + WUT 终端注册 + 可链接对接（本方法不设内部守卫——
     *  缺库时未守卫的调用在类链接期就崩，守卫只应存在于调用方） */
    public static void register(IEventBus modEventBus) {
        WT_ITEMS.register(modEventBus);
        // 注册进万能终端/热键体系。lambda 延迟到 ae2wtlib_api 的 ITEM RegisterEvent
        // （AddTerminalEvent.run() 在那里执行）——我们声明 BEFORE，届时本物品已绑定；
        // 菜单类型参数 null：本终端不走 AE2 菜单，open() 已接管为自研载荷屏。
        // 宿主工厂必须给真实 WTMenuHost（曾返回 null：WUT 切终端时客户端组件补丁落空 →
        // CURRENT_TERMINAL 不同步 → 打开下一终端菜单时客户端解析宿主失败被踢连接，2026-09-12 实锤）
        de.mari_023.ae2wtlib.api.registration.AddTerminalEvent.register(event -> event
                .builder("smart_pattern_encoding", (item, player, locator, opener) ->
                        new io.github.madoka520.ae2intelligence.compat.SmartTerminalMenuHost(item, player, locator, opener),
                        null,
                        (de.mari_023.ae2wtlib.api.terminal.ItemWT) WIRELESS_SMART_PATTERN_ENCODING_TERMINAL.get(),
                        de.mari_023.ae2wtlib.api.gui.Icon.PATTERN_ENCODING)
                .addTerminal());
        de.mari_023.ae2wtlib.api.registration.AddTerminalEvent.register(event -> event
                .builder("smart_pattern_access", (item, player, locator, opener) ->
                        new io.github.madoka520.ae2intelligence.compat.SmartTerminalMenuHost(item, player, locator, opener),
                        null,
                        (de.mari_023.ae2wtlib.api.terminal.ItemWT) WIRELESS_SMART_PATTERN_ACCESS_TERMINAL.get(),
                        de.mari_023.ae2wtlib.api.gui.Icon.PATTERN_ACCESS)
                .addTerminal());
        // 对接注册需要已绑定的 Item 实例：等本模组物品注册完成（ITEM RegisterEvent；
        // 构造器里直接 .get() 会踩 "unbound value" NPE——曾致启动崩溃）
        modEventBus.addListener((net.neoforged.neoforge.registries.RegisterEvent event) -> {
            if (event.getRegistryKey().equals(Registries.ITEM)) {
                appeng.api.features.GridLinkables.register(WIRELESS_SMART_PATTERN_ENCODING_TERMINAL.get(),
                        appeng.items.tools.powered.WirelessTerminalItem.LINKABLE_HANDLER);
                appeng.api.features.GridLinkables.register(WIRELESS_SMART_PATTERN_ACCESS_TERMINAL.get(),
                        appeng.items.tools.powered.WirelessTerminalItem.LINKABLE_HANDLER);
            }
        });
    }
}

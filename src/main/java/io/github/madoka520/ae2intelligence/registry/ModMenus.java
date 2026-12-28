package io.github.madoka520.ae2intelligence.registry;

import io.github.madoka520.ae2intelligence.core.ModIds;
import io.github.madoka520.ae2intelligence.block.PatternCacheMenu;
import io.github.madoka520.ae2intelligence.menu.SmartPatternEditMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 本模组的容器菜单类型。类型对象由各菜单类自己构建（{@link PatternCacheMenu#TYPE}、
 * {@link SmartPatternEditMenu#TYPE}），界面与菜单代码直接用类型，不经 holder——所以这里只负责登记。
 */
public final class ModMenus {

    /** 工具类只放静态成员，禁止实例化 */
    private ModMenus() {
    }

    /** 菜单注册表 */
    private static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, ModIds.MOD_ID);

    /** 登记两个菜单类型并挂到模组总线（主类构造器调用） */
    public static void register(IEventBus modEventBus) {
        MENUS.register("pattern_cache", () -> PatternCacheMenu.TYPE);
        MENUS.register("smart_pattern_edit", () -> SmartPatternEditMenu.TYPE);
        MENUS.register(modEventBus);
    }
}

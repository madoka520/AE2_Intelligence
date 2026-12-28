package io.github.madoka520.ae2intelligence.registry;

import io.github.madoka520.ae2intelligence.core.ModIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 本模组的创造物品栏 */
public final class ModCreativeTabs {

    /** 工具类只放静态成员，禁止实例化 */
    private ModCreativeTabs() {
    }

    /** 创造物品栏注册表 */
    private static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ModIds.MOD_ID);

    // 本模组专属的创造物品栏：以后新增物品都在 displayItems 里登记一行
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN_TAB =
            CREATIVE_MODE_TABS.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.ae2intelligence.main"))
                    .icon(() -> new ItemStack(ModItems.NEURAL_PROCESSOR.get()))
                    .withSearchBar()
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.NEURAL_PROCESSOR.get());
                        output.accept(ModItems.SMART_PATTERN_ENCODING_TERMINAL.get());
                        output.accept(ModItems.SMART_PATTERN_ACCESS_TERMINAL.get());
                        output.accept(ModItems.SMART_CELL_HOUSING.get());
                        output.accept(ModItems.SMART_CELL_1K.get());
                        output.accept(ModItems.SMART_CELL_4K.get());
                        output.accept(ModItems.SMART_CELL_16K.get());
                        output.accept(ModItems.SMART_CELL_64K.get());
                        output.accept(ModItems.SMART_CELL_256K.get());
                        output.accept(ModItems.SMART_CELL_1M.get());
                        output.accept(ModItems.MISC_STORAGE_CELL.get());
                        output.accept(ModItems.SMART_CELL_16M.get());
                        output.accept(ModItems.SMART_CELL_64M.get());
                        output.accept(ModItems.SMART_CELL_256M.get());
                        output.accept(ModItems.PATTERN_CACHE_ITEM.get());
                        output.accept(ModItems.PRINTED_NEURAL_PROCESSOR.get());
                        if (net.neoforged.fml.ModList.get().isLoaded("ae2wtlib")) {
                            output.accept(BuiltInRegistries.ITEM.get(
                                    ModIds.id("wireless_smart_pattern_encoding_terminal")));
                            output.accept(BuiltInRegistries.ITEM.get(
                                    ModIds.id("wireless_smart_pattern_access_terminal")));
                        }
                    })
                    .build());

    /** 挂到模组总线（主类构造器调用）；调用即触发本类的静态初始化，注册项赶在注册事件之前登记 */
    public static void register(IEventBus modEventBus) {
        CREATIVE_MODE_TABS.register(modEventBus);
    }
}

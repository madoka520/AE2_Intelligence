package io.github.madoka520.ae2intelligence;

import com.mojang.logging.LogUtils;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

@Mod(AE2Intelligence.MOD_ID)
public class AE2Intelligence {

    public static final String MOD_ID = "ae2intelligence";
    public static final Logger LOGGER = LogUtils.getLogger();

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);

    // 占位物品：用来验证"注册物品"整条链路（代码 -> 语言文件 -> 模型 -> 材质）
    public static final DeferredItem<Item> NEURAL_PROCESSOR =
            ITEMS.registerSimpleItem("neural_processor", new Item.Properties());

    public AE2Intelligence(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
        modEventBus.addListener(this::addCreative);
        LOGGER.info("AE2 Intelligence loaded");
    }

    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(NEURAL_PROCESSOR);
        }
    }
}

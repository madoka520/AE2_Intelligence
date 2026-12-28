package io.github.madoka520.ae2intelligence.mixin.client;

import io.github.madoka520.ae2intelligence.registry.ModCreativeTabs;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CreativeModeInventoryScreen.class)
public abstract class CreativeModeInventoryScreenMixin {

    @Shadow
    private EditBox searchBox;

    @Shadow
    private static CreativeModeTab selectedTab;

    // NeoForge 对所有带搜索栏的标签页复刻了原版搜索页的行为：自动聚焦且禁止失焦，
    // 导致按 E 关不掉物品栏、也点不掉焦点。我们自己的标签页改为默认不聚焦、可失焦。
    // 其他模组的标签页（含 AE2 自己的）不受影响。
    @Inject(method = "selectTab", at = @At("TAIL"))
    private void ae2intelligence$noAutoFocusSearch(CreativeModeTab tab, CallbackInfo ci) {
        if (selectedTab == ModCreativeTabs.MAIN_TAB.get()) {
            this.searchBox.setCanLoseFocus(true);
            this.searchBox.setFocused(false);
        }
    }

    // 1.21.1 起 EditBox 不再处理"点击外部失焦"（canLoseFocus 只剩开关作用，
    // 没人调用 setFocused(false)）。这里补上：点击搜索框以外的任意位置即释放焦点。
    @Inject(method = "mouseClicked", at = @At("HEAD"))
    private void ae2intelligence$releaseSearchFocusOnClick(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        if (selectedTab != ModCreativeTabs.MAIN_TAB.get() || this.searchBox == null || !this.searchBox.isFocused()) {
            return;
        }
        boolean inside = mouseX >= this.searchBox.getX() && mouseX < this.searchBox.getX() + this.searchBox.getWidth()
                && mouseY >= this.searchBox.getY() && mouseY < this.searchBox.getY() + this.searchBox.getHeight();
        if (!inside) {
            ((CreativeModeInventoryScreen)(Object)this).setFocused(null);
        }
    }
}

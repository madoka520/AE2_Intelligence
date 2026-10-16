package io.github.madoka520.ae2intelligence.mixin.client;

import io.github.madoka520.ae2intelligence.client.WindowTitleHolder;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 自定义窗口标题（整合包品牌定制，配置 windowTitle 非空时生效）。
 * <p>
 * 拦截 {@code createTitle}：所有标题更新（启动/资源重载）都经它，
 * 在这里返回定制标题即可全程生效，无需担心原版重置。
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    @Inject(method = "createTitle", at = @At("HEAD"), cancellable = true)
    private void ae2intelligence$customWindowTitle(CallbackInfoReturnable<String> cir) {
        String custom = WindowTitleHolder.get();
        if (custom != null && !custom.isBlank()) {
            cir.setReturnValue(custom);
        }
    }
}

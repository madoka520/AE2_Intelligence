package io.github.madoka520.ae2intelligence.client.gui;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.resource.ResourcePackLoader;
import javax.annotation.Nullable;
import java.util.Map;

/** 模组图标（mods.toml logoFile）懒加载缓存：渲染线程调用；读模组 jar 根资源 →
 *  NativeImage → DynamicTexture 注册（NeoForge ModListScreen 同款路径，尊重
 *  logoBlur 声明）。失败/未声明缓存为空，题条只画模组名文字 */
final class ModLogos {

    record Logo(ResourceLocation texture, int width, int height) {
    }

    private static final Map<String, java.util.Optional<Logo>> CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    @Nullable
    static Logo of(String modId) {
        if ("minecraft".equals(modId)) {
            return null;
        }
        return CACHE.computeIfAbsent(modId, id -> java.util.Optional.ofNullable(load(id))).orElse(null);
    }

    @Nullable
    private static Logo load(String modId) {
        try {
            var container = ModList.get().getModContainerById(modId).orElse(null);
            if (container == null) {
                return null;
            }
            String logoFile = container.getModInfo().getLogoFile().orElse(null);
            if (logoFile == null || logoFile.isEmpty()) {
                return null;
            }
            var pack = ResourcePackLoader.getPackFor(modId).orElse(null);
            if (pack == null) {
                return null;
            }
            try (var resources = pack.openPrimary(new PackLocationInfo(
                    "mod/" + modId, Component.empty(), PackSource.BUILT_IN, java.util.Optional.empty()))) {
                var supplier = resources.getRootResource(logoFile.split("[/\\\\]"));
                if (supplier == null) {
                    return null;
                }
                NativeImage image = NativeImage.read(supplier.get());
                var texture = new DynamicTexture(image) {
                    @Override
                    public void upload() {
                        this.bind();
                        NativeImage td = this.getPixels();
                        // 强制线性过滤：logo 源图普遍几百像素宽，缩进 ~16px 题条时
                        // 最近邻采样（默认 logoBlur=false）会出颗粒噪点——无视模组声明
                        td.upload(0, 0, 0, 0, 0, td.getWidth(), td.getHeight(),
                                true, false, false, false);
                    }
                };
                ResourceLocation location = Minecraft.getInstance().getTextureManager()
                        .register("ae2intelligence_modlogo_" + modId, texture);
                return new Logo(location, image.getWidth(), image.getHeight());
            }
        } catch (Exception ignored) {
            return null;
        }
    }
}

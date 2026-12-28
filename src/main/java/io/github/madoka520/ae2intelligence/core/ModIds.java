package io.github.madoka520.ae2intelligence.core;

import net.minecraft.resources.ResourceLocation;

/** 模组 id 与本模组命名空间的 id 工厂（注册 id、网络载荷类型等统一走这里） */
public final class ModIds {

    public static final String MOD_ID = "ae2intelligence";

    private ModIds() {
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}

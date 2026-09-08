package io.github.madoka520.ae2intelligence.crafting;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/**
 * 化学品配方的确定性合成 id（{@code ae2intelligence:chem/<内容哈希>}）的单一权威。
 * <p>
 * 此前三处各写一遍（解析器构建、样板编辑反查、客户端嗅探），改动命名方案要满文件追。
 * id 由配方定义的内容哈希决定，跨会话稳定，供配方选择记忆/双击编辑引用。
 */
public final class ChemRecipeIds {

    /** 工具类只放静态成员，禁止实例化 */
    private ChemRecipeIds() {
    }

    /** 由配方定义的内容哈希构建合成 id */
    public static ResourceLocation of(int contentHash) {
        return ResourceLocation.fromNamespaceAndPath("ae2intelligence",
                "chem/" + Integer.toHexString(contentHash));
    }

    /** 是否化学品配方的合成 id（客户端路由/资格判定用） */
    public static boolean is(@Nullable ResourceLocation id) {
        return id != null && "ae2intelligence".equals(id.getNamespace())
                && id.getPath().startsWith("chem/");
    }
}

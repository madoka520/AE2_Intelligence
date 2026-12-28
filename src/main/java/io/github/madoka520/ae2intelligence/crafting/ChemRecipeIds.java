package io.github.madoka520.ae2intelligence.crafting;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;

/**
 * 化学品配方的确定性合成 id（{@code ae2intelligence:chem/<内容哈希>}）的单一权威。
 * id 由配方定义的内容哈希决定，跨会话稳定，供配方选择记忆 / 机器黑名单 / 双击编辑引用。
 */
public final class ChemRecipeIds {

    /** 工具类只放静态成员，禁止实例化 */
    private ChemRecipeIds() {
    }

    /**
     * 由配方定义构建合成 id：稳定键哈希（跨实例 / 跨会话恒等）。禁止用 {@code def.hashCode()}——record 哈希
     * 混入 ItemStack 身份哈希（ItemStack 不覆写实例 hashCode），部件 NBT 重载 / 重启后实例全换、id 全变，
     * 记忆里存的配方选择 / 机器黑名单会集体失配
     */
    public static ResourceLocation of(MaterialRecipeDef def) {
        return of(def.stableKey().hashCode());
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

package io.github.madoka520.ae2intelligence.parts;

import appeng.api.networking.IGrid;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 智能树宿主的共用契约：提供网格与收割暂存。实现者两个——有线编码终端部件与
 * 无线会话（2026-12-07 无线自持改造：锚点对象化后两者对处理器同构）。
 * 收割合并处理器（ExternalRecipes/ChemicalRecipes C2S）经此接口同时服务两类宿主。
 */
public interface SmartTreeHost {

    /** 宿主可达的网格（部件 = 主节点网格；无线 = 链接网络；不可达时 null） */
    @Nullable
    IGrid grid();

    /** 收割的外部机器配方暂存（产出物品 → 候选列表；会话级，不落盘） */
    Map<Item, List<RecipeTreeResolver.ExternalRecipe>> ownExternalRecipes();

    /** 收割的材料配方暂存（键空间 → 材料键 → 列表；会话级，不落盘） */
    Map<String, Map<String, List<MaterialRecipeDef>>> materialRecipes();

    /**
     * 外部配方视图（机器内配方联动并入）：树解析（检测）/配方组计数（闸门口径）/
     * 编码反查（双击/批量）三处共用。封包合成（2026-10-22 用户定稿"检测到封包合成
     * 提供的配方"）的机器内配方持有器配方按网格并入——检测到即可编码。
     */
    default Map<Item, List<RecipeTreeResolver.ExternalRecipe>> externalRecipes() {
        var own = ownExternalRecipes();
        var packaged = io.github.madoka520.ae2intelligence.compat.PackagedAutoCompat.recipes(grid());
        if (packaged.isEmpty()) {
            return own;
        }
        var merged = new HashMap<>(own);
        for (var e : packaged.entrySet()) {
            merged.merge(e.getKey(), e.getValue(), (a, b) -> {
                var union = new ArrayList<>(a);
                union.addAll(b);
                return union;
            });
        }
        return merged;
    }
}

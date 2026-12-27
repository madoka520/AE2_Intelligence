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
 * 智能树宿主的共用契约：提供网格与收割暂存。实现者 = 有线编码终端部件
 * （本分支 1.20.1 不带无线终端，无线会话实现已随无线链路删除）。
 * 收割合并处理器（ExternalRecipes C2S）经此接口服务宿主。
 */
public interface SmartTreeHost {

    /** 宿主可达的网格（部件 = 主节点网格；不可达时 null） */
    @Nullable
    IGrid grid();

    /** 收割的外部机器配方暂存（产出物品 → 候选列表；会话级，不落盘） */
    Map<Item, List<RecipeTreeResolver.ExternalRecipe>> ownExternalRecipes();

    /** 收割的材料配方暂存（键空间 → 材料键 → 列表；会话级，不落盘） */
    Map<String, Map<String, List<MaterialRecipeDef>>> materialRecipes();

    /** 外部配方视图（本分支 1.20.1 不带封包合成联动，只含收割到的机器内配方） */
    default Map<Item, List<RecipeTreeResolver.ExternalRecipe>> externalRecipes() {
        return ownExternalRecipes();
    }
}

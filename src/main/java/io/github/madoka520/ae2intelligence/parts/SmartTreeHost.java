package io.github.madoka520.ae2intelligence.parts;

import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import java.util.List;
import java.util.Map;
import io.github.madoka520.ae2intelligence.network.records.ExternalRecipes;
import io.github.madoka520.ae2intelligence.network.records.ChemicalRecipes;

/**
 * 智能树宿主部件的共用契约：样板编码终端与样板管理终端都持有收割暂存并能把
 * 各自的树视图重发给玩家。收割合并处理器（ExternalRecipes/ChemicalRecipes C2S）
 * 经此接口同时服务两类部件，不各自复制一份合并逻辑。
 */
public interface SmartTreeHost {

    /** 收割的外部机器配方暂存（产出物品 → 候选列表；会话级，不落盘） */
    Map<Item, List<RecipeTreeResolver.ExternalRecipe>> externalRecipes();

    /** 收割的材料配方暂存（键空间 → 材料键 → 列表；会话级，不落盘） */
    Map<String, Map<String, List<MaterialRecipeDef>>> materialRecipes();

    /** 把本部件当前的树视图完整重发给玩家（收割合并到新内容后调用） */
    void resendTree(ServerPlayer player);
}

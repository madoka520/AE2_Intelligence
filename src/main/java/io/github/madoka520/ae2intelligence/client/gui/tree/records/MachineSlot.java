package io.github.madoka520.ae2intelligence.client.gui.tree.records;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * 配方节点里的一台可用机器（同材料组合的多台机器并列显示，点选决定用哪台）。
 * 图标/名称来自查看器（EMI/JEI）工作台位；selected = 玩家已选用（按机器选择记忆）；
 * key = 机器选择键（配方槽 = 配方 id，工作台位槽 = 机器物品 id）。
 */
public record MachineSlot(ResourceLocation recipeId, String key, ItemStack icon, String name, boolean selected) {
}

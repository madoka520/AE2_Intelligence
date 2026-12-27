package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.ui.ItemSlot;
import io.github.madoka520.ae2intelligence.client.ui.owo.container.Containers;
import io.github.madoka520.ae2intelligence.client.ui.owo.container.FlowLayout;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

import java.util.List;
import java.util.function.BiFunction;

/**
 * 界面里的两个物品网格区（从 SmartTreeScreen 抽出）：
 * 网络存储网格（带搜索过滤）与玩家背包网格。
 * GridLayout（owo 官方网格容器）按 (row, column) 严格矩形排布，
 * 注意参数顺序是行在前；不足 9 的倍数时补空白格保持矩形。
 */
final class InventorySections {

    /** 工具类只放静态成员，禁止实例化 */
    private InventorySections() {
    }

    /** 存储网格：按搜索框内容过滤 storageItems 后铺 9 列网格 */
    static void rebuildStorageGrid(@Nullable FlowLayout storageFlow, List<ItemStack> storageItems,
                                   String filterText,
                                   BiFunction<ItemStack, String, ItemSlot> slotFactory) {
        if (storageFlow == null) {
            return;
        }
        storageFlow.clearChildren();
        String filter = filterText.trim().toLowerCase();
        var slots = new java.util.ArrayList<ItemSlot>();
        for (ItemStack stack : storageItems) {
            if (!filter.isEmpty() && !stack.getHoverName().getString().toLowerCase().contains(filter)) {
                continue;
            }
            slots.add(slotFactory.apply(stack, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()));
        }
        int cols = 9;
        int rows = Math.max(1, (slots.size() + cols - 1) / cols);
        var grid = Containers.grid(Sizing.content(), Sizing.content(), rows, cols);
        // 补齐最后一行的空白格子：种类数不足 9 的倍数时也渲染成完整矩形
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int i = r * cols + c;
                grid.child(i < slots.size() ? slots.get(i) : slotFactory.apply(ItemStack.EMPTY, null), r, c);
            }
        }
        storageFlow.child(grid);
    }

    /** 玩家背包网格：36 格铺 9 列 × 4 行 */
    static void rebuildPlayerInventory(@Nullable FlowLayout playerInvFlow,
                                       BiFunction<ItemStack, String, ItemSlot> slotFactory) {
        var player = Minecraft.getInstance().player;
        if (player == null || playerInvFlow == null) {
            return;
        }
        playerInvFlow.clearChildren();
        var inv = player.getInventory();
        int cols = 9;
        var grid = Containers.grid(Sizing.content(), Sizing.content(), 4, cols);
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            grid.child(slotFactory.apply(stack, stack.isEmpty() ? null
                            : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()),
                    i / cols, i % cols);
        }
        playerInvFlow.child(grid);
    }

}

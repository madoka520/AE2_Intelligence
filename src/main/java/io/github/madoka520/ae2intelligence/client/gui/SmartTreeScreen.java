package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.container.SmartTreeMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 智能合成树浏览界面（阶段 B 朴素版）。
 * <p>
 * 左上角为目标物品槽（放入物品即展开树）；点击任意节点切换"截断"，
 * 截断节点以下的子树不再生成样板（金色标记）。后续再换 AE2 皮肤与交互打磨。
 */
public class SmartTreeScreen extends AbstractContainerScreen<SmartTreeMenu> {

    private record Row(int depth, ItemStack stack, @Nullable ResourceLocation recipeId, boolean truncated) {
    }

    private static final int TREE_X = 30;
    private static final int TREE_Y = 26;
    private static final int TREE_W = 200;
    private static final int TREE_H = 140;
    private static final int ROW_H = 18;

    private final List<Row> rows = new ArrayList<>();
    private String parsedData = "";
    private int scrollOffset;

    public SmartTreeScreen(SmartTreeMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = 244;
        this.imageHeight = 180;
        this.inventoryLabelY = -1000; // 不显示玩家背包标签
    }

    @Override
    protected void init() {
        super.init();
        this.scrollOffset = 0;
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        if (!this.menu.treeData.equals(this.parsedData)) {
            this.parseRows();
        }
        this.renderTree(guiGraphics, mouseX, mouseY);
        this.renderTooltip(guiGraphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {
        guiGraphics.fill(this.leftPos, this.topPos,
                this.leftPos + this.imageWidth, this.topPos + this.imageHeight, 0xFF37_3737);
        guiGraphics.fill(this.leftPos, this.topPos,
                this.leftPos + this.imageWidth, this.topPos + 12, 0xFF1E_1E1E);
        guiGraphics.renderOutline(this.leftPos, this.topPos,
                this.leftPos + this.imageWidth, this.topPos + this.imageHeight, 0xFF82_8282);
    }

    @Override
    protected void renderLabels(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        guiGraphics.drawString(this.font, "Smart Pattern Tree",
                28, 5, 0xE2A3E3, false);
    }

    private void parseRows() {
        this.parsedData = this.menu.treeData;
        this.rows.clear();
        for (String line : this.parsedData.split("\n")) {
            if (line.isBlank()) {
                continue;
            }
            String[] parts = line.split(";");
            if (parts.length < 4) {
                continue;
            }
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(parts[1]));
            ResourceLocation recipeId = parts[2].equals("-") ? null : ResourceLocation.parse(parts[2]);
            this.rows.add(new Row(Integer.parseInt(parts[0]), new ItemStack(item), recipeId, parts[3].equals("1")));
        }
    }

    private void renderTree(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        int baseX = this.leftPos + TREE_X;
        int baseY = this.topPos + TREE_Y;

        // 树区域背景与裁剪提示
        guiGraphics.fill(this.leftPos + TREE_X - 4, baseY - 4,
                this.leftPos + TREE_X + TREE_W, baseY + TREE_H, 0xFF26_2626);

        if (this.rows.isEmpty()) {
            guiGraphics.drawCenteredString(this.font, "放入目标物品以展开合成树",
                    this.leftPos + this.imageWidth / 2, baseY + TREE_H / 2 - 4, 0x9BF0F6);
            return;
        }

        int visible = TREE_H / ROW_H;
        this.scrollOffset = Math.max(0, Math.min(this.scrollOffset, this.rows.size() - visible));
        for (int i = 0; i < visible && this.scrollOffset + i < this.rows.size(); i++) {
            Row row = this.rows.get(this.scrollOffset + i);
            int y = baseY + i * ROW_H;
            int x = baseX + row.depth * 8;

            boolean hovered = isInside(mouseX, mouseY, x, y);
            if (hovered) {
                guiGraphics.fill(x - 2, y - 2, x + TREE_W - row.depth * 8, y + 17, 0x405A479E);
            }
            guiGraphics.renderItem(row.stack, x, y);
            var name = row.stack.getHoverName().copy();
            if (row.truncated) {
                name.append(" §6[截断]");
            } else if (row.recipeId == null) {
                name.append(" §7(原材料)");
            }
            guiGraphics.drawString(this.font, name, x + 20, y + 4,
                    row.depth == 0 ? 0x9BF0F6 : 0xFFFFFF, false);
        }
    }

    private boolean isInside(int mouseX, int mouseY, int x, int y) {
        return mouseX >= x && mouseX < x + TREE_W && mouseY >= y && mouseY < y + ROW_H;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        Row hit = hitTest(mouseX, mouseY);
        if (hit != null) {
            this.menu.toggleTruncationClient(hit.stack);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        this.scrollOffset = Math.max(0, this.scrollOffset - (int) Math.signum(scrollY));
        return true;
    }

    @Nullable
    private Row hitTest(double mouseX, double mouseY) {
        int baseX = this.leftPos + TREE_X;
        int baseY = this.topPos + TREE_Y;
        int visible = TREE_H / ROW_H;
        for (int i = 0; i < visible && this.scrollOffset + i < this.rows.size(); i++) {
            Row row = this.rows.get(this.scrollOffset + i);
            int y = baseY + i * ROW_H;
            if (isInside((int) mouseX, (int) mouseY, baseX, y)) {
                return row;
            }
        }
        return null;
    }
}

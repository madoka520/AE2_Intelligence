package io.github.madoka520.ae2intelligence.client.gui;

import appeng.client.gui.me.items.PatternEncodingTermScreen;
import appeng.client.gui.style.ScreenStyle;
import io.github.madoka520.ae2intelligence.container.SmartTreeMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 智能样板编码终端界面（阶段 B v2）。
 * <p>
 * 继承 AE2 样板编码终端界面：顶部 ME 存储网格（浏览/拿取/搜索）与编码区全部保留，
 * 右侧附加合成树面板：手持物品点击目标框设为目标，点击节点切换截断。
 */
public class SmartTreeScreen extends PatternEncodingTermScreen<SmartTreeMenu> {

    private record Row(int depth, ItemStack stack, @Nullable ResourceLocation recipeId, boolean truncated) {
    }

    private static final int PANEL_W = 122;
    private static final int ROW_H = 18;
    private static final int TARGET_BOX = 18;

    private final List<Row> rows = new ArrayList<>();
    private String parsedData = "";
    private String parsedTarget = "";
    private int scrollOffset;

    private int panelX() {
        return this.leftPos + this.imageWidth + 4;
    }

    private int panelY() {
        return this.topPos;
    }

    public SmartTreeScreen(SmartTreeMenu menu, Inventory playerInventory, Component title, ScreenStyle style) {
        super(menu, playerInventory, title, style);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        this.parseIfNeeded();
        this.renderPanel(guiGraphics, mouseX, mouseY);
        this.renderTooltip(guiGraphics, mouseX, mouseY);
    }

    private void parseIfNeeded() {
        if (!this.menu.treeData.equals(this.parsedData) || !this.menu.targetData.equals(this.parsedTarget)) {
            this.parsedData = this.menu.treeData;
            this.parsedTarget = this.menu.targetData;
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
    }

    private void renderPanel(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        int h = this.imageHeight;

        // 面板底与标题
        guiGraphics.fill(this.panelX(), this.panelY(), this.panelX() + PANEL_W, this.panelY() + h, 0xFF26_2626);
        guiGraphics.renderOutline(this.panelX(), this.panelY(), this.panelX() + PANEL_W, this.panelY() + h, 0xFF82_8282);
        guiGraphics.drawString(this.font, "合成树",
                this.panelX() + 6, this.panelY() + 5, 0xE2A3E3, false);

        // 目标框：手持物品点击即设为目标
        int boxX = this.panelX() + PANEL_W - TARGET_BOX - 6;
        int boxY = this.panelY() + 2;
        guiGraphics.fill(boxX, boxY, boxX + TARGET_BOX, boxY + TARGET_BOX, 0xFF37_3737);
        guiGraphics.renderOutline(boxX, boxY, boxX + TARGET_BOX, boxY + TARGET_BOX, 0xFF82_8282);
        if (!this.menu.targetData.isEmpty()) {
            var targetItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse(this.menu.targetData));
            guiGraphics.renderItem(new ItemStack(targetItem), boxX + 1, boxY + 1);
        } else {
            guiGraphics.drawString(this.font, "?", boxX + 6, boxY + 5, 0xFF81_8181, false);
        }

        // 树列表
        int listY = this.panelY() + 24;
        int listH = h - 28;
        int visible = listH / ROW_H;

        if (this.rows.isEmpty()) {
            guiGraphics.drawCenteredString(this.font, "手持物品点击右上框",
                    this.panelX() + PANEL_W / 2, listY + 20, 0x9BF0F6);
            guiGraphics.drawCenteredString(this.font, "设置合成树目标",
                    this.panelX() + PANEL_W / 2, listY + 32, 0x9BF0F6);
            return;
        }

        this.scrollOffset = Math.max(0, Math.min(this.scrollOffset, this.rows.size() - visible));
        for (int i = 0; i < visible && this.scrollOffset + i < this.rows.size(); i++) {
            Row row = this.rows.get(this.scrollOffset + i);
            int y = listY + i * ROW_H;
            int x = this.panelX() + 4 + Math.min(row.depth, 4) * 6;

            if (mouseX >= x && mouseX < this.panelX() + PANEL_W - 4 && mouseY >= y && mouseY < y + ROW_H) {
                guiGraphics.fill(x - 1, y - 1, this.panelX() + PANEL_W - 4, y + ROW_H - 1, 0x405A479E);
            }
            guiGraphics.renderItem(row.stack, x, y);
            var name = row.stack.getHoverName().copy();
            if (row.truncated) {
                name.append(" §6[截断]");
            } else if (row.recipeId == null) {
                name.append(" §7(原料)");
            }
            String text = this.font.plainSubstrByWidth(name.getString(), PANEL_W - 26);
            guiGraphics.drawString(this.font, text, x + 18, y + 5,
                    row.depth == 0 ? 0x9BF0F6 : 0xFFFFFF, false);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // 目标框：光标上有物品时点击 → 设为目标
        int boxX = this.panelX() + PANEL_W - TARGET_BOX - 6;
        int boxY = this.panelY() + 2;
        if (mouseX >= boxX && mouseX < boxX + TARGET_BOX && mouseY >= boxY && mouseY < boxY + TARGET_BOX) {
            ItemStack carried = this.menu.getCarried();
            if (!carried.isEmpty()) {
                this.menu.setTargetClient(carried);
                return true;
            }
        }

        // 树行：点击切换截断
        Row hit = this.hitRow(mouseX, mouseY);
        if (hit != null) {
            this.menu.toggleTruncationClient(hit.stack);
            return true;
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= this.panelX() && mouseX < this.panelX() + PANEL_W) {
            this.scrollOffset = Math.max(0, this.scrollOffset - (int) Math.signum(scrollY));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Nullable
    private Row hitRow(double mouseX, double mouseY) {
        int listY = this.panelY() + 24;
        int listH = this.imageHeight - 28;
        int visible = listH / ROW_H;
        if (mouseX < this.panelX() + 4 || mouseX >= this.panelX() + PANEL_W - 4) {
            return null;
        }
        for (int i = 0; i < visible && this.scrollOffset + i < this.rows.size(); i++) {
            int y = listY + i * ROW_H;
            if (mouseY >= y && mouseY < y + ROW_H) {
                return this.rows.get(this.scrollOffset + i);
            }
        }
        return null;
    }
}

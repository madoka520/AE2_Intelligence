package io.github.madoka520.ae2intelligence.client.gui;

import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.menu.SlotSemantic;
import appeng.menu.SlotSemantics;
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
import java.util.Set;

/**
 * 智能样板编码终端界面（阶段 B v4）。
 * <p>
 * 布局：上方为完整的 ME 终端（存储网格/搜索/玩家背包，样式直接沿用原版 ME 终端），
 * 终端背景正下方追加一块独立面板渲染合成树——不与 AE2 的动态行布局抢坐标。
 * 手持物品点击目标框设为目标，点击节点切换截断。编码槽位全部隐藏（服务端保留）。
 */
public class SmartTreeScreen extends MEStorageScreen<SmartTreeMenu> {

    private record Row(int depth, ItemStack stack, @Nullable ResourceLocation recipeId, boolean truncated) {
    }

    private static final int PANEL_H = 102; // 标题行 24 + 4 行树 + 边距
    private static final int ROW_H = 18;
    private static final int TARGET_BOX = 18;

    private static final Set<SlotSemantic> HIDDEN_SEMANTICS = Set.of(
            SlotSemantics.CRAFTING_GRID, SlotSemantics.CRAFTING_RESULT,
            SlotSemantics.BLANK_PATTERN, SlotSemantics.ENCODED_PATTERN,
            SlotSemantics.PROCESSING_INPUTS, SlotSemantics.PROCESSING_OUTPUTS,
            SlotSemantics.STONECUTTING_INPUT,
            SlotSemantics.SMITHING_TABLE_TEMPLATE, SlotSemantics.SMITHING_TABLE_BASE,
            SlotSemantics.SMITHING_TABLE_ADDITION, SlotSemantics.SMITHING_TABLE_RESULT);

    private final List<Row> rows = new ArrayList<>();
    private String parsedData = "";
    private String parsedTarget = "";
    private int scrollOffset;

    public SmartTreeScreen(SmartTreeMenu menu, Inventory playerInventory, Component title, ScreenStyle style) {
        super(menu, playerInventory, title, style);
        for (SlotSemantic semantic : HIDDEN_SEMANTICS) {
            this.setSlotsHidden(semantic, true);
        }
    }

    /** 树面板：终端背景正下方 */
    private int panelTop() {
        return this.topPos + this.imageHeight + 4;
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
            this.scrollOffset = 0;
        }
    }

    private void renderPanel(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.panelTop();
        int w = this.imageWidth;

        // 面板底与标题
        guiGraphics.fill(x, y, x + w, y + PANEL_H, 0xFF1D_1D21);
        guiGraphics.renderOutline(x, y, x + w, y + PANEL_H, 0xFF54_5460);
        guiGraphics.drawString(this.font, "合成树", x + 6, y + 5, 0xE2A3E3, false);

        // 目标框（右上）：手持物品点击设为目标
        int boxX = x + w - TARGET_BOX - 6;
        int boxY = y + 2;
        guiGraphics.fill(boxX, boxY, boxX + TARGET_BOX, boxY + TARGET_BOX, 0xFF37_3737);
        guiGraphics.renderOutline(boxX, boxY, boxX + TARGET_BOX, boxY + TARGET_BOX, 0xFF82_8282);
        if (!this.menu.targetData.isEmpty()) {
            var targetItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse(this.menu.targetData));
            guiGraphics.renderItem(new ItemStack(targetItem), boxX + 1, boxY + 1);
        } else {
            guiGraphics.drawString(this.font, "?", boxX + 6, boxY + 5, 0xFF81_8181, false);
        }

        // 树列表
        int listY = y + 24;
        int listH = y + PANEL_H - listY - 4;
        int visible = listH / ROW_H;

        if (this.rows.isEmpty()) {
            guiGraphics.drawCenteredString(this.font, "手持物品点击右上角方框设置目标",
                    x + w / 2, listY + 8, 0x9BF0F6);
            return;
        }

        this.scrollOffset = Math.max(0, Math.min(this.scrollOffset, this.rows.size() - visible));
        for (int i = 0; i < visible && this.scrollOffset + i < this.rows.size(); i++) {
            Row row = this.rows.get(this.scrollOffset + i);
            int rowY = listY + i * ROW_H;
            int rowX = x + 6 + Math.min(row.depth, 6) * 8;

            if (mouseX >= x + 2 && mouseX < x + w - 2 && mouseY >= rowY && mouseY < rowY + ROW_H) {
                guiGraphics.fill(x + 2, rowY - 1, x + w - 2, rowY + ROW_H - 1, 0x405A479E);
            }
            guiGraphics.renderItem(row.stack, rowX, rowY);
            var name = row.stack.getHoverName().copy();
            if (row.truncated) {
                name.append(" §6[截断]");
            } else if (row.recipeId == null) {
                name.append(" §7(原料)");
            }
            String text = this.font.plainSubstrByWidth(name.getString(), x + w - rowX - 26);
            guiGraphics.drawString(this.font, text, rowX + 18, rowY + 5,
                    row.depth == 0 ? 0x9BF0F6 : 0xFFFFFF, false);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int x = this.leftPos;
        int y = this.panelTop();
        int w = this.imageWidth;

        // 目标框：光标上有物品时点击 → 设为目标
        int boxX = x + w - TARGET_BOX - 6;
        int boxY = y + 2;
        if (mouseX >= boxX && mouseX < boxX + TARGET_BOX && mouseY >= boxY && mouseY < boxY + TARGET_BOX) {
            ItemStack carried = this.menu.getCarried();
            if (!carried.isEmpty()) {
                this.menu.setTargetClient(carried);
                return true;
            }
        }

        // 树行：点击切换截断
        if (mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + PANEL_H) {
            Row hit = this.hitRow(mouseX, mouseY);
            if (hit != null) {
                this.menu.toggleTruncationClient(hit.stack);
                return true;
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= this.leftPos && mouseX < this.leftPos + this.imageWidth
                && mouseY >= this.panelTop() && mouseY < this.panelTop() + PANEL_H) {
            this.scrollOffset = Math.max(0, this.scrollOffset - (int) Math.signum(scrollY));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Nullable
    private Row hitRow(double mouseX, double mouseY) {
        int x = this.leftPos;
        int listY = this.panelTop() + 24;
        int listH = this.panelTop() + PANEL_H - listY - 4;
        int visible = Math.max(1, listH / ROW_H);
        for (int i = 0; i < visible && this.scrollOffset + i < this.rows.size(); i++) {
            int rowY = listY + i * ROW_H;
            if (mouseY >= rowY && mouseY < rowY + ROW_H && mouseX >= x + 2) {
                return this.rows.get(this.scrollOffset + i);
            }
        }
        return null;
    }
}

package io.github.madoka520.ae2intelligence.client.gui;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.menu.SlotSemantic;
import appeng.menu.SlotSemantics;
import io.github.madoka520.ae2intelligence.container.SmartTreeMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 智能样板编码终端界面（阶段 B v7：整页自绘 + AEBaseScreen 底座）。
 * <p>
 * 背景与玩家背包槽位由自定义样式/纹理承担（195x222），编码槽位用 AE2 的
 * setSlotsHidden 隐藏（服务端逻辑保留，供阶段 C 批量编码）。
 * 交互：搜索框过滤树节点；从背包拿物品点击右上目标框设为目标；
 * 点击树节点切换截断；滚轮翻页；E 键关闭。
 */
public class SmartTreeScreen extends AEBaseScreen<SmartTreeMenu> {

    private record Row(int depth, ItemStack stack, @Nullable ResourceLocation recipeId, boolean truncated) {
    }

    private static final int ROW_H = 18;
    private static final int TARGET_BOX = 18;
    // 布局常量与背景纹理 smart_tree.png 一一对应
    private static final int SEARCH_X = 8, SEARCH_Y = 17, SEARCH_W = 150, SEARCH_H = 12;
    private static final int LIST_X = 5, LIST_Y = 35, LIST_R = 189, LIST_B = 124;
    private static final int TARGET_X = 169, TARGET_Y = 15;

    private final List<Row> rows = new ArrayList<>();
    private String parsedData = "";
    private String parsedTarget = "";
    private int scrollOffset;
    @Nullable
    private EditBox searchBox;

    public SmartTreeScreen(SmartTreeMenu menu, Inventory playerInventory, Component title, ScreenStyle style) {
        super(menu, playerInventory, title, style);
        for (SlotSemantic semantic : new SlotSemantic[]{
                SlotSemantics.CRAFTING_GRID, SlotSemantics.CRAFTING_RESULT,
                SlotSemantics.BLANK_PATTERN, SlotSemantics.ENCODED_PATTERN,
                SlotSemantics.PROCESSING_INPUTS, SlotSemantics.PROCESSING_OUTPUTS,
                SlotSemantics.STONECUTTING_INPUT,
                SlotSemantics.SMITHING_TABLE_TEMPLATE, SlotSemantics.SMITHING_TABLE_BASE,
                SlotSemantics.SMITHING_TABLE_ADDITION, SlotSemantics.SMITHING_TABLE_RESULT,
                SlotSemantics.TOOLBOX, SlotSemantics.VIEW_CELL, SlotSemantics.STORAGE,
                SlotSemantics.CONFIG, SlotSemantics.UPGRADE}) {
            this.setSlotsHidden(semantic, true);
        }
    }

    @Override
    protected void init() {
        super.init();
        this.scrollOffset = 0;
        this.searchBox = new EditBox(this.font, this.leftPos + SEARCH_X, this.topPos + SEARCH_Y,
                SEARCH_W, SEARCH_H, Component.translatable("gui.ae2intelligence.search"));
        this.searchBox.setMaxLength(50);
        this.searchBox.setBordered(true);
        this.addRenderableWidget(this.searchBox);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        this.parseIfNeeded();
        this.renderTree(guiGraphics, mouseX, mouseY);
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

    private List<Row> visibleRows() {
        String filter = this.searchBox == null ? "" : this.searchBox.getValue().trim().toLowerCase();
        if (filter.isEmpty()) {
            return this.rows;
        }
        List<Row> filtered = new ArrayList<>();
        for (Row row : this.rows) {
            if (row.stack.getHoverName().getString().toLowerCase().contains(filter)) {
                filtered.add(row);
            }
        }
        return filtered;
    }

    private int listTop() {
        return this.topPos + LIST_Y;
    }

    private int listBottom() {
        return this.topPos + LIST_B;
    }

    private void renderTree(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        int x = this.leftPos;

        // 目标框（右上）
        int boxX = x + TARGET_X;
        int boxY = this.topPos + TARGET_Y;
        if (!this.menu.targetData.isEmpty()) {
            var targetItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse(this.menu.targetData));
            guiGraphics.renderItem(new ItemStack(targetItem), boxX + 1, boxY + 1);
        } else {
            guiGraphics.drawString(this.font, "?", boxX + 6, boxY + 5, 0xFF37373B, false);
        }

        List<Row> shown = this.visibleRows();
        if (shown.isEmpty()) {
            guiGraphics.drawCenteredString(this.font,
                    this.rows.isEmpty() ? "从背包拿物品点击右上框设为目标" : "无匹配节点",
                    x + (LIST_X + LIST_R) / 2, this.listTop() + 8, 0x5A479E);
            return;
        }

        int listH = this.listBottom() - this.listTop();
        int visible = Math.max(1, listH / ROW_H);
        this.scrollOffset = Math.max(0, Math.min(this.scrollOffset, shown.size() - visible));
        for (int i = 0; i < visible && this.scrollOffset + i < shown.size(); i++) {
            Row row = shown.get(this.scrollOffset + i);
            int rowY = this.listTop() + i * ROW_H;
            int rowX = x + LIST_X + 3 + Math.min(row.depth, 5) * 9;

            if (mouseX >= x + LIST_X && mouseX < x + LIST_R && mouseY >= rowY && mouseY < rowY + ROW_H) {
                guiGraphics.fill(x + LIST_X, rowY, x + LIST_R, rowY + ROW_H, 0x405A479E);
            }
            guiGraphics.renderItem(row.stack, rowX, rowY + 1);
            var name = row.stack.getHoverName().copy();
            if (row.truncated) {
                name.append(" §6[截断]");
            } else if (row.recipeId == null) {
                name.append(" §7(原料)");
            }
            String text = this.font.plainSubstrByWidth(name.getString(), x + LIST_R - rowX - 6);
            guiGraphics.drawString(this.font, text, rowX + 18, rowY + 5,
                    row.depth == 0 ? 0x5A479E : 0xFFFFFF, true);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int x = this.leftPos;

        // 目标框：光标上有物品时点击 → 设为目标
        int boxX = x + TARGET_X;
        int boxY = this.topPos + TARGET_Y;
        if (mouseX >= boxX && mouseX < boxX + TARGET_BOX && mouseY >= boxY && mouseY < boxY + TARGET_BOX) {
            ItemStack carried = this.menu.getCarried();
            if (!carried.isEmpty()) {
                this.menu.setTargetClient(carried);
                return true;
            }
        }

        // 树行：点击切换截断
        if (mouseX >= x + LIST_X && mouseX < x + LIST_R
                && mouseY >= this.listTop() && mouseY < this.listBottom()) {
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
                && mouseY >= this.listTop() && mouseY < this.listBottom()) {
            this.scrollOffset = Math.max(0, this.scrollOffset - (int) Math.signum(scrollY));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // E 键：搜索框未聚焦时关闭界面
        if (keyCode == 69 // GLFW_KEY_E
                && (this.searchBox == null || !this.searchBox.isFocused())) {
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Nullable
    private Row hitRow(double mouseX, double mouseY) {
        List<Row> shown = this.visibleRows();
        int listH = this.listBottom() - this.listTop();
        int visible = Math.max(1, listH / ROW_H);
        for (int i = 0; i < visible && this.scrollOffset + i < shown.size(); i++) {
            int rowY = this.listTop() + i * ROW_H;
            if (mouseY >= rowY && mouseY < rowY + ROW_H) {
                return shown.get(this.scrollOffset + i);
            }
        }
        return null;
    }
}

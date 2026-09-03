package io.github.madoka520.ae2intelligence.client.gui;

import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.style.ScreenStyle;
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

/**
 * 智能样板编码终端界面（阶段 B v3）。
 * <p>
 * 布局：上半部分为 ME 存储网格（浏览/拿取/搜索网络物品，继承自 AE2 终端），
 * 下半部分用合成树取代原版的合成/编码区：手持物品点击目标框设为目标，
 * 点击节点切换截断（阶段 C 将在此区加"生成样板"按钮）。
 * 编码相关槽位全部隐藏（服务端逻辑保留，供批量编码使用）。
 */
public class SmartTreeScreen extends MEStorageScreen<SmartTreeMenu> {

    private record Row(int depth, ItemStack stack, @Nullable ResourceLocation recipeId, boolean truncated) {
    }

    private static final int BAND_X = 8;
    private static final int BAND_W = 179;
    private static final int BAND_TOP_FROM_BOTTOM = 184;
    private static final int BAND_BOTTOM_FROM_BOTTOM = 96;
    private static final int ROW_H = 18;
    private static final int TARGET_BOX = 18;

    private final List<Row> rows = new ArrayList<>();
    private String parsedData = "";
    private String parsedTarget = "";
    private int scrollOffset;

    public SmartTreeScreen(SmartTreeMenu menu, Inventory playerInventory, Component title, ScreenStyle style) {
        super(menu, playerInventory, title, style);
        for (var semantic : new appeng.menu.SlotSemantic[]{
                SlotSemantics.CRAFTING_GRID, SlotSemantics.CRAFTING_RESULT,
                SlotSemantics.BLANK_PATTERN, SlotSemantics.ENCODED_PATTERN,
                SlotSemantics.PROCESSING_INPUTS, SlotSemantics.PROCESSING_OUTPUTS,
                SlotSemantics.STONECUTTING_INPUT,
                SlotSemantics.SMITHING_TABLE_TEMPLATE, SlotSemantics.SMITHING_TABLE_BASE,
                SlotSemantics.SMITHING_TABLE_ADDITION, SlotSemantics.SMITHING_TABLE_RESULT}) {
            this.setSlotsHidden(semantic, true);
        }
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        this.parseIfNeeded();
        this.renderTreeBand(guiGraphics, mouseX, mouseY);
        this.renderTooltip(guiGraphics, mouseX, mouseY);
    }

    private int bandTop() {
        return this.topPos + this.imageHeight - BAND_TOP_FROM_BOTTOM;
    }

    private int bandBottom() {
        return this.topPos + this.imageHeight - BAND_BOTTOM_FROM_BOTTOM;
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

    private void renderTreeBand(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        int x = this.leftPos + BAND_X;
        int top = this.bandTop();
        int bottom = this.bandBottom();

        // 区域底色与标题
        guiGraphics.fill(x, top, x + BAND_W, bottom, 0xCC1D_1D21);
        guiGraphics.renderOutline(x, top, x + BAND_W, bottom, 0xFF54_5460);
        guiGraphics.drawString(this.font, "合成树", x + 4, top + 4, 0xE2A3E3, false);

        // 目标框（右上）：手持物品点击设为目标
        int boxX = x + BAND_W - TARGET_BOX - 4;
        int boxY = top + 2;
        guiGraphics.fill(boxX, boxY, boxX + TARGET_BOX, boxY + TARGET_BOX, 0xFF37_3737);
        guiGraphics.renderOutline(boxX, boxY, boxX + TARGET_BOX, boxY + TARGET_BOX, 0xFF82_8282);
        if (!this.menu.targetData.isEmpty()) {
            var targetItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse(this.menu.targetData));
            guiGraphics.renderItem(new ItemStack(targetItem), boxX + 1, boxY + 1);
        } else {
            guiGraphics.drawString(this.font, "?", boxX + 6, boxY + 5, 0xFF81_8181, false);
        }

        // 树列表（标题行下方）
        int listY = top + 24;
        int listH = bottom - listY - 3;
        if (listH < ROW_H) {
            return;
        }
        int visible = listH / ROW_H;

        if (this.rows.isEmpty()) {
            guiGraphics.drawCenteredString(this.font, "手持物品点击右上角方框设置目标",
                    x + BAND_W / 2, listY + 8, 0x9BF0F6);
            return;
        }

        this.scrollOffset = Math.max(0, Math.min(this.scrollOffset, this.rows.size() - visible));
        for (int i = 0; i < visible && this.scrollOffset + i < this.rows.size(); i++) {
            Row row = this.rows.get(this.scrollOffset + i);
            int y = listY + i * ROW_H;
            int rowX = x + 4 + Math.min(row.depth, 5) * 8;

            if (mouseX >= x + 2 && mouseX < x + BAND_W - 2 && mouseY >= y && mouseY < y + ROW_H) {
                guiGraphics.fill(x + 2, y - 1, x + BAND_W - 2, y + ROW_H - 1, 0x405A479E);
            }
            guiGraphics.renderItem(row.stack, rowX, y);
            var name = row.stack.getHoverName().copy();
            if (row.truncated) {
                name.append(" §6[截断]");
            } else if (row.recipeId == null) {
                name.append(" §7(原料)");
            }
            String text = this.font.plainSubstrByWidth(name.getString(), x + BAND_W - rowX - 24);
            guiGraphics.drawString(this.font, text, rowX + 18, y + 5,
                    row.depth == 0 ? 0x9BF0F6 : 0xFFFFFF, false);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int x = this.leftPos + BAND_X;
        int top = this.bandTop();
        int bottom = this.bandBottom();

        // 目标框：光标上有物品时点击 → 设为目标
        int boxX = x + BAND_W - TARGET_BOX - 4;
        int boxY = top + 2;
        if (mouseX >= boxX && mouseX < boxX + TARGET_BOX && mouseY >= boxY && mouseY < boxY + TARGET_BOX) {
            ItemStack carried = this.menu.getCarried();
            if (!carried.isEmpty()) {
                this.menu.setTargetClient(carried);
                return true;
            }
        }

        // 树行：点击切换截断
        if (mouseX >= x && mouseX < x + BAND_W && mouseY >= top && mouseY < bottom) {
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
        if (mouseX >= this.leftPos + BAND_X && mouseX < this.leftPos + BAND_X + BAND_W
                && mouseY >= this.bandTop() && mouseY < this.bandBottom()) {
            this.scrollOffset = Math.max(0, this.scrollOffset - (int) Math.signum(scrollY));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Nullable
    private Row hitRow(double mouseX, double mouseY) {
        int x = this.leftPos + BAND_X;
        int listY = this.bandTop() + 24;
        int listH = this.bandBottom() - listY - 3;
        int visible = Math.max(1, listH / ROW_H);
        for (int i = 0; i < visible && this.scrollOffset + i < this.rows.size(); i++) {
            int y = listY + i * ROW_H;
            if (mouseY >= y && mouseY < y + ROW_H && mouseX >= x + 2) {
                return this.rows.get(this.scrollOffset + i);
            }
        }
        return null;
    }
}

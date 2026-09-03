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

    // 带区几何：运行时锚定到玩家背包槽位的实际 y 坐标（不依赖样式纹理高度）。
    // 带区 = 背包上方 78px 的区域（与原版合成区同位），渲染时先铺不透明底板盖住合成区图案。
    private static final int BAND_H = 78;

    /** 树带区底部（玩家背包首槽上方 4px） */
    private int bandBottom() {
        for (var slot : this.menu.getSlots(SlotSemantics.PLAYER_INVENTORY)) {
            return this.topPos + slot.y - 4;
        }
        return this.topPos + this.imageHeight - 103; // 兜底
    }

    /** 树带区顶部 */
    private int bandTop() {
        return this.bandBottom() - BAND_H;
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
        int x = this.leftPos + 6;
        int w = this.imageWidth - 12;
        int top = this.bandTop();
        int bottom = this.bandBottom();

        // 不透明底板：盖住原版合成区的全部图案，树区自成一体
        guiGraphics.fill(this.leftPos + 2, top, this.leftPos + this.imageWidth - 2, bottom, 0xFF26_2626);
        guiGraphics.renderOutline(this.leftPos + 2, top, this.leftPos + this.imageWidth - 2, bottom, 0xFF54_5460);

        // 头部条：标题（左）+ 目标框（右）
        guiGraphics.drawString(this.font, "合成树", x, top + 5, 0xE2A3E3, false);
        int boxX = x + w - TARGET_BOX;
        int boxY = top + 1;
        guiGraphics.fill(boxX, boxY, boxX + TARGET_BOX, boxY + TARGET_BOX, 0x8037_3737);
        guiGraphics.renderOutline(boxX, boxY, boxX + TARGET_BOX, boxY + TARGET_BOX, 0xFF82_8282);
        if (!this.menu.targetData.isEmpty()) {
            var targetItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse(this.menu.targetData));
            guiGraphics.renderItem(new ItemStack(targetItem), boxX + 1, boxY + 1);
        } else {
            guiGraphics.drawString(this.font, "?", boxX + 6, boxY + 5, 0xFF81_8181, false);
        }

        // 树列表（头部条下方）
        int listY = top + 22;
        int listH = bottom - listY;
        if (listH < ROW_H) {
            return;
        }
        int visible = listH / ROW_H;

        if (this.rows.isEmpty()) {
            guiGraphics.drawCenteredString(this.font, "手持物品点击右上角方框设置目标",
                    this.leftPos + this.imageWidth / 2, listY + 4, 0x9BF0F6);
            return;
        }

        this.scrollOffset = Math.max(0, Math.min(this.scrollOffset, this.rows.size() - visible));
        for (int i = 0; i < visible && this.scrollOffset + i < this.rows.size(); i++) {
            Row row = this.rows.get(this.scrollOffset + i);
            int rowY = listY + i * ROW_H;
            int rowX = x + Math.min(row.depth, 6) * 8;

            if (mouseX >= x - 2 && mouseX < x + w && mouseY >= rowY && mouseY < rowY + ROW_H) {
                guiGraphics.fill(x - 2, rowY, x + w, rowY + ROW_H, 0x405A479E);
            }
            guiGraphics.renderItem(row.stack, rowX, rowY);
            var name = row.stack.getHoverName().copy();
            if (row.truncated) {
                name.append(" §6[截断]");
            } else if (row.recipeId == null) {
                name.append(" §7(原料)");
            }
            String text = this.font.plainSubstrByWidth(name.getString(), this.leftPos + this.imageWidth - 8 - rowX - 20);
            guiGraphics.drawString(this.font, text, rowX + 18, rowY + 5,
                    row.depth == 0 ? 0x9BF0F6 : 0xFFFFFF, false);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int x = this.leftPos + 6;
        int w = this.imageWidth - 12;
        int top = this.bandTop();
        int bottom = this.bandBottom();

        // 目标框：光标上有物品时点击 → 设为目标
        int boxX = x + w - TARGET_BOX;
        int boxY = top + 1;
        if (mouseX >= boxX && mouseX < boxX + TARGET_BOX && mouseY >= boxY && mouseY < boxY + TARGET_BOX) {
            ItemStack carried = this.menu.getCarried();
            if (!carried.isEmpty()) {
                this.menu.setTargetClient(carried);
                return true;
            }
        }

        // 树行：点击切换截断
        if (mouseX >= x && mouseX < x + w && mouseY >= top && mouseY < bottom) {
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
                && mouseY >= this.bandTop() && mouseY < this.bandBottom()) {
            this.scrollOffset = Math.max(0, this.scrollOffset - (int) Math.signum(scrollY));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Nullable
    private Row hitRow(double mouseX, double mouseY) {
        int x = this.leftPos + 6;
        int listY = this.bandTop() + 22;
        int listH = this.bandBottom() - listY;
        int visible = Math.max(1, listH / ROW_H);
        for (int i = 0; i < visible && this.scrollOffset + i < this.rows.size(); i++) {
            int rowY = listY + i * ROW_H;
            if (mouseY >= rowY && mouseY < rowY + ROW_H && mouseX >= x - 2) {
                return this.rows.get(this.scrollOffset + i);
            }
        }
        return null;
    }
}

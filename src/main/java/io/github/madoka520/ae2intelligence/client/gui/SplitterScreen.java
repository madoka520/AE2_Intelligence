package io.github.madoka520.ae2intelligence.client.gui;

import appeng.util.ReadableNumberConverter;
import io.github.madoka520.ae2intelligence.client.ui.HoloButton;
import io.github.madoka520.ae2intelligence.client.ui.HoloPanelDecor;
import io.github.madoka520.ae2intelligence.client.ui.PixelShapes;
import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.menu.SplitterMenu;
import io.github.madoka520.ae2intelligence.network.records.SetSplitterConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 动态存储分流器界面（vanilla 容器屏 + 全息面板观感，同样板缓存屏范式）：
 * 两格元件仓（普通=绿框/批量=橙框，各带元件状态灯）、分流阈值与挂载优先级的
 * 步进按钮、玩家背包。按钮按下即本地乐观更新（DataSlot 客户端直写）+ C2S 应用，
 * 服务端钳幅后经容器同步回推权威值。
 */
public class SplitterScreen extends AbstractContainerScreen<SplitterMenu> {

    /** 面板尺寸（菜单槽位坐标与之对齐） */
    public static final int PANEL_W = 176;
    public static final int PANEL_H = 238;

    /** 元件仓标签行/状态灯坐标（面板坐标） */
    private static final int BAY_LABEL_Y = 18;
    private static final int LED_OFF_X = 20;
    private static final int LED_OFF_Y = 3;
    private static final int LED_SIZE = 4;

    /** 配置区坐标（面板坐标） */
    private static final int THRESHOLD_LABEL_Y = 58;
    private static final int THRESHOLD_BTN_Y = 68;
    private static final int PRIORITY_LABEL_Y = 94;
    private static final int PRIORITY_BTN_Y = 104;
    private static final int HINT_Y = 124;
    private static final int DIVIDER_Y = 52;

    /** 本屏专属的全息装饰实例（vanilla 屏无 owo Surface 通道，renderBg 直调实例 paint） */
    private final HoloPanelDecor holoDecor = HoloPanelDecor.holo();

    public SplitterScreen(SplitterMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = PANEL_W;
        this.imageHeight = PANEL_H;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelX = 8;
        this.inventoryLabelY = SplitterMenu.PLAYER_INV_Y - 9;
    }

    /** 步进按钮组：阈值 ±1/±10/±100，优先级 ±1/±10（左侧负右侧正，中间留空） */
    @Override
    protected void init() {
        super.init();
        int x = this.leftPos;
        int y = this.topPos;
        int[][] thresholdButtons = {{30, -100}, {22, -10}, {16, -1}, {16, 1}, {22, 10}, {30, 100}};
        int bx = 8;
        for (int[] spec : thresholdButtons) {
            int width = spec[0];
            int delta = spec[1];
            this.addRenderableWidget(new HoloButton(x + bx, y + THRESHOLD_BTN_Y, width, 16,
                    Component.literal((delta > 0 ? "+" : "") + delta),
                    () -> this.adjust((long) delta, 0)));
            bx += width + 2;
        }
        int[][] priorityButtons = {{22, -10}, {16, -1}, {16, 1}, {22, 10}};
        bx = 8;
        for (int[] spec : priorityButtons) {
            int width = spec[0];
            int delta = spec[1];
            this.addRenderableWidget(new HoloButton(x + bx, y + PRIORITY_BTN_Y, width, 16,
                    Component.literal((delta > 0 ? "+" : "") + delta),
                    () -> this.adjust(0, delta)));
            bx += width + 2;
        }
    }

    /** 应用调整：本地乐观更新（下一次服务端同步覆盖为权威值）+ C2S 应用 */
    private void adjust(long thresholdDelta, int priorityDelta) {
        long newThreshold = Math.max(1, Math.min(this.menu.threshold() + thresholdDelta, 1_000_000_000L));
        int newPriority = Math.max(-9999, Math.min(this.menu.priority() + priorityDelta, 9999));
        this.menu.clientSetConfig(newThreshold, newPriority);
        PacketDistributor.sendToServer(new SetSplitterConfig(newThreshold, newPriority));
    }

    /** 全屏暗化渐变打底 + 全息装饰鼠标喂入，其余交超类并补自定义 tooltip */
    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fillGradient(0, 0, this.width, this.height, UiStyle.SCREEN_BG_TOP, UiStyle.SCREEN_BG_BOTTOM);
        HoloPanelDecor.mouse(mouseX, mouseY);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        this.renderTooltip(guiGraphics, mouseX, mouseY);
    }

    /** 自绘面板：底色+描边、全息网格、分隔线、元件仓状态色框（普通绿/批量橙）、玩家格灰框、元件状态灯 */
    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        guiGraphics.fill(x, y, x + this.imageWidth, y + this.imageHeight, UiStyle.PANEL_BG);
        PixelShapes.outline(guiGraphics, x, y, this.imageWidth, this.imageHeight, UiStyle.PANEL_BORDER);
        this.holoDecor.paint(guiGraphics, x, y, this.imageWidth, this.imageHeight);
        guiGraphics.fill(x + 8, y + DIVIDER_Y, x + this.imageWidth - 8, y + DIVIDER_Y + 1, UiStyle.LINE);
        for (Slot slot : this.menu.slots) {
            int frameColor;
            if (slot.index == 0) {
                frameColor = UiStyle.PATTERN;          // 普通仓 = 样板绿
            } else if (slot.index == 1) {
                frameColor = UiStyle.MULTI_RECIPE_MARK; // 批量仓 = 橙
            } else {
                frameColor = UiStyle.RAW;               // 玩家格 = 原料灰
            }
            guiGraphics.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17,
                    (frameColor & 0x00FFFFFF) | UiStyle.STATUS_ALPHA);
            PixelShapes.outline(guiGraphics, x + slot.x - 1, y + slot.y - 1, 18, 18, frameColor);
        }
        // 元件状态灯（驱动器同款语义：无元件灰/空绿/有料蓝/类型满橙/满红）
        for (int slot = 0; slot < SplitterMenu.CELL_SLOTS; slot++) {
            var state = this.menu.cellStatus(slot);
            int lx = x + SplitterMenu.CELL_SLOT_X[slot] + LED_OFF_X;
            int ly = y + SplitterMenu.CELL_SLOT_Y + LED_OFF_Y;
            int color = state == appeng.api.storage.cells.CellState.ABSENT
                    ? 0xFF3A3F4A : state.getStateColor();
            guiGraphics.fill(lx, ly, lx + LED_SIZE, ly + LED_SIZE, 0xFF000000 | color);
        }
    }

    /** 标签与数值（阈值/优先级数值右对齐面板右缘，超宽走 AE2 缩写） */
    @Override
    protected void renderLabels(GuiGraphics guiGraphics, int x, int y) {
        guiGraphics.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, UiStyle.FLUIX, false);
        guiGraphics.drawString(this.font, this.playerInventoryTitle,
                this.inventoryLabelX, this.inventoryLabelY, UiStyle.DIM_TEXT, false);
        guiGraphics.drawString(this.font,
                Component.translatable("gui.ae2intelligence.storage_splitter.normal"),
                SplitterMenu.CELL_SLOT_X[0], BAY_LABEL_Y, UiStyle.PATTERN, false);
        guiGraphics.drawString(this.font,
                Component.translatable("gui.ae2intelligence.storage_splitter.bulk"),
                SplitterMenu.CELL_SLOT_X[1], BAY_LABEL_Y, UiStyle.MULTI_RECIPE_MARK, false);
        guiGraphics.drawString(this.font,
                Component.translatable("gui.ae2intelligence.storage_splitter.threshold"),
                8, THRESHOLD_LABEL_Y, UiStyle.DIM_TEXT, false);
        guiGraphics.drawString(this.font,
                Component.translatable("gui.ae2intelligence.storage_splitter.priority"),
                8, PRIORITY_LABEL_Y, UiStyle.DIM_TEXT, false);
        drawRight(guiGraphics, thresholdText(), this.imageWidth - 8, THRESHOLD_LABEL_Y, UiStyle.FLUIX);
        drawRight(guiGraphics, String.valueOf(this.menu.priority()), this.imageWidth - 8, PRIORITY_LABEL_Y, UiStyle.FLUIX);
        guiGraphics.drawString(this.font,
                Component.translatable("gui.ae2intelligence.storage_splitter.hint_below"),
                8, HINT_Y, UiStyle.DIM_TEXT, false);
        guiGraphics.drawString(this.font,
                Component.translatable("gui.ae2intelligence.storage_splitter.hint_at"),
                8, HINT_Y + 11, UiStyle.DIM_TEXT, false);
    }

    /** 阈值数值：原数能放下显原数，超宽走 AE2 终端同款 K/M 缩写 */
    private String thresholdText() {
        long value = this.menu.threshold();
        String raw = String.valueOf(value);
        return this.font.width(raw) > 40
                ? ReadableNumberConverter.format(value, 4) : raw;
    }

    /** 右对齐画一行文字 */
    private void drawRight(GuiGraphics guiGraphics, String text, int rightX, int y, int color) {
        guiGraphics.drawString(this.font, text, rightX - this.font.width(text), y, color, false);
    }

    /** 元件状态灯悬停提示（状态语义一行）；其余位置走超类（槽位 tooltip） */
    @Override
    protected void renderTooltip(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        for (int slot = 0; slot < SplitterMenu.CELL_SLOTS; slot++) {
            int lx = this.leftPos + SplitterMenu.CELL_SLOT_X[slot] + LED_OFF_X;
            int ly = this.topPos + SplitterMenu.CELL_SLOT_Y + LED_OFF_Y;
            if (mouseX >= lx - 2 && mouseX < lx + LED_SIZE + 2
                    && mouseY >= ly - 2 && mouseY < ly + LED_SIZE + 2) {
                var state = this.menu.cellStatus(slot);
                guiGraphics.renderTooltip(this.font, Component.translatable(
                        "gui.ae2intelligence.storage_splitter.status." + state.name().toLowerCase(java.util.Locale.ROOT)),
                        mouseX, mouseY);
                return;
            }
        }
        super.renderTooltip(guiGraphics, mouseX, mouseY);
    }
}

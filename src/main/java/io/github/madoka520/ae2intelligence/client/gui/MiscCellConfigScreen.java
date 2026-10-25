package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.cell.MiscCellInventory;
import io.github.madoka520.ae2intelligence.client.ui.HoloButton;
import io.github.madoka520.ae2intelligence.client.ui.HoloPanelDecor;
import io.github.madoka520.ae2intelligence.client.ui.PixelShapes;
import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.network.records.OpenMiscCellConfig;
import io.github.madoka520.ae2intelligence.network.records.SetMiscCellThreshold;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 杂物存储元件的阈值配置界面（手持元件右键打开；纯屏幕无容器）：
 * 阈值 ±1/±10/±100 步进（本地乐观更新 + C2S 应用到手中元件），已存类型数展示，
 * 全息面板观感同样板缓存屏。Esc/E 关闭。
 */
public class MiscCellConfigScreen extends Screen {

    /** 面板尺寸 */
    private static final int PANEL_W = 176;
    private static final int PANEL_H = 132;
    /** 配置区坐标（面板内） */
    private static final int THRESHOLD_LABEL_Y = 20;
    private static final int THRESHOLD_BTN_Y = 32;
    private static final int HINT_Y = 62;
    private static final int TYPES_Y = 100;

    private final HoloPanelDecor holoDecor = HoloPanelDecor.holo();
    /** 阈值本地值（按钮即点即显；服务端应用后无需回读——下一次右键看到的就是新值） */
    private int threshold;
    private final int storedTypes;

    private MiscCellConfigScreen(int threshold, int storedTypes) {
        super(Component.translatable("gui.ae2intelligence.misc_cell"));
        this.threshold = threshold;
        this.storedTypes = storedTypes;
    }

    /** S2C 开屏入口 */
    public static void open(OpenMiscCellConfig payload) {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        minecraft.setScreen(new MiscCellConfigScreen(
                Math.max(1, payload.threshold()), Math.max(0, payload.storedTypes())));
    }

    /** 阈值步进按钮组：±1/±10/±100（左负右正） */
    @Override
    protected void init() {
        super.init();
        int x = (this.width - PANEL_W) / 2;
        int y = (this.height - PANEL_H) / 2;
        int[][] buttons = {{30, -100}, {22, -10}, {16, -1}, {16, 1}, {22, 10}, {30, 100}};
        int bx = 8;
        for (int[] spec : buttons) {
            int width = spec[0];
            int delta = spec[1];
            this.addRenderableWidget(new HoloButton(x + bx, y + THRESHOLD_BTN_Y, width, 16,
                    Component.literal((delta > 0 ? "+" : "") + delta), () -> this.adjust(delta)));
            bx += width + 2;
        }
    }

    /** 调整阈值：本地夹幅即时显示 + C2S 应用到手中元件 */
    private void adjust(int delta) {
        this.threshold = (int) Math.max(1, Math.min(this.threshold + (long) delta, 1_000_000_000L));
        PacketDistributor.sendToServer(new SetMiscCellThreshold(this.threshold));
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fillGradient(0, 0, this.width, this.height, UiStyle.SCREEN_BG_TOP, UiStyle.SCREEN_BG_BOTTOM);
        HoloPanelDecor.mouse(mouseX, mouseY);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        int x = (this.width - PANEL_W) / 2;
        int y = (this.height - PANEL_H) / 2;
        // 标题
        guiGraphics.drawString(this.font, this.title, x + 8, y + 7, UiStyle.FLUIX, false);
        // 阈值标签 + 数值（右对齐）
        guiGraphics.drawString(this.font,
                Component.translatable("gui.ae2intelligence.misc_cell.threshold"),
                x + 8, y + THRESHOLD_LABEL_Y, UiStyle.DIM_TEXT, false);
        String value = MiscCellInventory.formatAmount(this.threshold);
        guiGraphics.drawString(this.font, value, x + PANEL_W - 8 - this.font.width(value),
                y + THRESHOLD_LABEL_Y, UiStyle.FLUIX, false);
        // 规则两行 + 类型数
        guiGraphics.drawString(this.font,
                Component.translatable("gui.ae2intelligence.misc_cell.tip_rule_new"),
                x + 8, y + HINT_Y, UiStyle.DIM_TEXT, false);
        guiGraphics.drawString(this.font,
                Component.translatable("gui.ae2intelligence.misc_cell.tip_rule_io"),
                x + 8, y + HINT_Y + 11, UiStyle.DIM_TEXT, false);
        // 字节/类型用量（手持元件客户端直读——开屏后玩家改了手里拿的东西就显示当前手持的）
        var player = this.minecraft != null ? this.minecraft.player : null;
        if (player != null) {
            var held = player.getMainHandItem();
            if (held.getItem() instanceof io.github.madoka520.ae2intelligence.item.MiscStorageCellItem) {
                guiGraphics.drawString(this.font,
                        Component.translatable("gui.ae2intelligence.misc_cell.bytes_used",
                                MiscCellInventory.formatAmount(
                                        io.github.madoka520.ae2intelligence.item.MiscStorageCellItem.usedBytesOf(held)),
                                MiscCellInventory.formatAmount(MiscCellInventory.TOTAL_BYTES)),
                        x + 8, y + TYPES_Y, UiStyle.DIM_TEXT, false);
            }
        }
        guiGraphics.drawString(this.font,
                Component.translatable("gui.ae2intelligence.misc_cell.stored_types",
                        MiscCellInventory.formatAmount(this.storedTypes),
                        MiscCellInventory.formatAmount(MiscCellInventory.TOTAL_TYPES)),
                x + 8, y + TYPES_Y + 11, UiStyle.PATTERN, false);
    }

    /** 自绘面板底（按钮等控件由超类绘制） */
    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);
        int x = (this.width - PANEL_W) / 2;
        int y = (this.height - PANEL_H) / 2;
        guiGraphics.fill(x, y, x + PANEL_W, y + PANEL_H, UiStyle.PANEL_BG);
        PixelShapes.outline(guiGraphics, x, y, PANEL_W, PANEL_H, UiStyle.PANEL_BORDER);
        this.holoDecor.paint(guiGraphics, x, y, PANEL_W, PANEL_H);
    }

    /** E 键同 Esc 关闭 */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (super.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (this.minecraft.options.keyInventory.matches(keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

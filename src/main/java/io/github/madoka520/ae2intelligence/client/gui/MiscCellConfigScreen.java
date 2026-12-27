package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.cell.MiscCellInventory;
import io.github.madoka520.ae2intelligence.client.ui.HoloButton;
import io.github.madoka520.ae2intelligence.client.ui.HoloPanelDecor;
import io.github.madoka520.ae2intelligence.client.ui.PixelShapes;
import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.network.records.OpenMiscCellConfig;
import io.github.madoka520.ae2intelligence.network.records.SetMiscCellThreshold;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import io.github.madoka520.ae2intelligence.network.PacketDistributor;

/**
 * 智能物品存储元件的阈值配置界面（手持元件右键打开；纯屏幕无容器）：
 * 数值输入框（回车应用，服务端钳幅回推）+ ±1/±10/±100/±1000 步进两行
 * （左负右正），字节/类型用量展示。使用说明在 AE2 指南页（tooltip 不写）。
 * Esc/E 关闭（输入框聚焦时 E 正常打字）。
 */
public class MiscCellConfigScreen extends Screen {

    /** 面板尺寸 */
    private static final int PANEL_W = 176;
    private static final int PANEL_H = 140;
    /** 配置区坐标（面板内） */
    private static final int LABEL_Y = 18;
    private static final int INPUT_Y = 30;
    private static final int BTN_ROW1_Y = 52;
    private static final int BTN_ROW2_Y = 70;
    private static final int DIVIDER_Y = 90;
    private static final int STATS_Y = 96;

    private final HoloPanelDecor holoDecor = HoloPanelDecor.holo();
    /** 阈值本地值（按钮/输入框即改即显；C2S 应用到手中元件） */
    private int threshold;
    private EditBox input;

    private MiscCellConfigScreen(int threshold) {
        super(Component.translatable("gui.ae2intelligence.misc_cell"));
        this.threshold = Math.max(0, threshold);
    }

    /** S2C 开屏入口 */
    public static void open(OpenMiscCellConfig payload) {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        minecraft.setScreen(new MiscCellConfigScreen(payload.threshold()));
    }

    /** 输入框 + 步进按钮两行（上负下正，档位 ±1/±10/±100/±1000）——恒可用（钳幅见 apply） */
    @Override
    protected void init() {
        super.init();
        int x = (this.width - PANEL_W) / 2;
        int y = (this.height - PANEL_H) / 2;
        this.input = new EditBox(this.font, x + 44, y + INPUT_Y, 88, 16,
                Component.translatable("gui.ae2intelligence.misc_cell.threshold"));
        this.input.setMaxLength(10);
        this.input.setValue(String.valueOf(this.threshold));
        this.input.setHint(Component.translatable("gui.ae2intelligence.misc_cell.input_hint"));
        this.input.setFilter(text -> text.isEmpty()
                || (text.length() <= 10 && text.chars().allMatch(Character::isDigit)));
        this.addRenderableWidget(this.input);
        int[][] negatives = {{38, -1000}, {32, -100}, {26, -10}, {20, -1}};
        int bx = 8;
        for (int[] spec : negatives) {
            this.addRenderableWidget(new HoloButton(x + bx, y + BTN_ROW1_Y, spec[0], 16,
                    Component.literal(String.valueOf(spec[1])), () -> this.adjust(spec[1])));
            bx += spec[0] + 2;
        }
        int[][] positives = {{20, 1}, {26, 10}, {32, 100}, {38, 1000}};
        bx = 8;
        for (int[] spec : positives) {
            this.addRenderableWidget(new HoloButton(x + bx, y + BTN_ROW2_Y, spec[0], 16,
                    Component.literal("+" + spec[1]), () -> this.adjust(spec[1])));
            bx += spec[0] + 2;
        }
    }

    /** 当前手持元件的钳幅上限（与服务端 maxLimitOf 同口径；不再手持智能元件时退十亿硬顶）。
     *  2026-12-01 用户实锤：本地钳幅此前写死十亿硬顶，超过 maxLimit 的值界面照常往上加、
     *  服务端静默钳回且无回显——既看不到上限又会被误导。现在本地直接钳到 maxLimit（数字
     *  到顶即停），用量区同步显示上限数据行。 */
    private long currentMaxLimit() {
        var player = this.minecraft != null ? this.minecraft.player : null;
        if (player != null
                && player.getMainHandItem().getItem() instanceof io.github.madoka520.ae2intelligence.item.SmartStorageCellItem) {
            return io.github.madoka520.ae2intelligence.item.SmartStorageCellItem
                    .maxLimitOf(player.getMainHandItem());
        }
        return 1_000_000_000L;
    }

    /** 步进按钮：本地夹幅即时显示（同步刷新输入框）+ C2S 应用到手中元件 */
    private void adjust(int delta) {
        this.apply((int) Math.max(0L, Math.min(this.threshold + (long) delta, this.currentMaxLimit())));
    }

    /** 应用阈值：更新本地值与输入框并发 C2S（服务端权威钳幅同口径，双保险） */
    private void apply(int value) {
        this.threshold = (int) Math.max(0L, Math.min((long) value, this.currentMaxLimit()));
        this.input.setValue(String.valueOf(this.threshold));
        PacketDistributor.sendToServer(new SetMiscCellThreshold(this.threshold));
    }

    /** 回车提交输入框（解析失败保持原值）；输入框聚焦时 E 键不关屏 */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER
                || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
            if (this.getFocused() == this.input) {
                this.apply(parseIntOrCurrent(this.input.getValue()));
                return true;
            }
        }
        if (super.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (this.minecraft.options.keyInventory.matches(keyCode, scanCode)
                && this.getFocused() != this.input) {
            this.onClose();
            return true;
        }
        return false;
    }

    /** 解析输入框数字（空/非法回退当前值），钳幅 [0, 手持元件上限] */
    private int parseIntOrCurrent(String text) {
        try {
            long parsed = Long.parseLong(text);
            return (int) Math.max(0, Math.min(parsed, this.currentMaxLimit()));
        } catch (NumberFormatException ignored) {
            return this.threshold;
        }
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fillGradient(0, 0, this.width, this.height, UiStyle.screenBgTop(), UiStyle.screenBgBottom());
        HoloPanelDecor.mouse(mouseX, mouseY);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        int x = (this.width - PANEL_W) / 2;
        int y = (this.height - PANEL_H) / 2;
        guiGraphics.drawString(this.font, this.title, x + 8, y + 7, UiStyle.flux(), false);
        guiGraphics.drawString(this.font,
                Component.translatable("gui.ae2intelligence.misc_cell.threshold"),
                x + 8, y + LABEL_Y, UiStyle.dimText(), false);
        // 字节/类型用量：与 AE2 元件 tooltip 同款助手（同文案/比率配色），总量按手持元件档位取；
        // 开屏后玩家改了手里拿的东西就显示当前手持的（不再手持智能元件则跳过）
        var player = this.minecraft != null ? this.minecraft.player : null;
        if (player != null) {
            var held = player.getMainHandItem();
            if (held.getItem() instanceof io.github.madoka520.ae2intelligence.item.SmartStorageCellItem cell) {
                guiGraphics.drawString(this.font,
                        appeng.core.localization.Tooltips.bytesUsed(
                                io.github.madoka520.ae2intelligence.item.SmartStorageCellItem.usedBytesOf(held),
                                cell.totalBytes()),
                        x + 8, y + STATS_Y, UiStyle.dimText(), false);
                guiGraphics.drawString(this.font,
                        appeng.core.localization.Tooltips.typesUsed(
                                io.github.madoka520.ae2intelligence.item.SmartStorageCellItem.typeCountOf(held),
                                io.github.madoka520.ae2intelligence.item.SmartStorageCellItem.typeCapOf(held)),
                        x + 8, y + STATS_Y + 11, UiStyle.dimText(), false);
                // 钳幅上限数据行（与服务端 maxLimitOf 同口径——步进/输入的数字就钳在这）
                guiGraphics.drawString(this.font,
                        Component.translatable("gui.ae2intelligence.misc_cell.max_limit",
                                MiscCellInventory.formatAmount(this.currentMaxLimit())),
                        x + 8, y + STATS_Y + 22, UiStyle.dimText(), false);
            }
        }
    }

    /** 自绘面板底（按钮/输入框等控件由超类绘制） */
    /** 1.20.1 的 renderBackground 只有 GuiGraphics 单参（1.20.2+ 才加鼠标/刻参数） */
    @Override
    public void renderBackground(GuiGraphics guiGraphics) {
        super.renderBackground(guiGraphics);
        int x = (this.width - PANEL_W) / 2;
        int y = (this.height - PANEL_H) / 2;
        guiGraphics.fill(x, y, x + PANEL_W, y + PANEL_H, UiStyle.panelBg());
        PixelShapes.outline(guiGraphics, x, y, PANEL_W, PANEL_H, UiStyle.panelBorder());
        this.holoDecor.paint(guiGraphics, x, y, PANEL_W, PANEL_H);
        guiGraphics.fill(x + 8, y + DIVIDER_Y, x + PANEL_W - 8, y + DIVIDER_Y + 1, UiStyle.line());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

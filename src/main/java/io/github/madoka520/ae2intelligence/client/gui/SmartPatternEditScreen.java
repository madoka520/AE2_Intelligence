package io.github.madoka520.ae2intelligence.client.gui;

import appeng.client.gui.me.items.PatternEncodingTermScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.ActionButton;
import appeng.core.localization.ButtonToolTips;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;
import io.github.madoka520.ae2intelligence.menu.SmartPatternEditMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import javax.annotation.Nullable;

/**
 * 样板就地编辑屏幕：AE2 样板编码终端界面<b>原样</b>（样式/槽位/编码按钮全部原版；
 * 样板槽的交互锁定在菜单服务端侧，见 SmartPatternEditMenu），两处差异：
 * <ul>
 * <li>把编码按钮的 tooltip 换成就地编辑语义——原版文案"编码为新样板"对本菜单是误导
 * （实际是写回供应器原样板、不耗空白样板）。</li>
 * <li><b>中键设数量</b>（2026-10-19 用户定稿"滚轮调数量是按下而不是滑动"）：中键点击
 * 处理输入/输出槽弹出数量输入框，回车确认/Esc 取消——AE2 原版编码终端没有这个交互
 * （滚轮只接滚动条），属本模组增补，方便直接敲定处理样板的物品数量。</li>
 * </ul>
 */
public class SmartPatternEditScreen extends PatternEncodingTermScreen<SmartPatternEditMenu> {

    /** 常规容器屏构造（样式用 AE2 原版 JSON） */
    public SmartPatternEditScreen(SmartPatternEditMenu menu, Inventory playerInventory,
                                  Component title, ScreenStyle style) {
        super(menu, playerInventory, title, style);
    }

    /** init 后把 encode 按钮提示词换成就地编辑语义（按钮实例不可直取，识别方式见体内注释） */
    @Override
    public void init() {
        super.init();
        // 换编码按钮提示词：按钮实例在 WidgetContainer 私有映射里不可直取，初始化后从
        // 屏幕子件按类型+文案识别（首行 = ButtonToolTips.Encode，本屏幕唯一）
        String encodeTitle = ButtonToolTips.Encode.text().getString();
        for (var child : this.children()) {
            if (child instanceof ActionButton ab
                    && ab.getMessage().getString().startsWith(encodeTitle)) {
                ab.setMessage(Component.translatable("gui.ae2intelligence.pattern_edit.confirm"));
            }
        }
    }

    // ---------- 中键设置数量（弹窗 = 自管 EditBox，不进屏幕子件树——AE2 的屏幕
    // 体系有自己的焦点/渲染管线，vanilla 组件手工接管输入与绘制最省事） ----------

    /** 数量输入框（null = 弹窗关闭） */
    @Nullable
    private EditBox amountField;
    /** 数量设置的目标槽（弹窗关闭时清空） */
    @Nullable
    private Slot amountTarget;

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.amountField != null) {
            // 弹窗打开期间接管全部点击：框内保持输入，框外关闭（取消）
            if (!this.amountField.isMouseOver(mouseX, mouseY)) {
                this.closeAmountEntry(false);
            }
            return true;
        }
        if (button == 2 && this.hoveredSlot != null && this.hoveredSlot.hasItem()
                && ((SmartPatternEditMenu) this.menu).isAmountEntrySlot(this.hoveredSlot)) {
            this.openAmountEntry(this.hoveredSlot);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.amountField != null) {
            if (keyCode == InputConstants.KEY_ESCAPE) {
                this.closeAmountEntry(false);
                return true;
            }
            if (keyCode == InputConstants.KEY_RETURN || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                this.closeAmountEntry(true);
                return true;
            }
            return this.amountField.keyPressed(keyCode, scanCode, modifiers);
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (this.amountField != null && this.amountField.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTicks) {
        super.render(guiGraphics, mouseX, mouseY, partialTicks);
        if (this.amountField != null) {
            // 半屏遮罩 + 暗面板 + 提示行 + 输入框（后画盖住下层界面）
            guiGraphics.fill(0, 0, this.width, this.height, 0x90000000);
            int fx = this.amountField.getX();
            int fy = this.amountField.getY();
            guiGraphics.fill(fx - 6, fy - 18, fx + this.amountField.getWidth() + 6,
                    fy + this.amountField.getHeight() + 6, 0xF00A0E14);
            guiGraphics.renderOutline(fx - 6, fy - 18, this.amountField.getWidth() + 12,
                    this.amountField.getHeight() + 24, 0xFF0E7A72);
            guiGraphics.drawString(this.font,
                    Component.translatable("gui.ae2intelligence.pattern_edit.amount_hint"),
                    fx - 2, fy - 14, 0xFF00E5D0);
            this.amountField.render(guiGraphics, mouseX, mouseY, partialTicks);
        }
    }

    /** 打开数量输入：预填当前数量，焦点入框 */
    private void openAmountEntry(Slot slot) {
        int w = 110, h = 16;
        int x = (this.width - w) / 2;
        int y = this.height / 2 - 30;
        this.amountField = new EditBox(this.font, x, y, w, h,
                Component.translatable("gui.ae2intelligence.pattern_edit.amount"));
        this.amountField.setMaxLength(5);
        this.amountField.setValue(String.valueOf(Math.max(1, slot.getItem().getCount())));
        this.amountField.setFocused(true);
        this.amountTarget = slot;
    }

    /** 关闭数量输入；apply = 回车确认（解析失败视为取消，弹窗照关） */
    private void closeAmountEntry(boolean apply) {
        if (apply && this.amountTarget != null && this.amountField != null) {
            try {
                int amount = Integer.parseInt(this.amountField.getValue().trim());
                ((SmartPatternEditMenu) this.menu).setSlotAmountFromClient(this.amountTarget, amount);
            } catch (NumberFormatException ignored) {
            }
        }
        this.amountField = null;
        this.amountTarget = null;
    }
}

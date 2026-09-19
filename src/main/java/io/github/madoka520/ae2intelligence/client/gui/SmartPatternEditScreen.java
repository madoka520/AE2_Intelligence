package io.github.madoka520.ae2intelligence.client.gui;

import appeng.client.gui.me.items.PatternEncodingTermScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.ActionButton;
import appeng.core.localization.ButtonToolTips;
import io.github.madoka520.ae2intelligence.menu.SmartPatternEditMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * 样板就地编辑屏幕：AE2 样板编码终端界面<b>原样</b>（样式/槽位/编码按钮全部原版；
 * 样板槽的交互锁定在菜单服务端侧，见 SmartPatternEditMenu），唯一差异是把
 * 编码按钮的 tooltip 换成就地编辑语义——原版文案"编码为新样板"对本菜单是误导
 * （实际是写回供应器原样板、不耗空白样板）。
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
}

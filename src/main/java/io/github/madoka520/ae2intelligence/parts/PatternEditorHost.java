package io.github.madoka520.ae2intelligence.parts;

import appeng.parts.encoding.PatternEncodingLogic;
import net.minecraft.server.level.ServerPlayer;

/**
 * 样板编辑器（AE2 原版样板编码终端）的<b>宿主</b>。有线会话 = 部件自身
 * （{@link PartSmartPatternEncodingTerminal}），无线会话 = 物品宿主（wireless 包的
 * {@code WirelessEditorMenuHost}）。{@link PartPatternEditor} 只认本接口：预填写进
 * {@link #logic()}，落盘后以宿主身份 {@link #openMenu}——parts 因此不需要认识无线类。
 */
public interface PatternEditorHost {

    /** 编辑器的编码逻辑：预填写它的输入 / 输出库存、设编码模式 */
    PatternEncodingLogic logic();

    /** 预填结果落盘（部件 = 标记保存；无线 = 写物品组件） */
    void markForSave();

    /** 以本宿主打开原版样板编码终端菜单 */
    void openMenu(ServerPlayer player);
}

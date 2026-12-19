package io.github.madoka520.ae2intelligence.client.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 色板结构的回归（TREE_SPEC S-56）：一套主题 = 一份不可变色板对象，UiStyle 的取色方法
 * 只是"从当前色板取"。这里锁三件事——取色方法逐项读自色板（没有接错字段）、
 * 从各控件搬进色板的颜色两套主题下数值原样（默认观感不变）、两套色板的正文文字
 * 对各自面板底色都读得清。
 */
class UiStylePaletteTest {

    @Test
    void 配置未加载时当前色板是全息() {
        assertSame(UiStyle.HOLO, UiStyle.palette());
        assertTrue(UiStyle.HOLO.holoDecor(), "全息主题画网格装饰");
        assertFalse(UiStyle.AE_STYLE.holoDecor(), "仿 AE 是素底");
    }

    @Test
    void 取色方法逐项读自当前色板() {
        var chrome = UiStyle.HOLO.chrome();
        var node = UiStyle.HOLO.node();
        var widget = UiStyle.HOLO.widget();
        assertEquals(chrome.flux(), UiStyle.flux());
        assertEquals(chrome.panelBg(), UiStyle.panelBg());
        assertEquals(chrome.panelBorder(), UiStyle.panelBorder());
        assertEquals(chrome.popupBg(), UiStyle.popupBg());
        assertEquals(chrome.screenBgTop(), UiStyle.screenBgTop());
        assertEquals(chrome.screenBgBottom(), UiStyle.screenBgBottom());
        assertEquals(chrome.text(), UiStyle.text());
        assertEquals(chrome.dimText(), UiStyle.dimText());
        assertEquals(chrome.slotHoverTint(), UiStyle.slotHoverTint());
        assertEquals(chrome.line(), UiStyle.line());
        assertEquals(chrome.loadingLine(), UiStyle.loadingLine());
        assertEquals(chrome.hoverTint(), UiStyle.hoverTint());
        assertEquals(node.raw(), UiStyle.raw());
        assertEquals(node.recipe(), UiStyle.recipe());
        assertEquals(node.machine(), UiStyle.machine());
        assertEquals(node.hub(), UiStyle.hub());
        assertEquals(node.multiRecipeMark(), UiStyle.multiRecipeMark());
        assertEquals(node.truncated(), UiStyle.truncated());
        assertEquals(node.pattern(), UiStyle.pattern());
        assertEquals(node.cycle(), UiStyle.cycle());
        assertEquals(node.blacklisted(), UiStyle.blacklisted());
        assertEquals(node.function(), UiStyle.function());
        assertEquals(node.patternHoverTint(), UiStyle.patternHoverTint());
        assertEquals(widget.loadingTrail(), UiStyle.loadingTrail());
        assertEquals(widget.loadingHead(), UiStyle.loadingHead());
        assertEquals(widget.scrollTrack(), UiStyle.scrollTrack());
        assertEquals(widget.inspectorLabel(), UiStyle.inspectorLabel());
        assertEquals(widget.inspectorValue(), UiStyle.inspectorValue());
        assertEquals(widget.inspectorValueMuted(), UiStyle.inspectorValueMuted());
    }

    @Test
    void 从控件搬进色板的颜色_两套主题数值原样() {
        // 全息档 = 这些颜色原本散在各控件里时的字面值；仿 AE 档 = 同一批字面值
        var holo = UiStyle.HOLO;
        assertEquals(0x00E5D0, holo.widget().loadingTrail());
        assertEquals(0xBFFFF6, holo.widget().loadingHead());
        assertEquals(0x50FFFFFF, holo.widget().scrollTrack());
        assertEquals(0xFF5F7480, holo.widget().inspectorLabel());
        assertEquals(0xFFF2F8FA, holo.widget().inspectorValue());
        assertEquals(0xFF9FB4BE, holo.widget().inspectorValueMuted());
        assertEquals(0x30FFFFFF, holo.node().patternHoverTint());

        var ae = UiStyle.AE_STYLE;
        assertEquals(0x00413F54, ae.widget().loadingTrail());
        assertEquals(0x001E1D2A, ae.widget().loadingHead());
        assertEquals(0x50413F54, ae.widget().scrollTrack());
        assertEquals(0xFF6F7792, ae.widget().inspectorLabel());
        assertEquals(0xFF413F54, ae.widget().inspectorValue());
        assertEquals(0xFF5F6A85, ae.widget().inspectorValueMuted());
        assertEquals(0x60ACE9FF, ae.node().patternHoverTint());
    }

    @Test
    void 仿AE色板的底与文字取自AE2调色板() {
        var ae = UiStyle.AE_STYLE.chrome();
        assertEquals(0xFFCBCCD4, ae.panelBg(), "AE2 terminal.png 面板底");
        assertEquals(0xFF413F54, ae.text(), "AE2 DEFAULT_TEXT_COLOR");
        assertEquals(0xFF878FA5, ae.dimText(), "AE2 MUTED_TEXT_COLOR");
        assertEquals(0xACE9FF, ae.slotHoverTint() & 0x00FFFFFF, "AE2 SELECTION_COLOR");
    }

    @Test
    void 两套色板的正文文字对各自面板底都读得清() {
        // WCAG 对比度 ≥ 4.5（普通文字的 AA 档）；底色按 RGB 算（面板底下是压暗的世界）
        assertTrue(contrast(UiStyle.HOLO.chrome().text(), UiStyle.HOLO.chrome().panelBg()) >= 4.5);
        assertTrue(contrast(UiStyle.AE_STYLE.chrome().text(), UiStyle.AE_STYLE.chrome().panelBg()) >= 4.5);
    }

    /** WCAG 相对亮度对比度 */
    private static double contrast(int a, int b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static double luminance(int argb) {
        return 0.2126 * channel((argb >> 16) & 255)
                + 0.7152 * channel((argb >> 8) & 255)
                + 0.0722 * channel(argb & 255);
    }

    private static double channel(int value) {
        double c = value / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}

package io.github.madoka520.ae2intelligence.config;

import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 界面观感设置的默认值回归（TREE_SPEC S-55 / S-56）：两个开关默认全关——默认观感 =
 * 原来的深色全息主题 + 方形物品框。单测环境里客户端配置未加载，读取一律按关处理，
 * 所以这里同时锁住"配置未加载 = 默认观感"。
 */
class ClientConfigTest {

    @Test
    void 两个开关默认全关() {
        assertFalse(ClientConfig.DIAMOND_ITEM_FRAMES.getDefault(), "菱形物品框默认关（方形框）");
        assertFalse(ClientConfig.AE_STYLE_BACKGROUND.getDefault(), "白色仿 AE 风格背景默认关");
    }

    @Test
    void 配置未加载时读取按关处理() {
        assertFalse(ClientConfig.SPEC.isLoaded());
        assertFalse(ClientConfig.diamondItemFrames());
        assertFalse(ClientConfig.aeStyleBackground());
        assertFalse(UiStyle.aeStyle());
    }

    @Test
    void 默认色板是原背景色() {
        assertEquals(0xF00A0E14, UiStyle.panelBg(), "面板底 = 深色全息");
        assertEquals(0xFF00E5D0, UiStyle.flux(), "主色 = 全息青");
        assertEquals(0xFFFFFFFF, UiStyle.text(), "深底上白字");
    }
}

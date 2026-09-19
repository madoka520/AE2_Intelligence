package io.github.madoka520.ae2intelligence.client.ui;

/**
 * ARGB 颜色合成小工具：alpha 钳制合成的单一权威——曾经 LoadingIndicator 私持
 * 两个重载、其余十几处手写 {@code (a << 24) | (c & 0x00FFFFFF)}（写漏钳制/掩码
 * 就是隐蔽的视觉 bug），2026-09-18 收敛。
 */
public final class Argb {

    /** 工具类只放静态成员，禁止实例化 */
    private Argb() {
    }

    /** ARGB 换 alpha（0~1，钳 0~255） */
    public static int alpha(int argb, float a) {
        int ai = Math.round(Math.max(0f, Math.min(1f, a)) * 255);
        return (ai << 24) | (argb & 0x00FFFFFF);
    }

    /** ARGB 换 alpha（0~255 钳制） */
    public static int alpha(int argb, int a) {
        if (a < 0) {
            a = 0;
        }
        if (a > 255) {
            a = 255;
        }
        return (a << 24) | (argb & 0x00FFFFFF);
    }
}

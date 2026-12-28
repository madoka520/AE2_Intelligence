package io.github.madoka520.ae2intelligence.client.ui;

/**
 * ARGB 颜色合成小工具：alpha 钳制合成的单一权威——手写
 * {@code (a << 24) | (c & 0x00FFFFFF)} 容易写漏钳制 / 掩码，是隐蔽的视觉 bug。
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
}

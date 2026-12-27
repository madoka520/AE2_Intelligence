package io.github.madoka520.ae2intelligence.client.ui.owo.core;

/** RGBA 颜色（分量 0~1；与 owo 同名同用法） */
public final class Color {

    public static final Color BLACK = new Color(0f, 0f, 0f, 1f);
    public static final Color WHITE = new Color(1f, 1f, 1f, 1f);
    public static final Color RED = new Color(0.976f, 0f, 0f, 1f);

    private final float red;
    private final float green;
    private final float blue;
    private final float alpha;

    public Color(float red, float green, float blue, float alpha) {
        this.red = red;
        this.green = green;
        this.blue = blue;
        this.alpha = alpha;
    }

    /** 由 RGB 整数（0xRRGGBB，高位忽略）构造，不透明 */
    public static Color ofRgb(int rgb) {
        return ofRGBA(rgb, 1f);
    }

    /** 由 RGB 整数构造并指定透明度 */
    public static Color ofRGBA(int rgb, float alpha) {
        return new Color((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    /** ARGB 整数 */
    public int argb() {
        return (int) (this.alpha * 255) << 24 | (int) (this.red * 255) << 16 | (int) (this.green * 255) << 8
                | (int) (this.blue * 255);
    }

    /** RGB 整数（无透明度） */
    public int rgb() {
        return this.argb() & 0xFFFFFF;
    }

    public float alpha() {
        return this.alpha;
    }

    public float red() {
        return this.red;
    }

    public float green() {
        return this.green;
    }

    public float blue() {
        return this.blue;
    }

    /** 同色换透明度 */
    public Color withAlpha(float alpha) {
        return new Color(this.red, this.green, this.blue, alpha);
    }

    /** 同透明度按比例调亮 / 调暗 */
    public Color scale(float red, float green, float blue) {
        return new Color(this.red * red, this.green * green, this.blue * blue, this.alpha);
    }

    @Override
    public String toString() {
        return "Color[r=" + this.red + ",g=" + this.green + ",b=" + this.blue + ",a=" + this.alpha + "]";
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof Color other && other.argb() == this.argb();
    }

    @Override
    public int hashCode() {
        return this.argb();
    }
}

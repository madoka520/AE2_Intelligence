package io.github.madoka520.ae2intelligence.client.ui.owo.core;

/** 子件在父件里的定位方式：layout = 参与流式布局（默认）、absolute(x, y) = 相对父件内容区左上角的固定偏移、relative(x, y) = 相对父件内容区的百分比偏移；后两种不占流式空间 */
public final class Positioning {

    /** 定位类型 */
    public enum Type {
        LAYOUT, ABSOLUTE, RELATIVE
    }

    /** 类型 */
    public final Type type;

    /** x：absolute = 像素、relative = 百分比 */
    public final int x;

    /** y：absolute = 像素、relative = 百分比 */
    public final int y;

    private Positioning(Type type, int x, int y) {
        this.type = type;
        this.x = x;
        this.y = y;
    }

    public static Positioning layout() {
        return new Positioning(Type.LAYOUT, 0, 0);
    }

    public static Positioning absolute(int x, int y) {
        return new Positioning(Type.ABSOLUTE, x, y);
    }

    public static Positioning relative(int x, int y) {
        return new Positioning(Type.RELATIVE, x, y);
    }

    /** 是否参与流式布局 */
    public boolean isInLayout() {
        return this.type == Type.LAYOUT;
    }

    @Override
    public String toString() {
        return "Positioning[" + this.type + "," + this.x + "," + this.y + "]";
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof Positioning other && other.type == this.type && other.x == this.x && other.y == this.y;
    }

    @Override
    public int hashCode() {
        return (31 * this.type.hashCode() + this.x) * 31 + this.y;
    }
}

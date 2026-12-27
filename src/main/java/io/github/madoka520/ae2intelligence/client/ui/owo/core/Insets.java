package io.github.madoka520.ae2intelligence.client.ui.owo.core;

/** 四边留白（内边距 / 外边距共用） */
public final class Insets {

    /** 上 */
    public final int top;

    /** 下 */
    public final int bottom;

    /** 左 */
    public final int left;

    /** 右 */
    public final int right;

    private Insets(int top, int bottom, int left, int right) {
        this.top = top;
        this.bottom = bottom;
        this.left = left;
        this.right = right;
    }

    /** 四边各自指定（顺序：上、下、左、右） */
    public static Insets of(int top, int bottom, int left, int right) {
        return new Insets(top, bottom, left, right);
    }

    /** 四边同值 */
    public static Insets of(int all) {
        return new Insets(all, all, all, all);
    }

    public static Insets top(int top) {
        return new Insets(top, 0, 0, 0);
    }

    public static Insets bottom(int bottom) {
        return new Insets(0, bottom, 0, 0);
    }

    public static Insets left(int left) {
        return new Insets(0, 0, left, 0);
    }

    public static Insets right(int right) {
        return new Insets(0, 0, 0, right);
    }

    public static Insets vertical(int value) {
        return new Insets(value, value, 0, 0);
    }

    public static Insets horizontal(int value) {
        return new Insets(0, 0, value, value);
    }

    public static Insets none() {
        return new Insets(0, 0, 0, 0);
    }

    public int top() {
        return this.top;
    }

    public int bottom() {
        return this.bottom;
    }

    public int left() {
        return this.left;
    }

    public int right() {
        return this.right;
    }

    /** 左右合计 */
    public int horizontal() {
        return this.left + this.right;
    }

    /** 上下合计 */
    public int vertical() {
        return this.top + this.bottom;
    }

    /** 在此基础上四边各加一点 */
    public Insets add(int top, int bottom, int left, int right) {
        return new Insets(this.top + top, this.bottom + bottom, this.left + left, this.right + right);
    }

    @Override
    public String toString() {
        return "Insets[" + this.top + "," + this.bottom + "," + this.left + "," + this.right + "]";
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof Insets other && other.top == this.top && other.bottom == this.bottom
                && other.left == this.left && other.right == this.right;
    }

    @Override
    public int hashCode() {
        return ((31 * this.top + this.bottom) * 31 + this.left) * 31 + this.right;
    }
}

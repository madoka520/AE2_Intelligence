package io.github.madoka520.ae2intelligence.client.ui.owo.core;

/** 垂直对齐：横排容器用它摆放比内容区矮的子件 */
public final class VerticalAlignment {

    public static final VerticalAlignment TOP = new VerticalAlignment(0);
    public static final VerticalAlignment CENTER = new VerticalAlignment(1);
    public static final VerticalAlignment BOTTOM = new VerticalAlignment(2);

    private final int index;

    private VerticalAlignment(int index) {
        this.index = index;
    }

    public static VerticalAlignment[] values() {
        return new VerticalAlignment[]{TOP, CENTER, BOTTOM};
    }

    /** 子件在给定空间里的起始偏移（space = 可用高，occupied = 子件高） */
    public int align(int space, int occupied) {
        return switch (this.index) {
            case 1 -> (space - occupied) / 2;
            case 2 -> space - occupied;
            default -> 0;
        };
    }

    @Override
    public String toString() {
        return switch (this.index) {
            case 1 -> "CENTER";
            case 2 -> "BOTTOM";
            default -> "TOP";
        };
    }
}

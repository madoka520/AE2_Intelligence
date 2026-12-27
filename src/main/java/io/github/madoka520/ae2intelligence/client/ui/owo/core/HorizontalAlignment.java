package io.github.madoka520.ae2intelligence.client.ui.owo.core;

/** 水平对齐：竖排容器用它摆放比内容区窄的子件 */
public final class HorizontalAlignment {

    public static final HorizontalAlignment LEFT = new HorizontalAlignment(0);
    public static final HorizontalAlignment CENTER = new HorizontalAlignment(1);
    public static final HorizontalAlignment RIGHT = new HorizontalAlignment(2);

    private final int index;

    private HorizontalAlignment(int index) {
        this.index = index;
    }

    public static HorizontalAlignment[] values() {
        return new HorizontalAlignment[]{LEFT, CENTER, RIGHT};
    }

    /** 子件在给定空间里的起始偏移（space = 可用宽，occupied = 子件宽） */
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
            case 2 -> "RIGHT";
            default -> "LEFT";
        };
    }
}

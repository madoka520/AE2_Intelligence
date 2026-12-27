package io.github.madoka520.ae2intelligence.client.ui.owo.core;

/** 布局过程的共享状态：量内容尺寸期间，fill / expand 按内容尺寸算（否则会撑满临时给的那块大空间） */
public final class LayoutState {

    /** "足够大"的空间：量内容尺寸、滚动容器的滚动轴都用它，表示这一轴不限 */
    public static final int LARGE = 10_000;

    private static int measureDepth = 0;

    private LayoutState() {
    }

    public static boolean isMeasuring() {
        return measureDepth > 0;
    }

    public static void enterMeasure() {
        measureDepth++;
    }

    public static void exitMeasure() {
        measureDepth--;
    }
}

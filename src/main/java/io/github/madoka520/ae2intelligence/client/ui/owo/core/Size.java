package io.github.madoka520.ae2intelligence.client.ui.owo.core;

/** 宽 × 高（布局时给组件的空间、量出来的内容尺寸都用它） */
public record Size(int width, int height) {

    public static Size of(int width, int height) {
        return new Size(width, height);
    }
}

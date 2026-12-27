package io.github.madoka520.ae2intelligence.client.ui.owo.core;

/** 单轴尺寸策略：{@code fixed(n)} 定宽、{@code content(n)} 按内容（n = 额外放宽量）、{@code fill(p)} 占父件剩余空间的 p%、expand 同 fill */
public final class Sizing {

    /** 策略种类 */
    public enum Method {
        FIXED, CONTENT, FILL, EXPAND
    }

    /** 策略 */
    public final Method method;

    /** 策略参数：fixed = 像素、content = 放宽量、fill / expand = 百分比 */
    public final int value;

    private Sizing(Method method, int value) {
        this.method = method;
        this.value = value;
    }

    public static Sizing fixed(int value) {
        return new Sizing(Method.FIXED, value);
    }

    public static Sizing content() {
        return content(0);
    }

    public static Sizing content(int inflation) {
        return new Sizing(Method.CONTENT, inflation);
    }

    public static Sizing fill() {
        return fill(100);
    }

    public static Sizing fill(int percentage) {
        return new Sizing(Method.FILL, percentage);
    }

    public static Sizing expand() {
        return expand(100);
    }

    public static Sizing expand(int percentage) {
        return new Sizing(Method.EXPAND, percentage);
    }

    public boolean isContent() {
        return this.method == Method.CONTENT;
    }

    public boolean isExpand() {
        return this.method == Method.EXPAND;
    }

    /** 是否按父件剩余空间分配（fill / expand） */
    public boolean isFlexible() {
        return this.method == Method.FILL || this.method == Method.EXPAND;
    }

    /**
     * 按策略在可用空间里算出本轴尺寸。
     *
     * @param contentSize 内容尺寸（叶子组件恒 0）
     * @param available   扣掉外边距后的可用量
     * @return 本轴尺寸（不含外边距）
     */
    public int apply(int contentSize, int available) {
        return switch (this.method) {
            case FIXED -> this.value;
            case CONTENT -> contentSize + this.value;
            case FILL, EXPAND -> LayoutState.isMeasuring()
                    ? contentSize
                    : Math.round(available * (this.value / 100f));
        };
    }

    @Override
    public String toString() {
        return "Sizing[" + this.method + "," + this.value + "]";
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof Sizing other && other.method == this.method && other.value == this.value;
    }

    @Override
    public int hashCode() {
        return 31 * this.method.hashCode() + this.value;
    }
}

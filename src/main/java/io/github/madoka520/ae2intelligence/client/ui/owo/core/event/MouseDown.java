package io.github.madoka520.ae2intelligence.client.ui.owo.core.event;

/** 鼠标在组件上按下；监听器返回 true = 已处理（不再向上冒泡） */
@FunctionalInterface
public interface MouseDown {

    boolean onMouseDown(double mouseX, double mouseY, int button);
}

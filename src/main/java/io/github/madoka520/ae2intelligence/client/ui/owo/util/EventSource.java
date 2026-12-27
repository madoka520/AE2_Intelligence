package io.github.madoka520.ae2intelligence.client.ui.owo.util;

import java.util.ArrayList;
import java.util.List;

/** 组件事件的监听器列表（与 owo 同名同用法：{@code subscribe} 返回可退订的句柄） */
public final class EventSource<T> {

    private final List<T> listeners = new ArrayList<>();

    /** 订阅句柄 */
    public final class Subscription {

        private final T listener;

        private Subscription(T listener) {
            this.listener = listener;
        }

        /** 退订 */
        public void unsubscribe() {
            EventSource.this.listeners.remove(this.listener);
        }
    }

    public Subscription subscribe(T listener) {
        this.listeners.add(listener);
        return new Subscription(listener);
    }

    public boolean isSubscribed(T listener) {
        return this.listeners.contains(listener);
    }

    public void unsubscribe(T listener) {
        this.listeners.remove(listener);
    }

    /** 监听器列表（派发方按事件自己的函数式方法逐个调用） */
    public List<T> listeners() {
        return this.listeners;
    }
}

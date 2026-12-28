package io.github.madoka520.ae2intelligence.client.ui.widget;

import net.minecraft.client.gui.screens.Screen;
import javax.annotation.Nullable;

/**
 * 树的点击判定（通用，与业务无关）：双击窗口——同身份的两次点击落在
 * {@link TreeGraph#DOUBLE_CLICK_MS} 内算双击；有双击资格的节点，其未修饰左键单击先挂起，
 * 窗口结束还没等到第二下才送达（双击发生时取消）。跳转定义会 {@link #clear} 掉窗口。
 * 只读所属 {@link TreeGraph} 的 Presenter（点击身份 / 双击资格）与 Listener（回调）。
 */
final class ClickArbiter<T> {

    /** 所属的树（读 Presenter 的点击身份/双击资格，回调 Listener） */
    private final TreeGraph<T> graph;

    ClickArbiter(TreeGraph<T> graph) {
        this.graph = graph;
    }

    /** 双击检测：上次点击的节点身份与时间戳 */
    @Nullable
    private String lastClickId;
    private long lastClickTime;
    /** 挂起的单击动作（延迟到双击窗口结束再执行，双击时取消） */
    @Nullable
    private Runnable pendingClick;
    private long pendingClickDeadline;

    /** 命中节点后的手势路由（调用前已确认落在视口内且未命中选项） */
    void onNodeClicked(TreeNode<T> node, int button) {
        long now = System.currentTimeMillis();
        // 双击：同身份 + 窗口内（与历史实现一致，不限定按键；命中即取消挂起的单击）
        if (this.tryDoubleClick(node, now)) {
            return;
        }
        this.lastClickId = this.graph.presenter.nodeId(node.data);
        this.lastClickTime = now;
        switch (button) {
            case 1 -> {   // 右键
                if (this.graph.listener != null) {
                    this.graph.listener.onNodeRightClick(node.data);
                }
            }
            case 2 -> {   // 中键
                if (this.graph.listener != null) {
                    this.graph.listener.onNodeMiddleClick(node.data, null);
                }
            }
            case 0 -> {   // 左键
                boolean shift = Screen.hasShiftDown();
                if (this.graph.listener == null) {
                    return;
                }
                // 有双击资格且未修饰的左键 → 挂起到窗口结束（双击发生时被取消）；
                // 修饰左键（shift）立即送达，不参与挂起
                if (!shift && this.graph.presenter.doubleClickCapable(node.data)) {
                    this.deferClick(now, () -> this.graph.listener.onNodeLeftClick(node.data, null, false));
                } else {
                    this.graph.listener.onNodeLeftClick(node.data, null, shift);
                }
            }
            default -> { }
        }
    }

    /** 双击判定：双击资格 + 同身份 + 窗口内；命中则取消挂起单击并回调 */
    private boolean tryDoubleClick(TreeNode<T> node, long now) {
        String id = this.graph.presenter.nodeId(node.data);
        if (this.graph.listener == null
                || !this.graph.presenter.doubleClickCapable(node.data)
                || id == null || !id.equals(this.lastClickId)
                || now - this.lastClickTime >= TreeGraph.DOUBLE_CLICK_MS) {
            return false;
        }
        this.pendingClick = null;
        this.lastClickId = null;
        this.graph.listener.onNodeDoubleClick(node.data);
        return true;
    }

    /** 把单击动作推迟到双击窗口结束后执行（双击发生时会被取消） */
    private void deferClick(long now, Runnable action) {
        this.pendingClick = action;
        this.pendingClickDeadline = now + TreeGraph.DOUBLE_CLICK_MS;
    }

    /** 双击窗口结束 → 执行挂起的单击动作（双击时已被取消；每帧 draw 调用） */
    void flushPendingClick() {
        if (this.pendingClick != null && System.currentTimeMillis() >= this.pendingClickDeadline) {
            Runnable action = this.pendingClick;
            this.pendingClick = null;
            action.run();
        }
    }

    /** 跳转 = 场景切换：清掉双击窗口——引用与定义共享点击身份，
     *  "点引用 → 落地后紧接着点定义"不该被误判成定义节点的双击；由跳转入口调用 */
    void clear() {
        this.lastClickId = null;
        this.pendingClick = null;
    }

}

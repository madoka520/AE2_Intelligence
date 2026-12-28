package io.github.madoka520.ae2intelligence.client.ui.widget;

import javax.annotation.Nullable;
import static io.github.madoka520.ae2intelligence.client.ui.widget.TreeLayout.LEVEL_H;
import static io.github.madoka520.ae2intelligence.client.ui.widget.TreeLayout.NODE;

/**
 * 树的视口导航（通用，与业务无关）：把画布视口（缩放/平移，状态由 {@link CanvasComponent}
 * 持有）移到该去的位置——首载/换目标时顶级节点居中、用户动作重发后按点击锚点或节点居中、
 * "收"的整树纵向适配、函数定义的跳转与后退（后退栈与落点存在 {@link TreeGraph.Session}），
 * 以及带缓动的飞行动画（用户中途拖拽/缩放立即让位）。每帧开头 {@link #applyViewportUpdates}
 * 结算挂起的定位并推进飞行。定位与跳转的公开入口在 {@link TreeGraph}（转发到本类）；
 * 本类只读它的画布、Presenter、节点表与 Session，揭示定义组时请它重排。
 */
final class ViewportNavigation<T> {

    /** 所属的树（读画布/Presenter/节点表/Session，揭示定义组时请它重排） */
    private final TreeGraph<T> graph;

    ViewportNavigation(TreeGraph<T> graph) {
        this.graph = graph;
    }

    /** 跳转定义后的落地增辉时长（毫秒）：前 80% 恒亮 + 末 20% 淡出（2026-09-18
     *  用户定稿"持续 5 秒"——此前的短衰减版实锤"和没有一样根本看不出来"） */
    static final long HIGHLIGHT_MS = 5000;
    /** 跳转平移动画时长（毫秒，ease-out cubic） */
    private static final long PAN_ANIM_MS = 300;
    /** 待起飞的跳转（S-42 两段式，2026-09-14 用户定稿"等函数生成了再跳转"）：
     *  点击引用只做 揭示+重排+记后退栈，布局动画落定后由 draw 起飞+落地高亮 */
    @Nullable
    String pendingFlyNodeId;
    @Nullable
    TreeNode<T> jumpTargetNode;
    /** 跳转/定位平移动画的目标/进度字段（ease-out cubic，见 draw 头部）：
     *  平移与缩放同时插值（定位按钮一路回 100%），panAnimZoom 记录最后应用的
     *  缩放值供外部改动（拖拽/滚轮）的取消检测 */
    private double panAnimZoom;
    private double panZoomFrom, panZoomTo;
    private long panAnimMs = PAN_ANIM_MS;
    private int panFromX, panFromY, panToX, panToY, panLastX, panLastY;
    private long panStartMs;
    private boolean panAnimating;

    /** 从当前视口平滑飞到目标视口（平移 + 缩放同时插值，ease-out cubic）；
     *  用户中途拖拽/缩放立即让位（见 draw 头部的取消检测） */
    void animateViewportTo(double targetZoom, int targetPanX, int targetPanY, long durationMs) {
        this.panFromX = this.graph.canvas.panX();
        this.panFromY = this.graph.canvas.panY();
        this.panToX = targetPanX;
        this.panToY = targetPanY;
        this.panZoomFrom = this.graph.canvas.zoom();
        this.panZoomTo = targetZoom;
        this.panLastX = this.panFromX;
        this.panLastY = this.panFromY;
        this.panAnimZoom = this.panZoomFrom;
        this.panAnimMs = durationMs;
        this.panStartMs = System.currentTimeMillis();
        this.panAnimating = true;
    }

    /** 待定位标记：置位后下一帧 draw（画布已完成布局）执行顶级节点居中 */
    private boolean pendingCenterRoot;

    /** 待施加的视口锚点：同样推迟到下一帧 draw——构造时画布尚未布局（screenX 需要
     *  真实 origin），与 pendingCenterRoot 同理 */
    @Nullable
    private TreeGraph.ClickAnchor pendingAnchor;
    /** 待居中节点 id（选分支=当前分支 / 拉黑致分支消失=上级，2026-12-13）——见
     *  {@link #requestCenterNode} 与 applyViewportUpdates 的居中结算 */
    private String pendingCenterNode;

    /** 顶级节点（首个根）居中于视口，缩放复位 100%（首载/换目标，SPEC S-30：
     *  视线锚点是根，不是整树包围盒——包围盒居中会把深树的根顶到画面上部） */
    private void centerRoot() {
        int[] target = this.rootCenterTarget();
        if (target != null) {
            this.graph.canvas.setViewport(1.0, target[0], target[1]);
        }
    }

    /** 顶级节点居中 + 100% 的目标视口 [panX, panY]（pan 的横向单位 = 100% 下的横向屏幕
     *  间距——矩形图该间距 = 1，即逻辑坐标；菱形图按外接框撑开后 ≠ 1）；
     *  无根/画布未布局返回 null。定位按钮与首载居中共用同一目标算法 */
    @Nullable
    int[] rootCenterTarget() {
        if (this.graph.roots.isEmpty()) {
            return null;
        }
        TreeNode<T> root = this.graph.roots.get(0);
        double cx = root.x * this.graph.geometry.pitchXAt(1.0) + TreeLayout.nodeContentWidth(root, this.graph.style.optionWrap()) / 2.0;
        // 根在层级 0：内容坐标 y = 0*LEVEL_H + 4（TreeLayout.place），框中心 = 4 + NODE/2
        double cy = 4 + TreeLayout.NODE / 2.0;
        // 画布实际指派尺寸优先（draw 时布局已完成；尺寸异常时回退构造尺寸）
        int w = this.graph.canvas.width() > 0 ? this.graph.canvas.width() : this.graph.canvas.viewWidth();
        int h = this.graph.canvas.height() > 0 ? this.graph.canvas.height() : this.graph.canvas.viewHeight();
        return new int[]{(int) Math.round(w / 2.0 - cx), (int) Math.round(h / 2.0 - cy)};
    }

    /** 帧首视口结算：待定位/待锚定 → 挂起单击 → 跳转/定位飞行动画（外部动视口即中止） */
    void applyViewportUpdates() {
        // 顶级节点居中的定位点：渲染布局已完成（画布拿到实际尺寸），SPEC S-30
        if (this.pendingCenterRoot) {
            this.pendingCenterRoot = false;
            this.centerRoot();
        }
        // 视口锚定（用户动作重发后）：被操作节点中心对齐回点击时的屏幕位置
        if (this.pendingAnchor != null) {
            TreeGraph.ClickAnchor anchor = this.pendingAnchor;
            this.pendingAnchor = null;
            for (TreeNode<T> node : this.graph.flat) {
                if (anchor.nodeId().equals(this.graph.presenter.nodeId(node.data))) {
                    int cx = this.graph.geometry.screenX(node) + this.graph.geometry.boxWidth(node) / 2;
                    int cy = this.graph.geometry.screenY(node) + this.graph.geometry.boxHeight(node) / 2;
                    this.graph.canvas.setViewport(this.graph.canvas.zoom(),
                            this.graph.canvas.panX() + (anchor.x() - cx),
                            this.graph.canvas.panY() + (anchor.y() - cy));
                    break;
                }
            }
        }
        // 节点居中（选分支=当前分支 / 拉黑致分支消失=上级节点，2026-12-13）：
        // 目标屏幕位置是画布视口中心（此时组件已布局，x/y/width/height 就绪）
        if (this.pendingCenterNode != null) {
            String wanted = this.pendingCenterNode;
            this.pendingCenterNode = null;
            for (TreeNode<T> node : this.graph.flat) {
                if (wanted.equals(this.graph.presenter.nodeId(node.data))) {
                    int cx = this.graph.geometry.screenX(node) + this.graph.geometry.boxWidth(node) / 2;
                    int cy = this.graph.geometry.screenY(node) + this.graph.geometry.boxHeight(node) / 2;
                    int vx = this.graph.canvas.originX() + this.graph.canvas.width() / 2;
                    int vy = this.graph.canvas.originY() + this.graph.canvas.height() / 2;
                    this.graph.canvas.setViewport(this.graph.canvas.zoom(),
                            this.graph.canvas.panX() + (vx - cx),
                            this.graph.canvas.panY() + (vy - cy));
                    break;
                }
            }
        }
        this.graph.clicks.flushPendingClick();
        // 跳转/定位飞行动画：平移与缩放同时 ease-out 插值；
        // 发现外部改了视口（拖拽/滚轮）立即中止，用户主导
        if (this.panAnimating) {
            if (this.graph.canvas.panX() != this.panLastX || this.graph.canvas.panY() != this.panLastY
                    || this.graph.canvas.zoom() != this.panAnimZoom) {
                this.panAnimating = false;
            } else {
                double t = Math.min(1.0, (System.currentTimeMillis() - this.panStartMs) / (double) this.panAnimMs);
                double eased = 1.0 - Math.pow(1.0 - t, 3);
                int px = (int) Math.round(this.panFromX + (this.panToX - this.panFromX) * eased);
                int py = (int) Math.round(this.panFromY + (this.panToY - this.panFromY) * eased);
                double z = this.panZoomFrom + (this.panZoomTo - this.panZoomFrom) * eased;
                this.graph.canvas.setViewport(z, px, py);
                this.panLastX = px;
                this.panLastY = py;
                this.panAnimZoom = z;
                if (t >= 1.0) {
                    this.panAnimating = false;
                }
            }
        }
    }

    /** 挂起跳转的起飞段（draw 头部在布局动画落定后调用）：视口飞到定义框
     *  子树包围盒中心 + 落地高亮 + 返回按钮锚定 */
    void launchPendingFly() {
        String key = this.pendingFlyNodeId;
        this.pendingFlyNodeId = null;
        if (key == null) {
            return;
        }
        for (TreeNode<T> node : this.graph.flat) {
            if (node.boxed && key.equals(this.graph.presenter.nodeId(node.data))) {
                // 视口中心 = 函数实现（定义框整个子树包围盒）的中心
                this.animateCenterToBounds(node, this.graph.canvas.zoom());
                this.graph.highlightNode = node;
                this.graph.session.highlightUntil = System.currentTimeMillis() + HIGHLIGHT_MS;
                this.jumpTargetNode = node;
                return;
            }
        }
    }

    /** 视口平移动画飞到指定节点子树包围盒的中心（缩放沿给定值不变）——
     *  跳转落地与后退重定心共用 */
    private void animateCenterToBounds(TreeNode<T> node, double zoom) {
        int[] bounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        this.graph.geometry.subtreeBounds(node, bounds);
        int bcx = (bounds[0] + bounds[2]) / 2;
        int bcy = (bounds[1] + bounds[3]) / 2;
        int w = this.graph.canvas.width() > 0 ? this.graph.canvas.width() : this.graph.canvas.viewWidth();
        int h = this.graph.canvas.height() > 0 ? this.graph.canvas.height() : this.graph.canvas.viewHeight();
        // 视口中心 = 画布原点 + 半宽/半高（包围盒是全屏坐标，别拿画布局部半宽去减——
        // 漏掉原点会让框落在中心偏左上正好一个画布局偏移的位置）
        int vcx = this.graph.canvas.originX() + w / 2;
        int vcy = this.graph.canvas.originY() + h / 2;
        // 平移动画飞过去（缩放不变）；用户中途拖拽/缩放会让位（draw 头部中止检测）
        this.animateViewportTo(zoom,
                this.graph.canvas.panX() - (bcx - vcx),
                this.graph.canvas.panY() - (bcy - vcy), PAN_ANIM_MS);
    }

    /** 视口飞到某节点整个子树包围盒的中心（缩放不变；分支导航/通用跳转共用） */
    void flyToSubtree(TreeNode<T> node) {
        int[] bounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        this.graph.geometry.subtreeBounds(node, bounds);
        int bcx = (bounds[0] + bounds[2]) / 2;
        int bcy = (bounds[1] + bounds[3]) / 2;
        int w = this.graph.canvas.width() > 0 ? this.graph.canvas.width() : this.graph.canvas.viewWidth();
        int h = this.graph.canvas.height() > 0 ? this.graph.canvas.height() : this.graph.canvas.viewHeight();
        int vcx = this.graph.canvas.originX() + w / 2;
        int vcy = this.graph.canvas.originY() + h / 2;
        this.animateViewportTo(this.graph.canvas.zoom(),
                this.graph.canvas.panX() - (bcx - vcx),
                this.graph.canvas.panY() - (bcy - vcy), PAN_ANIM_MS);
    }

    /** 请求顶级节点居中（首载/换目标/收割级联期间，SPEC S-30）；实际定位在下一帧渲染后执行 */
    void requestCenterRoot() {
        this.pendingCenterRoot = true;
    }

    /**
     * 请求视口锚定（用户动作触发的树重发）：下一帧 draw 把节点中心对齐到目标屏幕
     * 位置（平移补偿布局漂移——选配方收拢分支后节点坐标大幅移动，裸携带旧 pan
     * 会指向空白）。返回节点是否在树中（不在 = 不挂起，调用方保底用携带 pan）
     */
    boolean requestAnchorViewport(String nodeId, int x, int y) {
        for (TreeNode<T> node : this.graph.flat) {
            if (nodeId.equals(this.graph.presenter.nodeId(node.data))) {
                this.pendingAnchor = new TreeGraph.ClickAnchor(nodeId, x, y);
                return true;
            }
        }
        return false;
    }

    /**
     * 请求节点<b>居中</b>于视口（2026-12-13：选中分支=当前分支、拉黑机器致分支
     * 消失=上级节点——与 {@link #requestAnchorViewport} 的"拉回点击位"并存，
     * 目标恒为画布视口中心，坐标在 draw 施放时按实际布局计算）。返回节点是否
     * 在树中（不在 = 不挂起，调用方保底用携带 pan）
     */
    boolean requestCenterNode(String nodeId) {
        for (TreeNode<T> node : this.graph.flat) {
            if (nodeId.equals(this.graph.presenter.nodeId(node.data))) {
                this.pendingCenterNode = nodeId;
                return true;
            }
        }
        return false;
    }

    /**
     * 纵向适配：缩放至整棵树高度恰好放进视口（上限 100%、下限 50%），内容居中。
     * "收"按钮的重置专用——深树的底层收起发生在视野外，不缩放到全貌的话
     * 每次点击的变化根本看不见（"点了没反应"的真正原因）
     */
    void fitVertically() {
        this.pendingCenterRoot = false;   // 整树适配与顶级居中互斥：fit 即最终视口
        double logicalHeight = this.graph.maxRow * LEVEL_H + NODE + 10;
        double zoom = Math.max(0.5, Math.min(1.0, this.graph.canvas.viewHeight() / Math.max(1, logicalHeight)));
        // 菱形节点：行距下限随外接框放大，按逻辑行高估出来的缩放放不下整棵树——逐档
        // 下调（1/16 档 = 图标 1px）直到内容屏幕高放进视口，下限仍 50%（SPEC S-55）
        while (this.graph.anyDiamond && zoom > 0.5 && this.graph.geometry.contentHeightAt(zoom) > this.graph.canvas.viewHeight()) {
            zoom = Math.max(0.5, zoom - 1.0 / 16);
        }
        this.graph.canvas.setViewport(zoom, 0, 0);
        this.graph.canvas.centerContent(this.graph.geometry.contentWidth(), this.graph.geometry.contentHeight());
    }

    /**
     * 把视口平移到指定身份的分组定义框（缩放保持不动；找不到返回 false）。
     * 纵向与 screenY 同口径（层级 × 屏幕级距），横向与 screenX 同口径（布局 x × 横向间距）
     */
    boolean focusDefinition(String key) {
        // 定义组默认不渲染：该组还没被点击过（不在渲染中）时，先放行 + 重排再找——
        // 首次点击引用 = 渲染它并跳过去（2026-09-14 用户定稿）
        boolean rendering = false;
        for (TreeNode<T> node : this.graph.flat) {
            if (node.boxed && key.equals(this.graph.presenter.nodeId(node.data))) {
                rendering = true;
                break;
            }
        }
        if (!rendering) {
            boolean known = false;
            for (TreeGraph.Seed<T> seed : this.graph.seeds) {
                if (this.graph.presenter.boxed(seed.data())
                        && key.equals(this.graph.presenter.nodeId(seed.data()))) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                return false;
            }
            this.graph.session.revealedDefs.add(key);
            // 场景变化：整段落位不播推让动画（揭示的定义组在下方定义带，重排多半在
            // 视口外；播变形动画只会让起飞无谓推迟，还与位移场/推让动画互相拖扯——
            // 2026-09-18 用户实锤"首次点击函数节点画面乱跳"）——下一帧直接起飞
            this.graph.relayout(false);
        }
        for (TreeNode<T> node : this.graph.flat) {
            if (node.boxed && key.equals(this.graph.presenter.nodeId(node.data))) {
                // 跳转 = 场景切换：清掉双击窗口——引用与定义共享点击身份，
                // "点引用 → 落地后紧接着点定义"不该被误判成定义节点的双击
                this.graph.clicks.clear();
                // 后退栈：记起飞前的视口与当时所在的定义框（后退重锚按钮用）；
                // 2026-09-14 用户实锤"跳过去之后没法回原来的地方"
                if (this.graph.session.jumpBack.size() >= 16) {
                    this.graph.session.jumpBack.removeLast();
                }
                this.graph.session.jumpBack.push(new TreeGraph.JumpBackEntry(this.graph.canvas.zoom(), this.graph.canvas.panX(),
                        this.graph.canvas.panY(), this.graph.session.jumpTargetNodeId));
                // 两段式（用户定稿"等函数生成了再跳转"）：此刻只挂起目标，
                // 布局动画落定后由 draw 起飞 + 落地高亮（launchPendingFly）
                this.graph.session.jumpTargetNodeId = key;
                this.pendingFlyNodeId = key;
                return true;
            }
        }
        return false;
    }

    /** 后退一步：回到上一次函数跳转前的视口（平移+缩放同插值飞回；栈空无动作）。
     *  返回按钮随落点重锚——退到哪个定义框就锚到哪个框（多级跳转 A→B 后退一步，
     *  按钮出现在一级框 A 上；退回主树则清锚不画）。
     *  入口 = HUD 返回按钮 / Alt+←（SmartTreeScreen.keyPressed）。
     *  <p>退回定义框时按该框<b>当前</b>包围盒重新定心而非恢复原始 pan 快照——
     *  二级跳转（在函数里再跳函数）会首次揭示新定义组，定义带按种子序垂直堆叠，
     *  新组排在当前框之前时会把当前框整体推移，快照 pan 指向旧布局位置、恢复即错位
     *  （2026-10-19 用户实锤"函数里再次跳转函数后点返回定位不对"）。主树恒在
     *  定义带最前不被移动，fromBoxId=null 的快照仍然精确 */
    void goBack() {
        if (this.graph.session.jumpBack.isEmpty()) {
            return;
        }
        TreeGraph.JumpBackEntry back = this.graph.session.jumpBack.pop();
        this.graph.session.jumpTargetNodeId = back.fromBoxId();
        this.jumpTargetNode = null;
        if (back.fromBoxId() != null) {
            for (TreeNode<T> node : this.graph.flat) {
                if (node.boxed && back.fromBoxId().equals(this.graph.presenter.nodeId(node.data))) {
                    this.jumpTargetNode = node;
                    this.animateCenterToBounds(node, back.zoom());
                    return;
                }
            }
            // 来源框不在渲染中（理论不可达——跳转来源框必然已揭示）：退化为快照恢复
        }
        this.animateViewportTo(back.zoom(), back.panX(), back.panY(), PAN_ANIM_MS);
    }

}

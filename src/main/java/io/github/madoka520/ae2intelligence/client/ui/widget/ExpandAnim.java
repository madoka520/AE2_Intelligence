package io.github.madoka520.ae2intelligence.client.ui.widget;

/**
 * 一次机器框展开/收起的位移场：目标节点 + 进度 + 位移常量 + 作用集合
 * （右翼/后代，按启动时的可见拓扑快照）。位置施加在 draw 头部：
 * {@code 节点位置 = 规范布局 + Σ(位移×进度)}——纯函数求和，悬停换行时
 * 旧场（回收）与新场（铺开）同帧叠加，一次平滑过渡、无需先收再开。
 */
final class ExpandAnim<T> {

    /** 所属的树（取点击身份、每行图标数、可见的根） */
    private final TreeGraph<T> graph;

    /** 点击身份（relayout 重建节点实例后按它重绑锚点） */
    final String nodeId;
    /** 目标节点（当前实例；relayout 后重绑） */
    TreeNode<T> node;
    /** 展开宽度差（逻辑像素）：折行网格宽 − 单图标宽 */
    final double deltaW;
    /** 展开多占行数（行单位）：折行行高折算 − 1 */
    final double deltaRows;
    /** 右翼（x += ΔW·p）：与本节点 LCA 处位于其分支右侧的全部子树（含自身） */
    final java.util.HashSet<TreeNode<T>> flank = new java.util.HashSet<>();
    /** 后代（行偏移 += ΔRows·p）：本节点的全部严格后代 */
    final java.util.HashSet<TreeNode<T>> descendants = new java.util.HashSet<>();
    /** 进度：from→to 随时间 ease-out 过渡，p 为当前值（稳态时 from = to） */
    double from;
    double to;
    double p;
    long startMs;

    ExpandAnim(TreeGraph<T> graph, TreeNode<T> node, double from, double to) {
        this.graph = graph;
        this.nodeId = this.graph.presenter.nodeId(node.data);
        this.node = node;
        this.deltaW = TreeLayout.expandedOptionWidth(node.options.size(), this.graph.style.optionWrap())
                - TreeLayout.NODE;
        this.deltaRows = TreeLayout.expandedOptionRows(node.options.size(), this.graph.style.optionWrap()) - 1;
        this.from = from;
        this.to = to;
        this.p = from;
        this.startMs = System.currentTimeMillis();
        this.computeDisplacement();
    }

    /** 重算位移作用集（启动时与 relayout 重绑后；按当前可见拓扑） */
    void computeDisplacement() {
        this.flank.clear();
        this.descendants.clear();
        for (TreeNode<T> root : this.graph.roots) {
            this.mark(root, false);
        }
    }

    /**
     * DFS 标记：返回子树是否包含目标节点；flank 子树整体入右翼集。
     * 目标唯一 → 分叉层目标分支<b>左侧</b>的子树不可能包含目标，直接跳过（零位移）
     */
    private boolean mark(TreeNode<T> node, boolean flank) {
        if (flank) {
            addSubtree(node, this.flank);
            return false;
        }
        if (node == this.node) {
            for (TreeNode<T> child : node.children) {
                addSubtree(child, this.descendants);
            }
            return true;
        }
        int pathIdx = -1;
        for (int i = 0; i < node.children.size(); i++) {
            if (containsNode(node.children.get(i), this.node)) {
                pathIdx = i;
                break;
            }
        }
        if (pathIdx < 0) {
            return false;
        }
        for (int i = pathIdx; i < node.children.size(); i++) {
            this.mark(node.children.get(i), i > pathIdx);
        }
        return true;
    }

    /** 子树全体加入集合（含自身与全部可见后代） */
    private static <T2> void addSubtree(TreeNode<T2> node, java.util.HashSet<TreeNode<T2>> set) {
        set.add(node);
        for (TreeNode<T2> child : node.children) {
            addSubtree(child, set);
        }
    }

    /** 子树是否包含目标节点（实例身份比较） */
    private static <T2> boolean containsNode(TreeNode<T2> node, TreeNode<T2> target) {
        if (node == target) {
            return true;
        }
        for (TreeNode<T2> child : node.children) {
            if (containsNode(child, target)) {
                return true;
            }
        }
        return false;
    }

}

package io.github.madoka520.ae2intelligence.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * 树布局引擎（从 TreeGraphComponent 抽出，组件只负责绘制/命中）：
 * 深度栈把行序列还原为父子树，两遍法布局——自底向上算子树保留带宽
 * （宽节点如机器行不越带），再按带摆放、父子中心对齐。
 */
final class TreeLayout {

    /** 物品图标逻辑尺寸 / 叶距 / 分支间隙 / 兄弟间隙（绘制与布局共用） */
    static final int NODE = 16;
    static final int LEAF_W = 24;
    static final int BRANCH_GAP = 14;
    static final double SIBLING_GAP = LEAF_W - NODE;
    /** 每层逻辑行高基值（绘制侧的屏幕级距会随缩放下限放大） */
    static final int LEVEL_H = 26;

    final List<Node> roots = new ArrayList<>();
    final List<Node> flat = new ArrayList<>();
    int maxDepth = 0;
    int graphWidth = 60;
    int graphHeight = 20;
    private final int viewWidth;
    private double cursor = 8;

    TreeLayout(List<TreeGraphComponent.Entry> entries, int viewWidth) {
        this.viewWidth = viewWidth;
        // 深度栈还原父子：DFS 序行最近一条 depth-1 即父行
        List<Node> stack = new ArrayList<>();
        for (var e : entries) {
            Node node = new Node(e);
            int d = e.depth();
            while (stack.size() > d) {
                stack.remove(stack.size() - 1);
            }
            Node parent = d > 0 && !stack.isEmpty() ? stack.get(d - 1) : null;
            if (parent == null) {
                this.roots.add(node);
            } else {
                parent.children.add(node);
            }
            for (int i = stack.size(); i < d; i++) {
                stack.add(null);
            }
            if (stack.size() == d) {
                stack.add(node);
            } else {
                stack.set(d, node);
            }
            this.flat.add(node);
        }
        this.layout();
    }

    private void layout() {
        this.cursor = 8;
        this.maxDepth = 0;
        for (Node root : this.roots) {
            this.cursor = this.place(root, this.cursor, 0) + SIBLING_GAP;
        }

        if (!this.roots.isEmpty()) {
            // 根节点水平居中（按中心而非左边沿，与 place() 的中心对齐一致）
            double rootCenter = 0;
            for (Node root : this.roots) {
                rootCenter += root.x + nodeContentWidth(root) / 2.0;
            }
            rootCenter /= this.roots.size();
            double graphW = Math.max(this.cursor + 10, viewWidth);
            double shift = graphW / 2.0 - rootCenter;
            for (Node node : this.flat) {
                node.x += shift;
            }
        }

        // 归一化：平移使内容左上角 = (0, 0)，保证 clamp 四个方向正确
        double minLeft = Double.MAX_VALUE;
        double minTop = Double.MAX_VALUE;
        double maxRight = 0;
        double maxBottom = 0;
        for (Node node : this.flat) {
            minLeft = Math.min(minLeft, node.x);
            minTop = Math.min(minTop, node.y);
            maxRight = Math.max(maxRight, node.x + nodeContentWidth(node));
            maxBottom = Math.max(maxBottom, node.y + NODE);
        }
        if (minLeft == Double.MAX_VALUE) {
            minLeft = 0;
            minTop = 0;
            maxRight = viewWidth;
            maxBottom = 0;
        }
        // 平移到原点
        for (Node node : this.flat) {
            node.x -= minLeft;
            node.y -= minTop;
        }
        this.graphWidth = (int) (maxRight - minLeft + 10);
        this.graphHeight = (int) (maxBottom - minTop + 6);

    }


    /** 子节点跨度：各子树宽 + 兄弟间隙 + 分支交界额外间隙（与 place 的摆放逻辑一致） */
    private static boolean equalsBranch(ResourceLocation a, ResourceLocation b) {
        return a == b || (a != null && a.equals(b));
    }

    private double childrenSpan(Node node) {
        double w = 0;
        ResourceLocation lastBranch = null;
        int placed = 0;
        for (Node child : node.children) {
            if (placed > 0) {
                w += SIBLING_GAP;
                ResourceLocation childBranch = child.entry.branchRecipe();
                if (childBranch != null && lastBranch != null && !equalsBranch(childBranch, lastBranch)) {
                    w += BRANCH_GAP;
                }
            }
            if (child.entry.branchRecipe() != null) {
                lastBranch = child.entry.branchRecipe();
            }
            w += this.subtreeWidth(child);
            placed++;
        }
        return w;
    }


    /** 子树保留宽 = max(自身宽, 子节点跨度)：自身较宽（宽机器行少材料）时也预留整带 */
    private double subtreeWidth(Node node) {
        if (node.children.isEmpty()) {
            return nodeContentWidth(node);
        }
        return Math.max(nodeContentWidth(node), this.childrenSpan(node));
    }


    /**
     * 把 node 的子树摆进保留带 [x, x+subtreeWidth)，返回带右缘。
     * 子节点居中起摆，父盒也在带内居中——父永远压不到邻居，且中心与子节点自然对齐。
     */
    private double place(Node node, double x, int depth) {
        node.y = depth * LEVEL_H + 4;
        this.maxDepth = Math.max(this.maxDepth, depth);
        double own = nodeContentWidth(node);
        if (node.children.isEmpty()) {
            node.x = x;
            return x + own;
        }
        double total = this.subtreeWidth(node);
        double span = this.childrenSpan(node);
        double cx = x + (total - span) / 2.0;
        ResourceLocation lastBranch = null;
        int placed = 0;
        for (Node child : node.children) {
            if (placed > 0) {
                cx += SIBLING_GAP;
                ResourceLocation childBranch = child.entry.branchRecipe();
                if (childBranch != null && lastBranch != null && !equalsBranch(childBranch, lastBranch)) {
                    cx += BRANCH_GAP;
                }
            }
            if (child.entry.branchRecipe() != null) {
                lastBranch = child.entry.branchRecipe();
            }
            cx = this.place(child, cx, depth + 1);
            placed++;
        }
        // 父盒在保留带内居中（子节点也居中于带 → 父子中心自动对齐，垂直连线笔直）
        node.x = x + (total - own) / 2.0;
        return x + total;
    }


    /** 节点内容宽（逻辑像素）：机器行 = 机器数×18；物品 = 16；无图标文字回退节点 = 文字宽 + 内边距 */
    static int nodeContentWidth(Node node) {
        if (!node.entry.machines().isEmpty()) {
            return node.entry.machines().size() * (NODE + 2);
        }
        String label = node.entry.label();
        if (label.isEmpty() || !node.entry.stack().isEmpty()) {
            return NODE;
        }
        return net.minecraft.client.Minecraft.getInstance().font.width(label) + 8;
    }

}

final class Node {
        final TreeGraphComponent.Entry entry;
        final List<Node> children = new ArrayList<>();
        double x;
        int y;

        Node(TreeGraphComponent.Entry entry) {
            this.entry = entry;
        }
    }


package io.github.madoka520.ae2intelligence.client.ui.widget;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 树布局引擎（通用，与业务无关）：深度栈把 (深度, 数据) 序列还原为父子树，
 * 两遍法布局——自底向上算子树保留带宽（宽节点如选项行不越带），再按带摆放、
 * 父子中心对齐。布局只产<b>收起态</b>规范几何——机器框悬浮展开由组件侧
 * （TreeGraph 位移覆盖）叠加，不参与布局，避免任何展开/收起引发全局重排。
 * <p>
 * 节点的展示属性（图标/文字/选项行等）在 {@link TreeNode} 构建时经
 * {@link TreeGraph.Presenter} 快照一次，布局只读快照，不回调业务。
 */
final class TreeLayout<T> {

    /** 图标逻辑尺寸 / 叶距 / 分支间隙 / 兄弟间隙（绘制与布局共用） */
    static final int NODE = 16;
    static final int LEAF_W = 24;
    static final int BRANCH_GAP = 14;
    static final double SIBLING_GAP = LEAF_W - NODE;
    /** 每层逻辑行高基值（绘制侧的屏幕级距会随缩放下限放大） */
    static final int LEVEL_H = 26;
    /** 机器框（选项行）图标与外框的内边距：布局宽/高与绘制共用，图标不贴边 */
    static final int OPTION_INSET = 2;
    /** 函数定义框的内边距（cluster inset）：布局保留带与绘制 drawFunctionBox 共用同一常量——
     *  框是布局的一等公民，不预留内边距就会被相邻子树/相邻根的框重叠 */
    static final int BOX_PAD = 5;
    /** 布局侧实际预留的框内边距 = 绘制 pad + 2：覆盖 1px 框线与低倍率下的取整噪声
     *  （绘制 pad 随缩放换算成屏幕像素，低倍率下变小；固定余量保证任意缩放不重叠） */
    static final int BOX_RESERVE = BOX_PAD + 2;
    /** 相邻定义框（独立分量）间的水平间隙：比兄弟间隙宽，分量间视觉可分 */
    static final double DEF_GAP = 16;
    /** 定义带与主树、定义带各行之间隔的空行数（行单位；1.0 = 一个 LEAF 级距） */
    static final double COMPONENT_GAP_ROWS = 1.0;
    /** 定义带行宽下限（逻辑像素）：主树很窄时也按此宽度折行，避免定义挤成一条长线 */
    static final double DEF_STRIP_MIN_WIDTH = 240;
    /** 组块框内边距（逻辑像素，绘制换算基准）：比定义框宽一档，框住整块更舒展（用户要求"框做大"） */
    static final int GROUP_PAD = 9;
    /** 布局侧实际预留的组框内边距 = 绘制 pad + 2（覆盖 1px 框线与低倍率取整噪声，与 BOX_RESERVE 同思想） */
    static final int GROUP_RESERVE = GROUP_PAD + 2;
    /** 组块顶题条高度（逻辑像素）：容纳 16~18px 的模组图标/题文 */
    static final int GROUP_TITLE_H = 20;
    /** 分组模式组块间的空行间隔（行单位）：上行框底内边距 + 视觉间隔 +
     *  下行顶题条 + 框顶内边距（任意缩放不叠字/叠框） */
    static final double GROUP_GAP_ROWS = 1.9;
    /** 分组模式块内相邻根的推进间隙：兄弟间隙 + 两侧组框内边距（框在带内不贴死） */
    static final double GROUP_SIBLING_GAP = SIBLING_GAP + 2 * GROUP_RESERVE;

    final List<TreeNode<T>> roots = new ArrayList<>();
    final List<TreeNode<T>> flat = new ArrayList<>();
    /** 最深内容行（行单位，小数——机器框多行占高会让子树行偏移非整数）；普通树 = 最大深度 + 1 */
    double maxRow = 0;
    int graphWidth = 60;
    private final int viewWidth;
    /** 行内选项每行图标数（超过折行）：布局宽度与行高折算共用 */
    private final int optionWrap;
    /** 分组模式（任一根带 Presenter.groupTitle 分组）：组块垂直堆叠布局，
     *  否则走原有路径（主树 + 定义带）——无分组的图（合成树）完全不受影响 */
    private final boolean anyGrouped;

    /**
     * 由（已快照的）节点序列构建父子树（深度栈还原）并完成两遍法布局。
     *
     * @param collapseTest 子树折叠判定（null = 全不折叠）：组装完父子后、布局前对每个
     *                     有子节点调用；命中则暂存全部子节点（{@link TreeNode#allChildren}，
     *                     布局/绘制/命中不再含其子树，但分支导航等仍可读取）
     */
    TreeLayout(List<TreeNode<T>> nodes, int viewWidth, int optionWrap,
               @Nullable java.util.function.Predicate<TreeNode<T>> collapseTest) {
        this.viewWidth = viewWidth;
        this.optionWrap = optionWrap;
        // 深度栈还原父子：DFS 序行最近一条 depth-1 即父行
        List<TreeNode<T>> stack = new ArrayList<>();
        for (TreeNode<T> node : nodes) {
            int d = node.depth;
            while (stack.size() > d) {
                stack.remove(stack.size() - 1);
            }
            TreeNode<T> parent = d > 0 && !stack.isEmpty() ? stack.get(d - 1) : null;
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
        // 子树折叠（2026-09-14 用户定稿"分支 >5 的节点往下默认收起"）：命中判定的节点
        // 暂存全部子节点——布局/绘制/命中只认 children（折叠后为空），后代标 hidden
        // （未摆放、坐标是残留值，命中测试必须跳过）；allChildren 保留完整数据供
        // 分支导航列表与展开恢复使用
        if (collapseTest != null) {
            for (TreeNode<T> node : this.flat) {
                if (!node.children.isEmpty() && collapseTest.test(node)) {
                    // 折叠下移一层（2026-09-14 用户澄清"不是节点不能展开，是底下的
                    // 子节点不能展开"）：配方分支行（直接子节点）保持可见——玩家能看到
                    // 有哪些配方；收起的是每个分支行自己的子树（材料层及更深）。
                    // folded 标在 hub 上（∧ 角标/左键切换/提示消费），stash 在分支行上
                    node.folded = true;
                    for (TreeNode<T> branch : node.children) {
                        if (!branch.children.isEmpty()) {
                            branch.stashChildren();
                        }
                    }
                }
            }
        }
        this.anyGrouped = this.roots.stream().anyMatch(r -> r.group != null);
        this.layout();
    }

    /** 布局主体：分组模式走 {@link #layoutGrouped}；否则首根（主树）在上，
     * 其余根（函数定义分量）在下方打包成脚注带
     * （graphviz packmode=array 式分量打包：各分量独立保留带，逐个装行，行宽对齐
     * 主树宽、超宽折到下一行——不再与主树同排挤在一角）→ 归一化 + 内容整体居中 */
    private void layout() {
        this.maxRow = 0;
        double left = 8;
        if (this.anyGrouped) {
            this.layoutGrouped(left);
        } else {
            double mainRight = left;
            if (!this.roots.isEmpty()) {
                mainRight = this.place(this.roots.get(0), left, 0);
            }
            if (this.roots.size() > 1) {
                double limit = Math.max(mainRight - left, DEF_STRIP_MIN_WIDTH);
                double cursor = left;
                double row = this.maxRow + COMPONENT_GAP_ROWS;
                for (int i = 1; i < this.roots.size(); i++) {
                    TreeNode<T> def = this.roots.get(i);
                    double width = this.subtreeWidth(def);
                    // 装不下且本行已有分量 → 折行：从当前最深底缘的下一空行起
                    //（this.maxRow 已含本行最高分量；整分量不可拆，单个超宽分量独占一行）
                    if (cursor > left && cursor + width - left > limit) {
                        row = this.maxRow + COMPONENT_GAP_ROWS;
                        cursor = left;
                    }
                    cursor = this.place(def, cursor, row) + DEF_GAP;
                }
            }
        }

        // 归一化：平移使内容左上角 = (0, 0)，内容宽由此起算
        double minLeft = Double.MAX_VALUE;
        double minTop = Double.MAX_VALUE;
        double maxRight = 0;
        double maxBottom = 0;
        for (TreeNode<T> node : this.flat) {
            // boxed 节点的内容范围含两侧框保留内边距（框不被归一化裁到内容原点外）；
            // 分组模式的根同样带组框侧内边距，上缘再加顶题条高度
            double inset = node.boxed ? BOX_RESERVE : 0;
            double topInset = 0;
            if (this.anyGrouped && node.depth == 0) {
                inset = GROUP_RESERVE;
                topInset = GROUP_RESERVE + GROUP_TITLE_H;
            }
            minLeft = Math.min(minLeft, node.x - inset);
            minTop = Math.min(minTop, node.y - topInset);
            maxRight = Math.max(maxRight, node.x + widthOf(node) + inset);
            maxBottom = Math.max(maxBottom, node.y + NODE);
        }
        if (minLeft == Double.MAX_VALUE) {
            minLeft = 0;
            minTop = 0;
            maxRight = viewWidth;
            maxBottom = 0;
        }
        // 平移到原点（maxBottom 只用于归一化界；树高的绘制侧按屏幕级距另行计算）
        for (TreeNode<T> node : this.flat) {
            node.x -= minLeft;
            node.y -= minTop;
        }
        // 内容整体在画布逻辑宽内居中：主树在上、定义带在下，作为一块收尾对齐
        //（取代旧"多根中心均值"——同排多根时它会把主树推离画布中心）
        double contentWidth = maxRight - minLeft;
        double totalWidth = Math.max(contentWidth + 20, viewWidth);
        double centerShift = (totalWidth - contentWidth) / 2;
        for (TreeNode<T> node : this.flat) {
            node.x += centerShift;
        }
        this.graphWidth = (int) totalWidth;
        // 布局终值即动画目标（组件侧会用旧位置覆盖 x/行偏移作动画起点）
        for (TreeNode<T> node : this.flat) {
            node.targetX = node.x;
            node.targetRow = node.rowOffset;
        }
    }

    /** 相邻兄弟间的推进间隙：基础间隙；两边的分组不同时额外加分支部间隙 */
    private static double siblingAdvance(TreeNode<?> prev, TreeNode<?> next) {
        double gap = SIBLING_GAP;
        Object a = prev.branchGroup;
        Object b = next.branchGroup;
        if (a != null && b != null && !a.equals(b)) {
            gap += BRANCH_GAP;
        }
        return gap;
    }

    /**
     * 分组模式布局：种子序里同组<b>连续根</b>并排为一个块（根与根之间按
     * {@link #GROUP_SIBLING_GAP} 推进，两侧各留 {@code BOX_RESERVE} 给组框），
     * 块与块垂直堆叠、间隔 {@link #GROUP_GAP_ROWS} 空行（上行框底 + 顶题条的空间）。
     * 无组根（混布图）自成一块：占位不画框（绘制侧跳过 null 组）
     */
    private void layoutGrouped(double left) {
        double cursor = left;
        double row = 0;
        String group = null;
        boolean placedAny = false;
        for (TreeNode<T> root : this.roots) {
            String g = root.group;
            if (!placedAny || g == null || !g.equals(group)) {
                // 新块另起一行（首个块从 row 0 起）；组内连续根并排
                if (placedAny) {
                    row = this.maxRow + GROUP_GAP_ROWS;
                }
                cursor = left;
                group = g;
            } else {
                cursor += GROUP_SIBLING_GAP;
            }
            this.place(root, cursor + GROUP_RESERVE, row);
            cursor += this.subtreeWidth(root) + 2 * GROUP_RESERVE;
            placedAny = true;
        }
    }

    /** 子节点横向跨度：Σ(各子树保留宽) + 兄弟间隙（相邻分组不同时额外加分组间隙） */
    private double childrenSpan(TreeNode<T> node) {
        double w = 0;
        TreeNode<T> prev = null;
        for (TreeNode<T> child : node.children) {
            if (prev != null) {
                w += siblingAdvance(prev, child);
            }
            w += this.subtreeWidth(child);
            prev = child;
        }
        return w;
    }

    /** 子树保留宽 = max(自身宽, 子节点跨度)；boxed 节点（定义框）再预留两侧框内边距
     *  （cluster inset：框在保留带内，邻居/相邻根的带互不侵入 → 框不可能重叠） */
    private double subtreeWidth(TreeNode<T> node) {
        double inner = node.children.isEmpty()
                ? widthOf(node)
                : Math.max(widthOf(node), this.childrenSpan(node));
        return node.boxed ? inner + 2 * BOX_RESERVE : inner;
    }

    /**
     * 把 node 的子树摆进保留带 [x, x+subtreeWidth)，返回带右缘。
     * 子节点居中起摆，父盒也在带内居中——父永远压不到邻居，且中心与子节点自然对齐。
     * boxed 节点的带比内容宽两侧各 BOX_RESERVE，内容整体右移一个 inset 起摆。
     */
    private double place(TreeNode<T> node, double x, double row) {
        node.rowOffset = row;
        node.y = (int) (row * LEVEL_H) + 4;
        this.maxRow = Math.max(this.maxRow, row + this.occupiedRows(node));
        double own = widthOf(node);
        double total = this.subtreeWidth(node);
        double pad = node.boxed ? BOX_RESERVE : 0;
        if (node.children.isEmpty()) {
            node.x = x + pad;
            return x + total;
        }
        double span = this.childrenSpan(node);
        double cx = x + pad + (total - 2 * pad - span) / 2.0;
        // 子树行起点 = 本行 + 本节点占用行数：普通节点 1 行（与按深度等距的旧行为完全一致），
        // 机器框按折行行数占高（多行框不再压住下排子节点）
        double childRow = row + this.occupiedRows(node);
        TreeNode<T> prev = null;
        for (TreeNode<T> child : node.children) {
            if (prev != null) {
                cx += siblingAdvance(prev, child);
            }
            cx = this.place(child, cx, childRow);
            prev = child;
        }
        // 父盒在保留带内居中（子节点也居中于带 → 父子中心自动对齐，垂直连线笔直）
        node.x = x + pad + (total - 2 * pad - own) / 2.0;
        return x + total;
    }

    /** 节点占用的行数：恒 1——布局只产<b>收起态</b>规范几何，机器框展开的多行占高
     *  由组件侧位移覆盖叠加到展开节点的后代上（TreeGraph.expandAnims），
     *  展开不再参与布局（不会引发重定心级联/定义带重排） */
    private double occupiedRows(TreeNode<T> node) {
        return 1;
    }

    /**
     * 节点内容宽（逻辑像素，<b>收起态</b>规范）：机器框 = 单图标宽；自绘/物品 = 16；
     *  无图标文字回退节点 = 文字宽 + 内边距。机器框展开态宽另见 {@link #expandedOptionWidth}
     */
    static int nodeContentWidth(TreeNode<?> node, int optionWrap) {
        if (!node.options.isEmpty()) {
            return NODE;   // 收起态 = 单图标节点，与物品节点同尺寸（图标居中）
        }
        if (node.customPaint) {
            // 自绘节点按标准节点宽（text 只是展示层标记，不参与排版）
            return NODE;
        }
        if (node.text.isEmpty() || !node.icon.isEmpty()) {
            return NODE;
        }
        return Minecraft.getInstance().font.width(node.text) + 8;
    }

    /** 机器框<b>展开态</b>内容宽（逻辑像素）：每行 optionWrap 个图标折行后的最宽行
     *  （末列不留间距 → 内边距左右对称）。供组件侧位移覆盖（ΔW）与框体插值共用 */
    static int expandedOptionWidth(int optionCount, int optionWrap) {
        int perLine = Math.min(optionCount, optionWrap);
        return perLine * (NODE + 2) - 2 + 2 * OPTION_INSET;
    }

    /** 机器框<b>展开态</b>占用行数（行单位，>=1）：折行行高折算成行。展开多占的
     *  行数 = 本值 - 1，由组件侧叠加到展开节点后代的行偏移上 */
    static double expandedOptionRows(int optionCount, int optionWrap) {
        int lines = (optionCount + optionWrap - 1) / optionWrap;
        double height = (lines * (NODE + 2) - 2 + 2 * OPTION_INSET) / (double) LEVEL_H;
        return Math.max(1, height);
    }

    /** 节点内容占宽（文字/图标/行内选项，委托 nodeContentWidth——收起态规范） */
    private int widthOf(TreeNode<T> node) {
        return nodeContentWidth(node, this.optionWrap);
    }
}

/**
 * 布局节点：包裹业务数据，携带布局坐标（x = 当前显示位置，targetX = 布局目标位置，
 * 两者分离供展开/收起的推让动画插值；y = 顶层基线）。
 * 展示属性经 {@link TreeGraph.Presenter} 在构建时快照一次，布局/绘制直接读。
 */
final class TreeNode<T> {

    final T data;
    final int depth;
    final List<TreeNode<T>> children = new ArrayList<>();
    /** 折叠暂存的全部子节点（null = 未折叠）：折叠时 children 清空、完整列表挪到这里；
     *  分支导航列表/展开恢复读它，布局/绘制/命中只认 children */
    @Nullable
    List<TreeNode<T>> allChildren;
    /** 折叠隐藏的节点（未参与布局摆放，坐标是残留值）：命中测试跳过 */
    boolean hidden;
    /** 本节点触发折叠（分支超限 hub 的标记，2026-09-14 澄清语义）：直接子节点
     *  （配方分支行）可见，各分支行的子树已 stash——∧ 角标/左键切换/提示消费 */
    boolean folded;

    // ---------- Presenter 快照（构建时一次取值） ----------
    /** 物品图标（空 = 自绘/文字回退节点） */
    final ItemStack icon;
    /** 文字回退内容（空 = 非文字节点） */
    final String text;
    /** 状态色（方框底/描边） */
    final int color;
    /** 右下角数量角标（<=1 不显示） */
    final int badge;
    /** 非物品图标（自绘渲染路径） */
    final boolean customPaint;
    /** 行内可点选选项（空列表 = 普通节点） */
    final List<TreeGraph.NodeOption> options;
    /** 分组标记：相邻兄弟不同组时布局额外加间隙（如配方分支） */
    final Object branchGroup;
    /** 分组定义框标记（Presenter.boxed 快照）：子树画在半透明框里 */
    final boolean boxed;
    /** 组块框分组（Presenter.groupTitle 快照）：非 null 的连续根并排为一块、整块画框+顶题 */
    final String group;

    double x;
    double targetX;
    int y;
    /** 布局行偏移（行单位，小数：机器框展开多行占高让子树行位下移；普通树 == depth） */
    double rowOffset;
    /** 行偏移的动画目标（推让动画：x 与行偏移都插值） */
    double targetRow;
    /** 本帧展开位移场叠加量（draw 头部每帧重算，0 = 无叠加）：位置合成 =
     *  规范布局 + 叠加；推让动画的收敛目标同样按"规范+叠加"算——否则动画与
     *  位移场互相覆写、完成检测被叠加量糊住永不收敛（跳转起飞死等的根因） */
    double overlayDx;
    double overlayRow;

    TreeNode(TreeGraph.Seed<T> seed, TreeGraph.Presenter<T> presenter) {
        this.data = seed.data();
        this.depth = seed.depth();
        this.icon = presenter.icon(this.data);
        this.text = presenter.text(this.data);
        this.color = presenter.color(this.data);
        this.badge = presenter.badge(this.data);
        this.customPaint = presenter.customPaint(this.data);
        this.options = presenter.options(this.data);
        this.branchGroup = presenter.branchGroup(this.data);
        this.boxed = presenter.boxed(this.data);
        this.group = presenter.groupTitle(this.data);
    }

    /** 折叠子树：children 完整挪到 allChildren（含全部后代标 hidden）——展开走
     *  重新 relayout（按折叠集合重建），不反向恢复实例 */
    void stashChildren() {
        this.allChildren = new ArrayList<>(this.children);
        this.children.clear();
        this.markHidden(this.allChildren);
    }
    /** 递归标记折叠后代为 hidden（命中测试跳过未摆放节点） */
    private void markHidden(List<TreeNode<T>> nodes) {
        for (TreeNode<T> node : nodes) {
            node.hidden = true;
            node.markHidden(node.children);
        }
    }
}

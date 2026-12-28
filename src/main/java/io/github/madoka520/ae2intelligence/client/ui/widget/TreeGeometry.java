package io.github.madoka520.ae2intelligence.client.ui.widget;

import io.github.madoka520.ae2intelligence.client.ui.DiamondSpan;
import static io.github.madoka520.ae2intelligence.client.ui.widget.TreeLayout.LEVEL_H;
import static io.github.madoka520.ae2intelligence.client.ui.widget.TreeLayout.NODE;

/**
 * 树的屏幕几何（通用，与业务无关）：把 {@link TreeLayout} 的布局坐标换算成屏幕坐标
 * （横向间距 / 层级级距 / 图标与外框尺寸随缩放的变化，菱形节点按外接框撑开），并给出
 * 节点方框、机器框格位、定义框的屏幕矩形与命中判定。只读所属 {@link TreeGraph} 的当前
 * 状态（画布视口、Style、是否含菱形节点、机器框展开进度），自己不存状态；绘制与命中
 * 恒用同一套公式（SPEC S-44 / S-55）。
 */
final class TreeGeometry<T> {

    /** 所属的树（读画布缩放/平移、样式里的每行图标数、是否含菱形节点、机器框展开进度） */
    private final TreeGraph<T> graph;

    TreeGeometry(TreeGraph<T> graph) {
        this.graph = graph;
    }

    /** 树内容缩放后的像素宽（graphWidth × 横向屏幕间距，与 screenX 同口径） */
    int contentWidth() {
        return (int) (this.graph.graphWidth * this.pitchX());
    }

    /** 树内容缩放后的像素高：按屏幕级距公式计算，与 screenY 保持一致 */
    int contentHeight() {
        return this.contentHeightAt(this.graph.canvas.zoom());
    }

    /** 指定缩放下的内容屏幕高（{@link #contentHeight} 的显式缩放版，"收"的整树适配
     *  逐档试算用）：与 screenY 的屏幕级距保持一致（低倍率下比 graphHeight*zoom 更高）；
     *  maxRow 含最深行占用的整行（普通树 == 最大深度 + 1，与旧公式等价） */
    int contentHeightAt(double zoom) {
        // 最深一行的底缘：矩形图沿用原式（4 + NODE + 6 个逻辑像素）；菱形图的外接框
        // 比逻辑行高大得多，按真实外框算（SPEC S-55）
        double below = this.graph.anyDiamond
                ? Math.round(4 * zoom) + this.nodeOuterAt(zoom)
                : (4 + NODE + 6) * zoom;
        return (int) Math.round((this.graph.maxRow - 1) * this.levelPitchAt(zoom) + below);
    }

    /** 节点方框左上角的屏幕 X：布局坐标 × 横向屏幕间距 + 平移 + 画布原点。
     *  横向不直接用 zoom——低倍率下帧相对变大（frameSize 反向补偿），列带
     *  （LEAF_W=24 逻辑）×zoom 会装不下长大的帧，间距下限兜住相邻帧不重叠
     *  （与纵向 levelPitchScreen 的下限思想对称）。菱形节点的外接框以同一中心
     *  向外扩，左上角回退 diamondInset */
    int screenX(TreeNode<T> node) {
        return this.graph.canvas.originX() + (int) Math.round(node.x * this.pitchX()) + this.graph.canvas.panX()
                - this.diamondInset(node);
    }

    /** 横向屏幕间距：max(zoom, (外框+间隙)/LEAF_W) —— 帧在低倍率下长大/钳制时
     *  横向跟着展开，并保证相邻帧之间恒有间隙（曾只有帧宽下限 → 贴在一起） */
    double pitchX() {
        return this.pitchXAt(this.graph.canvas.zoom());
    }

    /** 指定缩放下的横向屏幕间距（根节点居中按 100% 换算时用）：相邻<b>外框</b>的间隙
     *  下限 = 矩形 2px / 菱形 4px（顶点对顶点，尖角之间看着本来就稀） */
    double pitchXAt(double zoom) {
        int outer = this.nodeOuterAt(zoom);
        return Math.max(zoom, (outer + (this.graph.anyDiamond ? 4 : 2)) / (double) TreeLayout.LEAF_W);
    }

    /** 节点方框左上角的屏幕 Y：行偏移 × 屏幕级距（不直接缩放布局 Y，见方法体内说明）。
     *  行偏移对普通树就是深度；机器框多行占高让子树行位下移（小数行） */
    int screenY(TreeNode<T> node) {
        // 低倍率下 26*zoom 会把层间空隙压到 2~3px，竖向连线细得像断裂；
        // 改为屏幕级距展开：保证父框底与子框顶之间至少留出画连线的空隙
        return this.graph.canvas.originY() + (int) Math.round(node.rowOffset * this.levelPitchScreen() + 4 * this.graph.canvas.zoom())
                + this.graph.canvas.panY() - this.diamondInset(node);
    }

    /** 屏幕上的层级间距：常规随缩放，但不小于 方框+12px（连线至少有 ~5px 竖向长度） */
    int levelPitchScreen() {
        return this.levelPitchAt(this.graph.canvas.zoom());
    }

    /** 指定缩放下的层级间距（"收"的整树适配按它试算内容高）：下限 = 外框 + 11px */
    int levelPitchAt(double zoom) {
        return (int) Math.max(LEVEL_H * zoom, this.nodeOuterAt(zoom) + 11.0);
    }

    /** 节点方框外沿的屏幕尺寸：统一 = 图标整像素尺寸 + 3（图标整数居中，两侧各 1px
     *  余量——方块 3D 模型的 GUI 渲染可超出自身四边形 1~2px；材料自绘经 iconPad
     *  同样整数居中，所有类型节点外框同尺寸，NEVER 再分紧/宽两档——曾致流体节点
     *  比物品"小一圈"，用户实锤） */
    int frameSize() {
        return this.iconPx() + 3;
    }

    /** 节点<b>外框</b>边长（含 1px 描边）在指定缩放下的值：矩形 = 图标 + 4（内容框
     *  自己）；图里有菱形节点时按菱形外接框 2r 算——间距下限要让最大的那种节点也放得下
     *  （SPEC S-55） */
    int nodeOuterAt(double zoom) {
        int icon = this.iconPxAt(zoom);
        return this.graph.anyDiamond ? 2 * DiamondSpan.radius(icon) : icon + 4;
    }

    /** 节点是否画成菱形外框：Presenter 标记 + 方形内容（机器行/文字回退恒矩形） */
    static <T2> boolean isDiamond(TreeNode<T2> node) {
        return node.diamond && node.options.isEmpty() && contentOf(node) != Content.TEXT;
    }

    /** 菱形节点的外接框（含描边 2r）比内容框（含描边 iconPx+4）每边宽出的量 ≈ 图标
     *  边长的一半（差 iconPx，偶数边长两侧各半；奇数边长差 iconPx+1，右下多出的那
     *  1px 来自图标相对角点中心的半像素偏移）；矩形节点 = 0 */
    int diamondInset(TreeNode<T> node) {
        return isDiamond(node) ? this.iconPx() / 2 : 0;
    }

    /** 方形节点（非机器行、非文字回退）的方框尺寸：矩形 = frameSize；菱形 = 外接框
     *  （含描边 2r——与矩形同口径记"不含最右/最下那圈描边"的 2r−1，描边画在 sx-1 与
     *  sx+bw-1 上，命中/连线/定义框包围盒都按外接框走） */
    int squareBox(TreeNode<T> node) {
        return isDiamond(node) ? 2 * DiamondSpan.radius(this.iconPx()) - 1 : this.frameSize();
    }

    /** 方框外沿的屏幕宽度：常规节点 = 方形尺寸；机器框 = 收起宽与展开网格宽按
     *  {@link TreeGraph#expandProgressOf} 插值（与位移场同一进度——空间腾多少框长多少，
     *  过渡任意瞬间不压邻居）；文字回退节点 = 内容缩放宽（不小于方形尺寸）。
     *  机器框内容按 iconZoom（带下限）缩放——图标网格用同一缩放，框用原始 zoom 会在
     *  低于下限时继续变小、图标停住 → 图标溢出框（用户实锤：缩放过程中机器溢出） */
    int boxWidth(TreeNode<T> node) {
        if (!node.options.isEmpty()) {
            double p = this.graph.expandProgressOf(node);
            double z = this.iconZoom();
            if (p >= 1) {
                return Math.max(this.frameSize(), (int) Math.round(
                        TreeLayout.expandedOptionWidth(node.options.size(), this.graph.style.optionWrap()) * z));
            }
            if (p > 0) {
                double w = TreeLayout.NODE + (TreeLayout.expandedOptionWidth(
                        node.options.size(), this.graph.style.optionWrap()) - TreeLayout.NODE) * p;
                return Math.max(this.frameSize(), (int) Math.round(w * z));
            }
            return Math.max(this.frameSize(), (int) Math.round(TreeLayout.NODE * z));
        }
        // 菱形节点恒为方形外接框（材料叶子/展开节点带着 label 走自绘，不能落进文字宽分支）
        if (isDiamond(node)) {
            return this.squareBox(node);
        }
        if (node.text.isEmpty() || !node.icon.isEmpty()) {
            return this.frameSize();
        }
        return Math.max(this.frameSize(), (int) Math.round(
                TreeLayout.nodeContentWidth(node, this.graph.style.optionWrap()) * this.graph.canvas.zoom()));
    }

    /** 方框外沿的屏幕高度：机器框按 {@link TreeGraph#expandProgressOf} 在一行高与折行高之间
     *  插值——后代行偏移用同一进度下移（ΔRows·p），框底与子行 NEVER 倒挂
     *  （连线倒挂守卫永不触发 = 无闪烁）；其余 = 方形尺寸 */
    int boxHeight(TreeNode<T> node) {
        if (node.options.isEmpty()) {
            return this.squareBox(node);
        }
        double p = this.graph.expandProgressOf(node);
        if (p <= 0) {
            return this.frameSize();
        }
        int collapsed = this.frameSize();
        int lines = (node.options.size() + this.graph.style.optionWrap() - 1) / this.graph.style.optionWrap();
        int expanded = Math.max(this.frameSize(), (int) Math.round(
                (lines * (NODE + 2) - 2 + 2 * TreeLayout.OPTION_INSET) * this.iconZoom()) + 2);
        if (p >= 1) {
            return expanded;
        }
        return (int) Math.round(collapsed + (expanded - collapsed) * p);
    }

    /** 方框命中判断（含 1px 描边余量；点击命中与悬停高亮共用同一几何） */
    static boolean inFrame(double gx, double gy, int sx, int sy, int bw, int size) {
        return gx >= sx - 1 && gx < sx + bw && gy >= sy - 1 && gy < sy + size;
    }

    /** 节点命中（点击与悬停共用，SPEC S-55）：矩形节点 = 方框外沿；菱形节点 = 外接框里
     *  居中的<b>内容框</b>（图标那一圈矩形——与画矩形框时完全相同的区域）。菱形的四个
     *  尖角只是装饰、不参与命中：NEVER 改用外接框，四个空角会把空白处的拖拽变成节点
     *  手势（误触截断/选分支） */
    boolean inNodeFrame(TreeNode<T> node, double gx, double gy) {
        if (!isDiamond(node)) {
            return inFrame(gx, gy, this.screenX(node), this.screenY(node),
                    this.boxWidth(node), this.boxHeight(node));
        }
        // 内容框 = 外接框缩进 diamondInset 后的 frameSize 见方矩形（图标 + 3，与矩形
        // 节点同一个框、同一个原点公式）
        int fs = this.frameSize();
        int inset = this.diamondInset(node);
        return inFrame(gx, gy, this.screenX(node) + inset, this.screenY(node) + inset, fs, fs);
    }

    /** 选项行里一个图标的屏幕矩形（绘制与命中共用同一几何：pitch = 图标 16px + 2px 间距） */
    record IconRect(int x, int y, int size) {

        /** 点是否落在图标矩形内（命中范围含 1px 描边余量，与方框命中一致） */
        boolean contains(double gx, double gy) {
            return gx >= this.x - 1 && gx < this.x + this.size && gy >= this.y - 1 && gy < this.y + this.size;
        }
    }

    /** 机器框里第 index 个图标的屏幕矩形（绘制与命中共用同一几何）：
     *  收起态 = 单图标在方框内居中（与物品节点同观感）；展开态 = 每 optionWrap 个一行
     *  折行网格——格位恒按最终网格几何，过渡期未"长出"的格位由 {@link #slotVisible} 过滤 */
    IconRect optionIconRect(TreeNode<T> node, int index) {
        int iw = Math.max(1, (int) Math.round(NODE * this.iconZoom()));
        int sx = this.screenX(node);
        int sy = this.screenY(node);
        if (this.graph.expandProgressOf(node) <= 0) {
            // 收起态单图标居中：floor 保持整数原点（宽松帧内两侧各 1px 余量）
            return new IconRect(sx + Math.max(0, (this.boxWidth(node) - iw - 1) / 2),
                    sy + Math.max(0, (this.boxHeight(node) - iw - 1) / 2), iw);
        }
        int pitch = Math.max(1, (int) Math.round((NODE + 2) * this.iconZoom()));
        int pad = Math.max(1, (int) Math.round(TreeLayout.OPTION_INSET * this.iconZoom()));
        int line = index / this.graph.style.optionWrap();
        int col = index % this.graph.style.optionWrap();
        return new IconRect((int) Math.round(sx + pad + col * pitch), sy + pad + line * pitch, iw);
    }

    /** 节点内容形态：选项行 / 自绘节点 / 文字回退（图标缺失）/ 物品图标 */
    enum Content {
        OPTIONS, CUSTOM, TEXT, ITEM
    }

    /** 判定节点的内容形态（选项行优先，其次自绘标记，图标缺失才回退文字） */
    static <T> Content contentOf(TreeNode<T> node) {
        if (!node.options.isEmpty()) {
            return Content.OPTIONS;
        }
        if (node.customPaint) {
            return Content.CUSTOM;
        }
        // 图标缺失（模组未装）才回退文字
        return !node.text.isEmpty() && node.icon.isEmpty() ? Content.TEXT : Content.ITEM;
    }

    /** 定义框顶部 header 带高度（屏幕像素）：住"::定义"标签 + 返回按钮；空间取自
     *  组件间隙行（COMPONENT_GAP_ROWS=1 行 ≥26px），框内节点不为其让位。
     *  2026-09-18 用户定稿"函数块里要有 header 块，返回按钮放在里面" */
    int functionHeaderH() {
        return Math.max(12, (int) Math.round(10 * this.graph.canvas.zoom()));
    }

    /**
     * 定义框的屏幕外沿矩形 {x0, y0, x1, y1}：子树包围盒外扩 pad + 顶部 header 带
     * （{@link #functionHeaderH}）。绘制（drawFunctionBox）/返回按钮锚定/落地高亮
     * 三方共用——曾三处各算各的几何致高亮框与实际框错位（2026-09-18 用户实锤），
     * 几何收敛单一权威
     */
    int[] functionBoxScreenBounds(TreeNode<T> node) {
        int[] bounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        this.subtreeBounds(node, bounds);
        // 绘制 pad 随缩放换算成屏幕像素（布局预留是逻辑像素，缩小时跟着缩；
        // 布局侧 BOX_RESERVE 比本值多 2px 余量，任意缩放不重叠）
        int pad = Math.max(1, (int) Math.round(TreeLayout.BOX_PAD * this.graph.canvas.zoom()));
        int header = this.functionHeaderH();
        return new int[]{bounds[0] - pad, bounds[1] - pad - header, bounds[2] + pad, bounds[3] + pad};
    }

    /** 递归收集子树的屏幕包围盒（bounds = [minX, minY, maxX, maxY]，与绘制方框几何严格一致：
     *  方框含 1px 描边，范围 = [sx-1, sx+bw] × [sy-1, sy+size]） */
    void subtreeBounds(TreeNode<T> node, int[] bounds) {
        int sx = this.screenX(node);
        int sy = this.screenY(node);
        bounds[0] = Math.min(bounds[0], sx - 1);
        bounds[1] = Math.min(bounds[1], sy - 1);
        bounds[2] = Math.max(bounds[2], sx + this.boxWidth(node));
        bounds[3] = Math.max(bounds[3], sy + this.boxHeight(node));
        for (TreeNode<T> child : node.children) {
            this.subtreeBounds(child, bounds);
        }
    }

    /** 贴图缩停下限：zoom 低于此值时物品/机器/流体图标与方框不再缩小（间距继续缩，
     *  横纵级距的下限公式自适应放大的帧）。暂定 0.6——UI 右下角有缩放读数，
     *  用户实测后报值定档 */
    static final double MIN_ICON_ZOOM = 0.6;

    /** 图标/方框的实际渲染缩放（带下限） */
    double iconZoom() {
        return Math.max(this.graph.canvas.zoom(), MIN_ICON_ZOOM);
    }

    /** 图标的屏幕像素尺寸：round(16×zoom)——贴图四边形恒为整像素；
     *  <b>整数倍缩放（16 的倍数档）+ 半像素原点会让 NEAREST 采样恰好丢掉
     *  最右/最下一排像素（用户实锤：整倍档必有右下缝），所以原点也必须整像素对齐 */
    int iconPx() {
        return this.iconPxAt(this.graph.canvas.zoom());
    }

    /** 指定缩放下的图标屏幕像素尺寸（缩放先钳到缩停下限）——外框/间距按任意缩放试算用 */
    int iconPxAt(double zoom) {
        return Math.max(1, (int) Math.round(NODE * Math.max(zoom, MIN_ICON_ZOOM)));
    }

    /** 图标渲染缩放 = 整数量化尺寸 / 16px 基准（原点整像素 + 尺寸整像素 = 边缘不丢） */
    float iconScale() {
        return this.iconPx() / (float) NODE;
    }
    /** 展开过渡中格位是否已"长出"：图标矩形整体落在当前框体内才可见/可点
     *  （绘制与命中共用——框长到哪格位出到哪，不会点到看不见的机器） */
    boolean slotVisible(TreeNode<T> node, int index) {
        IconRect icon = this.optionIconRect(node, index);
        return icon.x() + icon.size() <= this.screenX(node) + this.boxWidth(node)
                && icon.y() + icon.size() <= this.screenY(node) + this.boxHeight(node);
    }

}

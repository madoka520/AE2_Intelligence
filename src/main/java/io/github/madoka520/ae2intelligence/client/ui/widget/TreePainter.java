package io.github.madoka520.ae2intelligence.client.ui.widget;

import io.github.madoka520.ae2intelligence.client.ui.DiamondSpan;
import io.github.madoka520.ae2intelligence.client.ui.PixelShapes;
import io.github.madoka520.ae2intelligence.client.ui.StackSizeRenderer;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * 树的绘制（通用，与业务无关）：按层画定义框与组块框 → 节点（连线、状态色框、多配方刻线、
 * 内容、数量角标、悬停高亮）→ 跳转落地增辉 → 右下角 HUD（定位按钮 + 缩放读数）。
 * 几何全部取自 {@link TreeGeometry}；画的过程中顺带把悬停目标（节点 / 行内选项 / 组块题条）
 * 和按钮的命中矩形记回所属的 {@link TreeGraph}（点击路由、tooltip、机器框展开都读它们）。
 * 每帧的调用顺序由 {@link TreeGraph#draw} 编排。
 */
final class TreePainter<T> {

    /** 所属的树（读画布/Presenter/Style/Session/节点表，写回悬停目标与命中矩形） */
    private final TreeGraph<T> graph;
    /** 屏幕几何（与所属的树共用同一份） */
    private final TreeGeometry<T> geometry;

    TreePainter(TreeGraph<T> graph) {
        this.graph = graph;
        this.geometry = graph.geometry;
    }

    /** 右下角定位按钮的图标材质（MDI crosshairs-gps 烘焙，16×16，Apache-2.0） */
    private static final net.minecraft.resources.ResourceLocation LOCATE_ICON =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                    "ae2intelligence", "textures/gui/locate.png");

    // ---------- 自绘 HUD/浮层配色（具名常量——魔法数字防漂移，2026-09-18 定稿） ----------
    /** HUD 按钮常态底色（深空灰蓝） */
    private static final int HUD_BG = 0xFF262B36;
    /** HUD 按钮悬停底色 */
    private static final int HUD_BG_HOVER = 0xFF3D4759;
    /** HUD 边框/导航面板边线常态色（蓝灰） */
    static final int HUD_EDGE = 0xFF4A5568;
    /** HUD 边框悬停色（亮蓝灰） */
    private static final int HUD_EDGE_HOVER = 0xFF9FB6D9;
    /** HUD 次级文字色（缩放读数/迷你合成表箭头） */
    static final int HUD_TEXT = 0xFFA8A8B8;
    /** 返回按钮常态/悬停底色（深空微透） */
    private static final int BACK_BG = 0xA00E141C;
    private static final int BACK_BG_HOVER = 0xD0121A24;
    /** 定义框 header 带的本色增辉 alpha（~31% 透明叠在框体上方） */
    private static final int HEADER_TINT_ALPHA = 0x50000000;

    /**
     * 定义框层（先于全部节点/连线，后画的盖其上；嵌套定义按 DFS 序外框先画）：
     * 视口剔除 + 框体绘制 + 跳转落地框 header 右端的返回按钮（更新 this.graph.backBtn）
     */
    void drawFunctionLayer(OwoUIDrawContext context, int mouseX, int mouseY) {
        this.graph.backBtn = null;
        int fvx = this.graph.canvas.x(), fvy = this.graph.canvas.y();
        int fvr = fvx + this.graph.canvas.width(), fvb = fvy + this.graph.canvas.height();
        for (TreeNode<T> node : this.graph.flat) {
            if (node.boxed) {
                // 定义框剔除：包围盒与视口不相交则整框不画（返回按钮锚也一样跳过——
                // 屏外的框本来不可见）
                int[] fb = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
                this.geometry.subtreeBounds(node, fb);
                if (fb[0] > fvr || fb[2] < fvx || fb[1] > fvb || fb[3] < fvy) {
                    continue;
                }
                this.drawFunctionBox(context, node);
                if (node == this.graph.viewport.jumpTargetNode && !this.graph.session.jumpBack.isEmpty()) {
                    this.drawBackButton(context, node, mouseX, mouseY);
                }
            }
        }
    }

    /** 返回按钮 = 10px 小角标，住定义框 header 带右端（2026-09-18 用户定稿
     *  "函数块里要有 header 块，返回按钮放在里面"）：深空底 + 1px 描边
     *  （常态暗青/悬停亮青）+ ← 人字箭头；更新 this.graph.backBtn 命中矩形 */
    private void drawBackButton(OwoUIDrawContext context, TreeNode<T> node, int mouseX, int mouseY) {
        int[] box = this.geometry.functionBoxScreenBounds(node);
        int bx = box[2] - 2 - 10;
        int by = box[1] + (this.geometry.functionHeaderH() - 10) / 2;
        boolean hov = mouseX >= bx && mouseX < bx + 10 && mouseY >= by && mouseY < by + 10;
        this.graph.backBtn = new int[]{bx, by, 10, 10};
        int accent = hov ? this.graph.style.selectedTint() : this.graph.style.line();
        context.fill(bx + 1, by + 1, bx + 9, by + 9, hov ? BACK_BG_HOVER : BACK_BG);
        context.fill(bx, by, bx + 10, by + 1, accent);
        context.fill(bx, by + 9, bx + 10, by + 10, accent);
        context.fill(bx, by, bx + 1, by + 10, accent);
        context.fill(bx + 9, by, bx + 10, by + 10, accent);
        // ← 人字头（绕中心 by+5 对称展开）+ 尾杆
        for (int k = 0; k < 3; k++) {
            context.fill(bx + 3 + k, by + 5 - k, bx + 4 + k, by + 6 - k, accent);
            context.fill(bx + 3 + k, by + 5 + k, bx + 4 + k, by + 6 + k, accent);
        }
        context.fill(bx + 5, by + 5, bx + 8, by + 6, accent);
    }

    /** 跳转定义后的落地高亮（一次性自增辉）：到期自动熄灭 */
    void drawHighlight(OwoUIDrawContext context) {
        if (this.graph.highlightNode != null) {
            long now = System.currentTimeMillis();
            if (now >= this.graph.session.highlightUntil) {
                this.graph.highlightNode = null;
            } else {
                this.drawHighlightFlash(context, this.graph.highlightNode, now);
            }
        }
    }

    /** 右下角 HUD：定位按钮（顶级节点居中 + 缩放回 100%，图标=脚本生成的像素画
     *  14×14 圆环+四向刻度+中心点——字体烘焙在 16~20px 观感不稳，自绘一步到位）+
     *  缩放百分比读数；更新 this.graph.locateBtn 命中矩形 */
    void drawHud(OwoUIDrawContext context, int mouseX, int mouseY) {
        var font = Minecraft.getInstance().font;
        int hh = 16;
        int bw = 16;
        int btnX = this.graph.canvas.originX() + this.graph.canvas.width() - 6 - bw;
        int btnY = this.graph.canvas.originY() + this.graph.canvas.height() - 6 - hh;
        boolean btnHover = mouseX >= btnX && mouseX < btnX + bw && mouseY >= btnY && mouseY < btnY + hh;
        this.graph.locateBtn = new int[]{btnX, btnY, bw, hh};
        context.fill(btnX, btnY, btnX + bw - 1, btnY + hh - 1, btnHover ? HUD_BG_HOVER : HUD_BG);
        context.fill(btnX - 1, btnY - 1, btnX + bw, btnY, btnHover ? HUD_EDGE_HOVER : HUD_EDGE);
        context.fill(btnX - 1, btnY + hh - 1, btnX + bw, btnY + hh, btnHover ? HUD_EDGE_HOVER : HUD_EDGE);
        context.fill(btnX - 1, btnY, btnX, btnY + hh - 1, btnHover ? HUD_EDGE_HOVER : HUD_EDGE);
        context.fill(btnX + bw - 1, btnY, btnX + bw, btnY + hh - 1, btnHover ? HUD_EDGE_HOVER : HUD_EDGE);
        context.blit(LOCATE_ICON, btnX + 1, btnY + 1, 14, 14, 0, 0, 14, 14, 14, 14);
        String zoomText = Math.round(this.graph.canvas.zoom() * 100) + "%";
        float hs = 0.75f;
        float zw = font.width(zoomText) * hs;
        context.drawText(Component.literal(zoomText), btnX - 8 - zw, btnY + (hh - 8 * hs) / 2.0f, hs, HUD_TEXT);
    }

    /**
     * 画一个节点（绘制顺序有意为之，后画的盖住先画的）：
     * 子树连线（转角被上层方框盖住更干净）→ 状态色框（半透明底 + 描边，矩形或菱形）→
     * 多配方取景刻线 → 内容（选项行/自绘/文字/物品）→ 右下角数量角标 →
     * 悬停高亮并记录悬停目标。
     */
    void drawNode(OwoUIDrawContext context, TreeNode<T> node, int mouseX, int mouseY) {
        int size = this.geometry.boxHeight(node);      // 方框外沿高度（机器框随折行加高）
        int bw = this.geometry.boxWidth(node);         // 方框外沿宽度（机器框/文字回退节点随内容加宽）
        int sx = this.geometry.screenX(node);          // 方框左上
        int sy = this.geometry.screenY(node);
        // 菱形节点（SPEC S-55）：sx/sy/bw/size 是外接框（含描边 2r×2r），中心像素角点在
        // 外接框正中；内容框 = 外接框每边缩进 diamondInset 后居中的那圈矩形
        boolean diamond = TreeGeometry.isDiamond(node);
        int r = (bw + 1) / 2;
        int cx = sx - 1 + r;
        int cy = sy - 1 + r;
        int inset = this.geometry.diamondInset(node);

        // 视口剔除（懒渲染，2026-09-14 用户定稿"屏幕外面的先不渲染"）：屏幕外的节点
        // 不画本体（物品 3D 渲染是最大开销）、不参与悬停；子树恒在本节点<b>下方</b>——
        // 底部出界可整枝剪掉递归，上/左/右出界仍递归（子节点可能进屏）
        int vx = this.graph.canvas.x(), vy = this.graph.canvas.y();
        int vr = vx + this.graph.canvas.width(), vb = vy + this.graph.canvas.height();
        final int margin = 40;
        if (sy - margin > vb) {
            return;   // 整枝在视口下方：子孙全在更下方
        }
        boolean offscreen = sx + bw < vx - margin || sx > vr + margin || sy + size < vy - margin;

        // 连线先画，转角被上层方框盖住更干净；单子节点走整段直线（见 drawConnector）
        boolean onlyChild = node.children.size() == 1;
        for (TreeNode<T> child : node.children) {
            // 连线自剔除（drawConnector 内按整条线的包围范围判屏外）：父节点滚出屏时
            // 屏内子节点的入线可见段照画——不在此处按父可见性误杀（2026-09-14 用户实锤
            // "节点移动到屏幕外连线就不渲染了"）
            this.drawConnector(context, sx, sy, bw, size, child, onlyChild);
            this.drawNode(context, child, mouseX, mouseY);
        }
        if (offscreen) {
            return;
        }

        // 状态色框（半透明底贴满内沿 + 1px 描边——最初的无缝观感，
        // 底色与描边之间不留空隙，用户要求恢复）。
        // 先画框再画内容（画架算法）：内容里的查看器贴图（JEI 化学品/流体）是平面
        // blit，被后画的框直接盖住——历史上物品图标靠 3D 深度幸存，平面图标全部
        // 被盖成"空白框"（2026-09-13 JEI 模式实锤）
        int status = node.color;
        int statusFill = (status & 0x00FFFFFF) | this.graph.style.statusAlpha();
        if (diamond) {
            PixelShapes.fillDiamond(context, cx, cy, r, statusFill);
            PixelShapes.diamond(context, cx, cy, r, status);
        } else {
            context.fill(sx, sy, sx + bw - 1, sy + size - 1, statusFill);
            context.fill(sx - 1, sy - 1, sx + bw, sy, status);
            context.fill(sx - 1, sy + size - 1, sx + bw, sy + size, status);
            context.fill(sx - 1, sy, sx, sy + size - 1, status);
            context.fill(sx + bw - 1, sy, sx + bw, sy + size - 1, status);
        }

        // 多配方四角取景刻线（2026-10-20 用户定稿，书签竖条废弃"太丑"）：框外四角
        // 各一段 L 形短刻线（取景框语感，与框线留 1px 空隙）——状态色不变并行，
        // 具体几条配方靠悬停 tooltip。豁免形态见 Presenter.bookmark（样板绿/截断金）
        if (node.bookmark) {
            if (diamond) {
                this.drawDiamondTicks(context, cx, cy, r, this.graph.style.bookmark());
            } else {
                this.drawCornerTicks(context, sx, sy, bw, size, this.graph.style.bookmark());
            }
        }

        // 内容分发：选项行 / 自绘节点 / 文字回退 / 物品图标
        //（材料自绘传量化缩放 iconScale——整像素尺寸交给查看器渲染器，减少半像素边）。
        // 菱形节点按内容框定位（sx+inset, sy+inset, frameSize）——与矩形节点同一个
        // 原点公式，材料自绘的兜底色块不会按外接框画成大方块
        switch (TreeGeometry.contentOf(node)) {
            case OPTIONS -> this.drawOptionsRow(context, node, sx, sy, mouseX, mouseY);
            case CUSTOM -> this.graph.presenter.paint(context, node.data, sx + inset, sy + inset,
                    this.geometry.frameSize(), this.geometry.iconScale());
            case TEXT -> this.drawText(context, node, sx, sy, bw, size);
            case ITEM -> this.drawItem(context, node, sx + inset, sy + inset);
        }

        // 右下角数量角标（<=1 由渲染器自跳过）。菱形的右下角是斜边：角标贴斜边外侧
        // （文本块左上角距描边 1px、向右下延伸），字号仍按内容框算
        var font = Minecraft.getInstance().font;
        if (diamond) {
            StackSizeRenderer.renderAt(context, font, cx + r / 2 + 1, cy + r - r / 2,
                    this.geometry.frameSize() + 1, node.badge, this.graph.style.text());
        } else {
            StackSizeRenderer.renderAtFrame(context, font, sx - 1, sy - 1, bw + 1, size + 1, node.badge,
                    this.graph.style.text());
        }

        if (this.geometry.inNodeFrame(node, mouseX, mouseY) && !this.graph.branchNav.insideBranchNav(mouseX, mouseY)
                && !this.graph.insideHoverBlock(mouseX, mouseY)) {
            if (diamond) {
                // 悬停高亮贴着菱形走：画矩形环会露出那圈看不见的命中矩形
                PixelShapes.fillDiamond(context, cx, cy, r, this.graph.style.hoverTint());
                PixelShapes.diamond(context, cx, cy, r, this.graph.style.hoverTint());
            } else {
                context.fill(sx - 2, sy - 2, sx + bw + 1, sy + size + 1, this.graph.style.hoverTint());
            }
            this.graph.hoveredNode = node;
            // 只有多于一台机器才展开：单机器无选择余地（唯一机器默认选中），
            // 展开只会让边框几何跳一下（收起单格 ≠ 一格网格的带内边距尺寸）
            if (node.options.size() > 1) {
                this.graph.expandedOptionNode = node;
                this.graph.session.expandedOptionNodeId = this.graph.presenter.nodeId(node.data);
            }
        }
    }

    /**
     * 分组定义框：header 带（本色稍浓底，住返回按钮——无文字标签、无底缘分隔线，
     * 2026-09-18 用户定稿）+ 框体（本色半透明底）+ 1px 外描边，颜色由
     * Style.functionBox 注入。返回按钮由 draw 主循环锚进 header 右端。
     * 在所有节点/连线之前绘制
     */
    private void drawFunctionBox(OwoUIDrawContext context, TreeNode<T> node) {
        int[] b = this.geometry.functionBoxScreenBounds(node);
        int x0 = b[0];
        int y0 = b[1];
        int x1 = b[2];
        int y1 = b[3];
        int color = this.graph.style.functionBox();
        int headerH = this.geometry.functionHeaderH();
        // header 带（函数块的题头条）：比框体稍浓的本色底，读作独立区块（浓淡对比
        // 分隔，不画底缘线）
        context.fill(x0, y0, x1, y0 + headerH, (color & 0x00FFFFFF) | HEADER_TINT_ALPHA);
        // 框体（内容区）：本色半透明底
        context.fill(x0, y0 + headerH, x1, y1, (color & 0x00FFFFFF) | this.graph.style.statusAlpha());
        // 外框 1px 描边
        context.fill(x0 - 1, y0 - 1, x1 + 1, y0, color);
        context.fill(x0 - 1, y1, x1 + 1, y1 + 1, color);
        context.fill(x0 - 1, y0, x0, y1, color);
        context.fill(x1, y0, x1 + 1, y1, color);
    }

    /**
     * 组块框：种子序里同组<b>连续根</b>的并集包围盒画半透明底 + 1px 描边 + 顶题条
     * （框内上缘，题文随缩放但设下限，与图标缩放下限同思想）。无组根跳过；
     * 纯装饰层——画在节点之下、不参与命中/悬停。布局侧（分组模式）已按
     * BOX_RESERVE 预留侧边与 GROUP_GAP_ROWS 预留块间空隙，任意缩放不重叠
     */
    void drawGroupBoxes(OwoUIDrawContext context, int mouseX, int mouseY) {
        int i = 0;
        while (i < this.graph.roots.size()) {
            String group = this.graph.roots.get(i).group;
            if (group == null) {
                i++;
                continue;
            }
            int[] bounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            int j = i;
            while (j < this.graph.roots.size() && group.equals(this.graph.roots.get(j).group)) {
                this.geometry.subtreeBounds(this.graph.roots.get(j), bounds);
                j++;
            }
            this.drawGroupFrame(context, group, bounds, mouseX, mouseY);
            i = j;
        }
    }

    /** 单个组块框：包围盒外扩 GROUP_PAD，上缘再加顶题条高度；题条内容优先业务自绘
     *  （模组图标等），未接自绘时画题文文字；悬停题条记录组键（tooltip 用） */
    private void drawGroupFrame(OwoUIDrawContext context, String title, int[] bounds,
                                int mouseX, int mouseY) {
        int pad = Math.max(2, (int) Math.round(TreeLayout.GROUP_PAD * this.graph.canvas.zoom()));
        int titleH = Math.max(10, (int) Math.round(TreeLayout.GROUP_TITLE_H * this.graph.canvas.zoom()));
        int x0 = bounds[0] - pad;
        int y0 = bounds[1] - pad - titleH;
        int x1 = bounds[2] + pad;
        int y1 = bounds[3] + pad;
        int color = this.graph.style.groupBox();
        context.fill(x0, y0, x1, y1, (color & 0x00FFFFFF) | this.graph.style.statusAlpha());
        context.fill(x0 - 1, y0 - 1, x1 + 1, y0, color);
        context.fill(x0 - 1, y1, x1 + 1, y1 + 1, color);
        context.fill(x0 - 1, y0, x0, y1, color);
        context.fill(x1, y0, x1 + 1, y1, color);
        float scale = Math.max(0.6f, (float) this.graph.canvas.zoom());
        if (!this.graph.presenter.paintGroupHeader(context, title, x0 + 4, y0 + 1, titleH - 2, scale)) {
            context.drawText(Component.literal(title),
                    x0 + 4, y0 + (titleH - 9 * scale) / 2.0f, scale, color);
        }
        // 顶题条悬停 → 组 tooltip（节点悬停优先：节点绘制在后，命中会覆盖）
        if (mouseX >= x0 && mouseX < x1 && mouseY >= y0 && mouseY < y0 + titleH) {
            this.graph.hoveredGroup = title;
        }
    }

    /** 四角取景刻线（多配方标记）：框外 1px 空隙处每角一段 L 形（横竖各 4px 长、1px 粗） */
    private void drawCornerTicks(OwoUIDrawContext context, int sx, int sy, int bw, int size, int color) {
        final int len = 4;
        int l = sx - 3, r = sx + bw + 2, t = sy - 3, b = sy + size + 2;
        // 左上 / 右上
        context.fill(l, t, l + len, t + 1, color);
        context.fill(l, t, l + 1, t + len, color);
        context.fill(r - len, t, r, t + 1, color);
        context.fill(r - 1, t, r, t + len, color);
        // 左下 / 右下
        context.fill(l, b - 1, l + len, b, color);
        context.fill(l, b - len, l + 1, b, color);
        context.fill(r - len, b - 1, r, b, color);
        context.fill(r - 1, b - len, r, b, color);
    }

    /** 菱形节点的取景刻线（S-53 多配方标记在菱形上的对应物）：同心大一号菱形
     *  （半径 +2）在四个顶点处各取 4 行——顶点上下是人字线、左右顶点旁是尖括号；
     *  同心菱形同一条边正好差 2 列/行，刻线与描边恒隔 1 像素 */
    private void drawDiamondTicks(OwoUIDrawContext context, int cx, int cy, int r, int color) {
        final int len = 4;
        int big = r + 2;
        for (int i = 0; i < len; i++) {
            this.drawDiamondEdgeRow(context, cx, cy, big, -(r + 2) + i, color);   // 顶点上方 ^
            this.drawDiamondEdgeRow(context, cx, cy, big, r + 1 - i, color);       // 底点下方 v
        }
        for (int dy = -len; dy < len; dy++) {
            this.drawDiamondEdgeRow(context, cx, cy, big, dy, color);              // 左右顶点旁 < >
        }
    }

    /** 画半径 r 的菱形描边在第 dy 行的左右两颗像素（行跨度取自 DiamondSpan） */
    private static void drawDiamondEdgeRow(OwoUIDrawContext context, int cx, int cy, int r, int dy, int color) {
        int[] s = DiamondSpan.edge(r, dy);
        context.fill(cx + s[0], cy + dy, cx + s[1], cy + dy + 1, color);
        context.fill(cx + s[2], cy + dy, cx + s[3], cy + dy + 1, color);
    }

    /**
     * 跳转落地高亮 = <b>框体自增辉</b>（GitHub 锚点闪高形态：不加任何新形状/动效，
     * 框自己变亮）：框底叠一层本色增辉 + 描边叠一层白，<b>前 4 秒恒亮、最后 1 秒
     * 淡出归零</b>（2026-09-18 用户定稿"持续 5 秒"——短衰减版实锤"和没有一样"）。
     * 粗矩形脉动/光环呼吸/角标扫描线均被否——高亮只改已有元素的亮度，勿再加戏
     */
    private void drawHighlightFlash(OwoUIDrawContext context, TreeNode<T> node, long now) {
        long start = this.graph.session.highlightUntil - ViewportNavigation.HIGHLIGHT_MS;
        float p = Math.min(1f, (now - start) / (float) ViewportNavigation.HIGHLIGHT_MS);
        // 恒亮保持 + 末段 1s 淡出
        float fade = p < 0.8f ? 1f : 1f - (p - 0.8f) / 0.2f;
        if (fade <= 0.02f) {
            return;
        }
        int[] b = this.geometry.functionBoxScreenBounds(node);
        int color = this.graph.style.functionBox();
        // 框底增辉（本色 ~40% 透明度——"变亮"而非"变色"）
        int glowA = Math.round(0x66 * fade);
        context.fill(b[0], b[1], b[2], b[3], (color & 0x00FFFFFF) | (glowA << 24));
        // 描边白热：白边随末段淡出，逐渐露出常貌的品红描边
        int hot = (Math.round(255 * fade) << 24) | 0xFFFFFF;
        context.fill(b[0] - 1, b[1] - 1, b[2] + 1, b[1], hot);
        context.fill(b[0] - 1, b[3], b[2] + 1, b[3] + 1, hot);
        context.fill(b[0] - 1, b[1], b[0], b[3], hot);
        context.fill(b[2], b[1], b[2] + 1, b[3], hot);
    }

    /**
     * 连线：父底边中点 → 子顶边中点。
     * <p>
     * 单子节点（或中心对齐 ±1px）画整段竖直直线——布局上单链本来就是中心对齐，
     * 实际偏差只来自缩放取整（1~2px），画肘形会留一个几乎不可见却破坏笔直感的小折角；
     * 多子节点且中心错开时画肘形三段（1px 细线，段间重叠 1px 保证连续）。
     */
    private void drawConnector(OwoUIDrawContext context, int sx, int sy, int bw, int size,
                               TreeNode<T> child, boolean onlyChild) {
        int csx = this.geometry.screenX(child);
        int csy = this.geometry.screenY(child);
        int cbw = this.geometry.boxWidth(child);
        int parentBottomX = sx + bw / 2;
        int parentBottomY = sy + size;          // 父方框底边（外沿下一行）
        int childTopX = csx + cbw / 2;
        int childTopY = csy - 1;                // 子方框顶边（外沿行）
        if (childTopY <= parentBottomY) {
            // 推让动画期间父子竖向次序会短暂倒挂（子节点还在下滑半路、暂时高于父底边）：
            // 肘线的 midY 会落到错误位置、横段横穿整片树（2026-09-14 用户实锤"线条乱飞"）。
            // 倒挂帧不画这条连线——节点各自归位后线自然接上，比乱线干净
            return;
        }
        // 视口剔除（连线自剔除）：整条线的包围范围（含肘线横段）都在屏外才跳过——
        // 父节点滚出屏而子节点还在屏内时，入线的可见段必须照画（此前在调用侧按
        // "父出屏就跳"误杀，屏内子节点的连线凭空消失，2026-09-14 用户实锤）
        int lvx = this.graph.canvas.x();
        int lvy = this.graph.canvas.y();
        int lvr = lvx + this.graph.canvas.width();
        int lvb = lvy + this.graph.canvas.height();
        int lineL = Math.min(parentBottomX, childTopX) - 1;
        int lineR = Math.max(parentBottomX, childTopX) + 1;
        if (lineR < lvx - 40 || lineL > lvr + 40 || childTopY + 1 < lvy - 40 || parentBottomY > lvb + 40) {
            return;
        }
        if (onlyChild || Math.abs(parentBottomX - childTopX) <= 1) {
            int straightX = Math.min(parentBottomX, childTopX);
            context.fill(straightX, parentBottomY, straightX + 1, childTopY + 1, this.graph.style.line());
            return;
        }
        int midY = (parentBottomY + childTopY) / 2;
        // 肘形三段（1px 细线，段间重叠 1px 保证连续）
        context.fill(parentBottomX, parentBottomY, parentBottomX + 1, midY + 1, this.graph.style.line());
        int left = Math.min(parentBottomX, childTopX);
        int right = Math.max(parentBottomX, childTopX);
        context.fill(left, midY, right + 1, midY + 1, this.graph.style.line());
        context.fill(childTopX, midY, childTopX + 1, childTopY + 1, this.graph.style.line());
    }

    /**
     * 机器框：收起态只画选中/首个选项（居中，与物品节点同观感）；展开态画折行网格
     * 全部格位——格位恒按最终网格几何，过渡期未"长出"的格位（框还没长到）不画。
     * 展开/收起由 {@link TreeGraph#expandProgressOf} 进度驱动（位移场同源，几何恒自洽）
     */
    private void drawOptionsRow(OwoUIDrawContext context, TreeNode<T> node, int sx, int sy,
                                int mouseX, int mouseY) {
        if (this.graph.expandProgressOf(node) > 0) {
            for (int i = 0; i < node.options.size(); i++) {
                if (this.geometry.slotVisible(node, i)) {
                    this.drawOptionSlot(context, node, i, i, mouseX, mouseY);
                }
            }
            return;
        }
        int shown = 0;
        for (int i = 0; i < node.options.size(); i++) {
            if (node.options.get(i).selected()) {
                shown = i;
                break;
            }
        }
        this.drawOptionSlot(context, node, shown, 0, mouseX, mouseY);
    }

    /** 画一个选项：slotIndex 决定图标与选中态，rectIndex 决定几何位置（收起态两者可不同）。
     *  收起态（只显示选中/首台）不画图标的选中描边与悬停环——节点外框已有状态色
     *  与悬停底色，内环+外框双层边框观感差（用户要求：收起时只用外层节点框） */
    private void drawOptionSlot(OwoUIDrawContext context, TreeNode<T> node, int slotIndex, int rectIndex,
                                int mouseX, int mouseY) {
        TreeGraph.NodeOption slot = node.options.get(slotIndex);
        TreeGeometry.IconRect icon = this.geometry.optionIconRect(node, rectIndex);
        int x0 = icon.x();
        int y0 = icon.y();
        int iw = icon.size();
        if (!slot.icon().isEmpty()) {
            var pose = context.pose();
            pose.pushPose();
            pose.translate(x0, y0, 0);   // 整数原点 + 量化尺寸（同 drawItem，边缘不丢）
            pose.scale(this.geometry.iconScale(), this.geometry.iconScale(), 1);
            context.renderItem(slot.icon(), 0, 0);
            pose.popPose();
        }
        boolean expanded = this.graph.expandProgressOf(node) > 0;
        // 已选用的选项：注入描边色标出（仅展开态——收起态显示的就是选中者，无需标）
        if (expanded && slot.selected()) {
            context.fill(x0 - 1, y0 - 1, x0 + iw, y0, this.graph.style.selectedTint());
            context.fill(x0 - 1, y0 + iw - 1, x0 + iw, y0 + iw, this.graph.style.selectedTint());
            context.fill(x0 - 1, y0, x0, y0 + iw - 1, this.graph.style.selectedTint());
            context.fill(x0 + iw - 1, y0, x0 + iw, y0 + iw - 1, this.graph.style.selectedTint());
        }
        // 悬停的选项高亮（仅展开态——收起态悬停由节点级悬停底色承担，tooltip 走机器列表）。
        // 被遮罩盖住的行（图标不可点选）不给图标级高亮，但照常记下悬停目标——tooltip
        // 要报出悬停的是哪台机器（2026-12-13 用户定稿"鼠标悬浮在机器上应该可以看到
        // 机器的名字"）
        if (expanded && icon.contains(mouseX, mouseY)) {
            if (this.graph.presenter.optionsInteractive(node.data)) {
                context.fill(x0 - 1, y0 - 1, x0 + iw, y0 + iw, this.graph.style.hoverTint());
            }
            this.graph.hoveredOption = slot;
        }
    }

    /** 文字回退节点：按文字渲染（owo drawText 自带缩放），在方框内居中 */
    private void drawText(OwoUIDrawContext context, TreeNode<T> node, int sx, int sy, int bw, int size) {
        var font = Minecraft.getInstance().font;
        String label = node.text;
        float scale = (float) this.graph.canvas.zoom();
        float textW = font.width(label) * scale;
        float textH = 8.0f * scale;
        context.drawText(Component.literal(label),
                (float) (sx + (bw - textW) / 2.0), (float) (sy + (size - textH) / 2.0), scale, this.graph.style.text());
    }

    /** 物品图标：整数像素原点 + 量化尺寸渲染——在宽松帧（图标+3）内整数居中
     *  （两侧各 1px 余量容纳方块 3D 模型的四边形外溢；紧框方案实测会让物品/机器溢出）。
     *  (sx, sy) = <b>内容框</b>左上（矩形节点即节点框；菱形节点由 drawNode 先减掉外扩量） */
    private void drawItem(OwoUIDrawContext context, TreeNode<T> node, int sx, int sy) {
        int pad = Math.max(0, (this.geometry.frameSize() - this.geometry.iconPx()) / 2);
        var pose = context.pose();
        pose.pushPose();
        pose.translate(sx + pad, sy + pad, 0);
        pose.scale(this.geometry.iconScale(), this.geometry.iconScale(), 1);
        context.renderItem(node.icon, 0, 0);
        pose.popPose();
    }

}

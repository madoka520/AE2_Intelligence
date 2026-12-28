package io.github.madoka520.ae2intelligence.client.ui.widget;

import io.wispforest.owo.ui.core.OwoUIDrawContext;
import net.minecraft.network.chat.Component;
import javax.annotation.Nullable;

/**
 * 分支导航列表（通用，与业务无关）：悬停"子分支数超过阈值"的节点时，在其右侧弹出全部分支
 * 的列表（JEI 风格迷你合成表：机器 → 材料 → 产物），点击条目 = 视口飞到该分支子树中心；
 * 鼠标离开节点/列表后排定关闭，延时内移入列表本体即取消；指针在列表内时滚轮滚动列表
 * （拦截，不透传给画布缩放）。列表画在节点之上、tooltip 之下，有自己的滚动与命中矩形。
 * 只读所属 {@link TreeGraph} 的悬停节点、Presenter 与屏幕几何。
 */
final class BranchNav<T> {

    /** 所属的树（读悬停节点、Presenter、屏幕几何；点条目时请它飞视口） */
    private final TreeGraph<T> graph;

    BranchNav(TreeGraph<T> graph) {
        this.graph = graph;
    }

    /** 分支导航阈值：子分支数超过它的节点，悬停弹出分支列表（快速跳转） */
    private static final int BRANCH_NAV_THRESHOLD = 6;
    /** 分支导航行高（JEI 风格配方行：图标 16px + 上下余量）——绘制与点击命中共用 */
    private static final int BRANCH_NAV_ITEM_H = 20;
    /** 分支导航最多同时可见的行数（超出滚动） */
    private static final int BRANCH_NAV_MAX_ROWS = 10;

    /**
     * 分支导航列表的关闭延时（毫秒，2026-09-20 用户定稿"移出之后加个关闭延时，
     * 移入列表就取消关闭"）：鼠标离开节点/列表后排定关闭，延时窗口内移入列表
     * 本体即取消。节点与列表之间有空隙、路径可能绕行——几何桥接带只覆盖直线，
     * 延时对任意路径鲁棒（桥接带方案已废）
     */
    private static final long BRANCH_NAV_CLOSE_DELAY_MS = 300;
    /** 分支导航的滚动偏移（像素，向下为正）；列表换目标节点时复位 */
    private int branchNavScroll;
    /** 分支导航列表所属节点（null = 不显示）；鼠标移入列表本体时保持 */
    @Nullable
    private TreeNode<T> branchNavNode;
    /** 分支导航列表的屏幕矩形（draw 时更新；命中用） */
    @Nullable
    int[] branchNavRect;
    /** 分支导航排定的关闭时刻（0 = 未排定：悬停中或已关闭）；System.currentTimeMillis */
    private long branchNavCloseAt;
    /** 分支导航面板底色（近实底） */
    private static final int NAV_BG = 0xF20E1116;
    /** 分支导航行悬停高亮（白 19% 透明） */
    private static final int NAV_ROW_HOVER = 0x30FFFFFF;
    /** 分支导航迷你合成表的机器位底色（白 15% 透明） */
    private static final int NAV_MACHINE_BG = 0x26FFFFFF;
    /** 分支导航滚动条轨道（白 20% 透明） */
    private static final int NAV_SCROLL_TRACK = 0x33FFFFFF;
    /** 分支导航滚动条滑块 */
    private static final int NAV_SCROLL_THUMB = 0xFF6A7A96;
    /** 指针是否落在分支导航列表内（上一帧矩形；悬停冻结与点击命中共用） */
    boolean insideBranchNav(double gx, double gy) {
        int[] r = this.branchNavRect;
        return r != null && gx >= r[0] && gx < r[0] + r[2] && gy >= r[1] && gy < r[1] + r[3];
    }

    /**
     * 滚轮：指针在分支导航列表内 = 滚动列表（<b>拦截</b>，不透传给画布缩放——
     * 悬着列表想翻页却把整棵树缩放了是事故，2026-09-14 用户定稿）；返回是否消费
     */
    boolean onMouseScrolled(double gx, double gy, double delta) {
        if (!this.insideBranchNav(gx, gy)) {
            return false;
        }
        if (this.branchNavNode != null) {
            this.branchNavScroll = this.clampNavScroll(
                    this.branchNavScroll - (int) Math.signum(delta) * BRANCH_NAV_ITEM_H);
        }
        return true;
    }

    /** 列表滚动偏移的合法范围钳制（总高不足一屏 = 恒 0） */
    private int clampNavScroll(int value) {
        if (this.branchNavNode == null) {
            return 0;
        }
        int count = this.branchNavNode.children.size();
        int total = count * BRANCH_NAV_ITEM_H;
        int visible = Math.min(count, BRANCH_NAV_MAX_ROWS) * BRANCH_NAV_ITEM_H;
        int max = Math.max(0, total - visible);
        return Math.max(0, Math.min(max, value));
    }

    /**
     * 分支导航列表（2026-09-14 用户新增）：悬停"子分支 > {@link #BRANCH_NAV_THRESHOLD}"的
     * 节点时，在其右侧弹出全部分支列表（图标 + 名称）；点击条目 = 视口飞到该分支子树中心。
     * 关闭延时（2026-09-20 用户定稿）：鼠标离开节点/列表后排定关闭（300ms），
     * 延时内移入列表本体即取消——列表绘制在节点之上、tooltip 之下
     */
    void drawBranchNav(OwoUIDrawContext context, int mouseX, int mouseY) {
        TreeNode<T> navNode = null;
        if (this.graph.hoveredNode != null
                && this.graph.presenter.childrenAreBranches(this.graph.hoveredNode.data)
                && this.graph.hoveredNode.children.size() > BRANCH_NAV_THRESHOLD) {
            navNode = this.graph.hoveredNode;
            this.branchNavCloseAt = 0;   // 悬停多分支节点：显示并取消排定中的关闭
        } else if (this.branchNavNode != null) {
            long now = System.currentTimeMillis();
            if (this.insideBranchNav(mouseX, mouseY)) {
                navNode = this.branchNavNode;   // 移入列表本体：保持 + 取消关闭
                this.branchNavCloseAt = 0;
            } else if (this.branchNavCloseAt == 0) {
                this.branchNavCloseAt = now;   // 刚离开节点/列表：排定关闭，本帧仍显示
                navNode = this.branchNavNode;
            } else if (now - this.branchNavCloseAt < BRANCH_NAV_CLOSE_DELAY_MS) {
                navNode = this.branchNavNode;   // 延时窗口内：继续显示（移入列表可随时取消）
            } else {
                this.branchNavCloseAt = 0;   // 到期未移入：真正关闭
            }
        }
        if (navNode != this.branchNavNode) {
            this.branchNavScroll = 0;   // 换目标节点：滚动复位
        }
        this.branchNavNode = navNode;
        if (navNode == null) {
            this.branchNavRect = null;
            this.branchNavCloseAt = 0;
            return;
        }
        var navItems = navNode.children;
        int itemH = BRANCH_NAV_ITEM_H;
        // 宽度按"最宽配方行"自适应：机器18 + 材料×17 + 箭头10 + 产物18（材料上限 9 个）
        int w = 64;
        for (var child : navItems) {
            w = Math.max(w, 26 + branchInputCount(child) * 17 + 10 + 18 + 6);
        }
        w = Math.min(w, 230);
        int x = this.graph.geometry.screenX(navNode) + this.graph.geometry.boxWidth(navNode) + 10;
        int y = this.graph.geometry.screenY(navNode) - 2;
        int rows = navItems.size();
        int visibleRows = Math.min(rows, BRANCH_NAV_MAX_ROWS);
        int h = visibleRows * itemH + 4;
        this.branchNavRect = new int[]{x, y, w, h};
        // 面板：半透明底 + 1px 描边（与 HUD 按钮同族配色）
        context.fill(x, y, x + w, y + h, NAV_BG);
        context.fill(x, y, x + w, y + 1, TreePainter.HUD_EDGE);
        context.fill(x, y + h - 1, x + w, y + h, TreePainter.HUD_EDGE);
        context.fill(x, y, x + 1, y + h, TreePainter.HUD_EDGE);
        context.fill(x + w - 1, y, x + w, y + h, TreePainter.HUD_EDGE);
        for (int i = 0; i < rows; i++) {
            int iy = y + 2 + i * itemH - this.branchNavScroll;
            // 滚动窗口外的行不画（不裁剪的部分行会溢出面板边框）
            if (iy < y + 2 || iy + itemH > y + h - 2) {
                continue;
            }
            var child = navItems.get(i);
            boolean itemHover = mouseX >= x && mouseX < x + w && mouseY >= iy && mouseY < iy + itemH;
            if (itemHover) {
                context.fill(x + 1, iy, x + w - 1, iy + itemH, NAV_ROW_HOVER);
            }
            this.drawNavRecipeRow(context, child, navNode, x, iy, w, itemH);
        }
        // 滚动条（右侧内缘；行数超可见上限才有）
        if (rows > visibleRows) {
            int trackX = x + w - 4;
            int trackY = y + 3;
            int trackH = h - 6;
            double ratio = (double) visibleRows / rows;
            int thumbH = Math.max(10, (int) (trackH * ratio));
            int scrollMax = Math.max(1, (rows - visibleRows) * itemH);
            int thumbY = trackY + (int) ((double) this.branchNavScroll / scrollMax * (trackH - thumbH));
            context.fill(trackX, trackY, trackX + 2, trackY + trackH, NAV_SCROLL_TRACK);
            context.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, NAV_SCROLL_THUMB);
        }
    }

    /** 一个分支行的材料图标数（空图标子节点跳过；上限 9——超出的材料本行放不下） */
    private static int branchInputCount(TreeNode<?> child) {
        int n = 0;
        for (var material : child.children) {
            if (!material.icon.isEmpty()) {
                n++;
            }
            if (n >= 9) {
                break;
            }
        }
        return Math.max(n, 1);
    }

    /**
     * 分支导航行 = <b>JEI 风格迷你合成表</b>（2026-09-14 用户定稿"显示 jei 的那种合成表"）：
     * [机器图标] [材料图标…] → [产物图标]——机器取分支首个机器选项，材料取分支子节点物品，
     * 产物取悬停 hub 的物品；无机器选项/无材料的分支回退文字行（图标信息不足时名称更有用）
     */
    private void drawNavRecipeRow(OwoUIDrawContext context, TreeNode<T> child, TreeNode<T> hub,
                                  int x, int iy, int w, int itemH) {
        var pose = context.pose();
        boolean hasMachine = !child.options.isEmpty() && !child.options.get(0).icon().isEmpty();
        boolean hasInputs = false;
        for (var material : child.children) {
            if (!material.icon.isEmpty()) {
                hasInputs = true;
                break;
            }
        }
        if (!hasMachine && !hasInputs) {
            String label = this.graph.presenter.text(child.data);
            if (label == null || label.isEmpty()) {
                label = "·";
            }
            context.drawText(Component.literal(label), x + 4, iy + (itemH - 8 * 0.75f) / 2.0f,
                    0.75f, 0xFFA8A8B8);
            return;
        }
        int cx = x + 2;
        // 机器图标（16px，悬停高亮行内以状态色描 1px 底）
        if (hasMachine) {
            context.fill(cx - 1, iy + 1, cx + 16, iy + 17, NAV_MACHINE_BG);
            pose.pushPose();
            pose.translate(cx, iy + 2, 0);
            context.renderItem(child.options.get(0).icon(), 0, 0);
            pose.popPose();
            cx += 18;
        }
        // 材料图标（17px 间距，最多 9 个）
        for (var material : child.children) {
            if (material.icon.isEmpty()) {
                continue;
            }
            pose.pushPose();
            pose.translate(cx, iy + 2, 0);
            context.renderItem(material.icon, 0, 0);
            pose.popPose();
            cx += 17;
            if (cx > x + w - 38) {
                break;
            }
        }
        // 箭头 →（尾杆 + 三角头，右对齐到产物前）
        int ax = x + w - 18 - 11;
        int mid = iy + itemH / 2;
        context.fill(ax, mid - 1, ax + 6, mid + 1, TreePainter.HUD_TEXT);
        context.fill(ax + 6, mid - 3, ax + 7, mid + 3, TreePainter.HUD_TEXT);
        context.fill(ax + 7, mid - 2, ax + 8, mid + 2, TreePainter.HUD_TEXT);
        context.fill(ax + 8, mid - 1, ax + 9, mid + 1, TreePainter.HUD_TEXT);
        // 产物图标（= 悬停 hub 的物品，JEI 合成表的输出位）
        if (!hub.icon.isEmpty()) {
            pose.pushPose();
            pose.translate(x + w - 18, iy + 2, 0);
            context.renderItem(hub.icon, 0, 0);
            pose.popPose();
        }
    }

    /** 列表内的点击：任意位置都消费（含空白与滚动条，不穿透）；点中条目 = 视口飞到该分支子树中心并收起列表 */
    boolean onMouseClicked(double gx, double gy) {
        if (this.branchNavRect != null && this.branchNavNode != null) {
            int[] r = this.branchNavRect;
            if (gx >= r[0] && gx < r[0] + r[2] && gy >= r[1] && gy < r[1] + r[3]) {
                int idx = (int) ((gy - r[1] - 2 + this.branchNavScroll) / BRANCH_NAV_ITEM_H);
                var children = this.branchNavNode.children;
                if (idx >= 0 && idx < children.size()) {
                    var target = children.get(idx);
                    this.graph.viewport.flyToSubtree(target);
                    this.branchNavNode = null;
                    this.branchNavRect = null;
                    this.branchNavCloseAt = 0;
                }
                return true;   // 面板内任意点击都消费（含空白与滚动条），不穿透
            }
        }
        return false;
    }

}

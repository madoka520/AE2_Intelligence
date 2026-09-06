package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * 树视口的输入路由（从 SmartTreeScreen 抽出）：屏幕层把树区内的鼠标事件
 * 从 owo 事件派发里接管过来后，交给本类决定"点到了什么、发什么载荷"。
 * <p>
 * 持有三块状态：拖拽平移、双击判定（同一节点 {@link UiStyle#DOUBLE_CLICK_MS} 内连点）、
 * 挂起的单击（左键选分支等动作延迟到双击窗口结束再执行，双击发生时取消——
 * 避免双击的第一下误触发单击动作）。
 */
final class NodeClicks {

    /** 树区拖拽平移进行中（SlotComponent 据此区分树平移与 EMI 拖拽：平移时物品图标照常显示） */
    static boolean treePanning = false;

    private final SmartTreeScreen screen;
    private boolean dragging = false;
    private double lastDragX, lastDragY;
    /** 双击节点检测：上次点击的节点物品与时间戳 */
    @Nullable
    private String lastNodeClickId;
    private long lastNodeClickTime;
    /** 挂起的单击动作（延迟到双击窗口结束再执行，双击时取消） */
    @Nullable
    private Runnable pendingNodeClick;
    private long pendingNodeClickDeadline;

    NodeClicks(SmartTreeScreen screen) {
        this.screen = screen;
    }

    // ---------- 每帧维护 ----------

    /** 双击窗口结束 → 执行挂起的单击动作（双击时已被取消；屏幕 render 每帧调用） */
    void flushPendingClick() {
        if (this.pendingNodeClick != null && System.currentTimeMillis() >= this.pendingNodeClickDeadline) {
            var action = this.pendingNodeClick;
            this.pendingNodeClick = null;
            action.run();
        }
    }

    // ---------- 鼠标事件入口（屏幕一行委托） ----------

    /**
     * 树视口内的点击路由；返回 true = 已消费（屏幕不再走 owo 派发）。
     * 命中节点 → 节点点击语义；空白处 → 进入拖拽平移。
     */
    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!this.treeAreaOwnsClick(mouseX, mouseY)) {
            return false;
        }
        // 展开的机器行优先命中：浮层展开区在节点收起框之外，
        // 走普通节点命中会被当成空白处（拖拽）
        if (button == 0) {
            var machine = this.screen.graph.hitMachine(mouseX, mouseY);
            if (machine != null && machine.node().pickParentItemId() != null) {
                PacketDistributor.sendToServer(new SmartTreeNetwork.SelectRecipe(
                        this.screen.pos, this.screen.side, machine.node().pickParentItemId(),
                        machine.slot().recipeId().toString(), machine.slot().key()));
                return true;
            }
        }
        var hit = this.screen.graph.hitGlobal(mouseX, mouseY);
        if (hit != null) {
            this.onNodeClicked(hit, button, mouseX, mouseY);
            return true;
        }
        // 空白处：接管拖拽平移
        this.dragging = true;
        treePanning = true;
        this.lastDragX = mouseX;
        this.lastDragY = mouseY;
        return true;
    }

    /** 拖拽平移进行中：按鼠标增量移动树内容；未在拖拽时返回 false 交回屏幕 */
    boolean mouseDragged(double mouseX, double mouseY) {
        if (this.dragging && this.screen.graph != null) {
            this.screen.graph.panBy(mouseX - this.lastDragX, mouseY - this.lastDragY);
            this.lastDragX = mouseX;
            this.lastDragY = mouseY;
            return true;
        }
        return false;
    }

    /** 松开鼠标：结束拖拽平移（无论落点在哪都复位标记） */
    void mouseReleased() {
        this.dragging = false;
        treePanning = false;
    }

    // ---------- 点击语义 ----------

    /**
     * 树视口是否接管本次点击：黑名单弹窗打开时输入必须让位给 owo overlay
     * （否则弹窗内点击全被树吃掉）；"收起/展开"按钮悬浮在树视口内，同样让位给按钮自身。
     */
    private boolean treeAreaOwnsClick(double mouseX, double mouseY) {
        return !this.screen.blacklistPanel.isOpen() && !this.insideCollapseButton(mouseX, mouseY)
                && this.screen.graph != null && this.screen.graph.isInsideView(mouseX, mouseY);
    }

    /** 点击是否落在"依次截断"按钮上（屏幕层树输入路由让位给 owo 按钮） */
    private boolean insideCollapseButton(double mouseX, double mouseY) {
        return this.screen.collapseBtnRef != null && this.screen.collapseBtnRef.isInBoundingBox(mouseX, mouseY);
    }

    /** 命中节点后的点击路由（调用前已确认落在树视口内） */
    private void onNodeClicked(TreeGraphComponent.Entry hit, int button, double mouseX, double mouseY) {
        String itemId = BuiltInRegistries.ITEM.getKey(hit.stack().getItem()).toString();
        // 配方节点/水是展示层：不参与截断、拉黑、样板编辑（左键"选用配方"仍可用）
        boolean labelNode = !hit.label().isEmpty();
        // 双击进样板编辑只对"非标签的处理/截断节点"开放；机器图标、分支节点永远不构成双击
        boolean editorCapable = !labelNode
                && ((hit.recipeId() != null && hit.processingRecipe()) || hit.truncated());
        long now = System.currentTimeMillis();
        if (this.tryOpenPatternEditor(hit, itemId, editorCapable, now)) {
            return;
        }
        this.lastNodeClickId = itemId;
        this.lastNodeClickTime = now;
        if (button == 1) {
            this.onNodeRightClick(hit, itemId, labelNode);
        } else if (!labelNode && (Screen.hasShiftDown() || button == 2)) {
            // Shift+左键 或 中键：拉黑
            PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleBlacklist(this.screen.pos, this.screen.side, itemId));
        } else if (button == 0) {
            this.onNodeLeftClick(hit, itemId, labelNode, editorCapable, now, mouseX, mouseY);
        }
    }

    /**
     * 双击进入处理样板编辑（命中时取消挂起的单击动作）。
     * 配方已确定的非合成节点（熔炼/切石等）+ 截断节点（配方 id 未定，由服务端
     * 按产物自行查找处理配方）可进；合成样板由智能树批量生成，不手工编辑。
     */
    private boolean tryOpenPatternEditor(TreeGraphComponent.Entry hit, String itemId, boolean editorCapable, long now) {
        if (!editorCapable || !itemId.equals(this.lastNodeClickId)
                || now - this.lastNodeClickTime >= UiStyle.DOUBLE_CLICK_MS) {
            return false;
        }
        this.pendingNodeClick = null;
        this.lastNodeClickId = null;
        PacketDistributor.sendToServer(new SmartTreeNetwork.OpenPatternEditor(
                this.screen.pos, this.screen.side, itemId,
                hit.recipeId() != null ? hit.recipeId().toString() : ""));
        return true;
    }

    /** 右键：绿色样板节点 = 展开/收起子树；普通节点 = 截断；配方节点/水不响应 */
    private void onNodeRightClick(TreeGraphComponent.Entry hit, String itemId, boolean labelNode) {
        if (labelNode) {
            return;
        }
        if (hit.patternCovered()) {
            PacketDistributor.sendToServer(new SmartTreeNetwork.TogglePatternExpand(this.screen.pos, this.screen.side, itemId));
        } else {
            PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleTruncation(this.screen.pos, this.screen.side, itemId));
        }
    }

    /**
     * 左键：机器图标点选 / 分支选用 / 解锁。
     * 只有"可双击进样板编辑"的节点才需要等双击窗口结束再执行；
     * 机器图标/分支节点是展示层、永不构成双击，立即执行——否则每次切换机器都白等 400ms。
     */
    private void onNodeLeftClick(TreeGraphComponent.Entry hit, String itemId, boolean labelNode,
                                 boolean editorCapable, long now, double mouseX, double mouseY) {
        Runnable action = this.leftClickAction(hit, itemId, labelNode, mouseX, mouseY);
        if (action == null) {
            return;
        }
        if (editorCapable) {
            this.deferNodeClick(now, action);
        } else {
            action.run();
        }
    }

    /** 解析左键动作：机器图标点选 → 分支选用 → 解锁；无可用动作返回 null */
    @Nullable
    private Runnable leftClickAction(TreeGraphComponent.Entry hit, String itemId, boolean labelNode,
                                     double mouseX, double mouseY) {
        if (labelNode && !hit.machines().isEmpty() && hit.pickParentItemId() != null) {
            var machine = this.screen.graph.hitMachine(mouseX, mouseY);
            if (machine != null) {
                return () -> PacketDistributor.sendToServer(new SmartTreeNetwork.SelectRecipe(
                        this.screen.pos, this.screen.side, machine.node().pickParentItemId(),
                        machine.slot().recipeId().toString(), machine.slot().key()));
            }
            return null;   // 点在机器节点上但没点中具体图标：无动作
        }
        if (hit.pickParentItemId() != null && hit.branchRecipe() != null) {
            // 分支选用会切换配方 → 机器选择随之清除（服务端按空 machineId 处理）
            return () -> PacketDistributor.sendToServer(new SmartTreeNetwork.SelectRecipe(
                    this.screen.pos, this.screen.side, hit.pickParentItemId(),
                    hit.branchRecipe().toString(), ""));
        }
        if (hit.selectionLocked()) {
            return () -> PacketDistributor.sendToServer(new SmartTreeNetwork.SelectRecipe(
                    this.screen.pos, this.screen.side, itemId, "", ""));
        }
        return null;
    }

    /** 把单击动作推迟到双击窗口结束后执行（双击发生时会被取消） */
    private void deferNodeClick(long now, Runnable action) {
        this.pendingNodeClick = action;
        this.pendingNodeClickDeadline = now + UiStyle.DOUBLE_CLICK_MS;
    }
}

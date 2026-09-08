package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.gui.widget.TreeGraph;
import io.github.madoka520.ae2intelligence.crafting.MaterialSpec;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * 树节点的事件语义（从 SmartTreeScreen 抽出）：实现通用树组件的
 * {@link TreeGraph.Listener}，把手势回调翻译成 C2S 载荷。
 * <p>
 * 输入路由（屏幕层守卫 → 画布）也经本类委托：黑名单弹窗打开时输入让位给 owo
 * overlay、"收起/展开"按钮悬浮在树视口内同样让位给按钮自身。
 * 拖拽平移/双击窗口/挂起单击等通用输入机制在树组件内部，不在这里。
 */
final class NodeClicks implements TreeGraph.Listener<SmartNodeData> {

    private final SmartTreeScreen screen;

    NodeClicks(SmartTreeScreen screen) {
        this.screen = screen;
    }

    // ---------- 输入入口（屏幕一行委托） ----------

    /**
     * 树视口内的点击路由；返回 true = 已消费（屏幕不再走 owo 派发）。
     * 弹窗/收按钮让位守卫在这里，视口判定与节点/拖拽仲裁在画布。
     */
    boolean mouseClicked(double mouseX, double mouseY, int button) {
        return !this.screen.blacklistPanel.isOpen() && !this.insideCollapseButton(mouseX, mouseY)
                && this.screen.canvas != null
                && this.screen.canvas.mouseClicked(mouseX, mouseY, button);
    }

    /** 拖拽平移进行中（画布持有状态）；未在拖拽时返回 false 交回屏幕 */
    boolean mouseDragged(double mouseX, double mouseY) {
        return this.screen.canvas != null && this.screen.canvas.mouseDragged(mouseX, mouseY);
    }

    /** 松开鼠标：结束拖拽平移（无论落点在哪都复位标记） */
    void mouseReleased() {
        if (this.screen.canvas != null) {
            this.screen.canvas.mouseReleased();
        }
    }

    /** 树视口内的滚轮 = 缩放（画布以视口中心为锚点）；弹窗打开时不抢 */
    boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        return !this.screen.blacklistPanel.isOpen() && this.screen.canvas != null
                && this.screen.canvas.mouseScrolled(mouseX, mouseY, scrollY);
    }

    /** 点击是否落在"依次截断"按钮上（屏幕层树输入路由让位给 owo 按钮） */
    private boolean insideCollapseButton(double mouseX, double mouseY) {
        return this.screen.collapseBtnRef != null && this.screen.collapseBtnRef.isInBoundingBox(mouseX, mouseY);
    }

    // ---------- 节点事件（树组件回调 → C2S 载荷） ----------

    /**
     * 左键：机器图标点选 / Shift+左键拉黑 / 分支选用 / 解锁。
     * 机器图标与修饰左键立即送达（树组件不等双击窗口）；
     * 普通左键在双击资格节点上由树组件挂起到窗口结束再调进来。
     */
    @Override
    public boolean onNodeLeftClick(SmartNodeData hit, @Nullable TreeGraph.NodeOption option, boolean shift) {
        String itemId = itemIdOf(hit);
        boolean labelNode = !hit.label().isEmpty();
        if (option != null) {
            // 机器图标点选：为父物品选用该机器（机器键 = 配方 id 或工作台位物品 id）
            var slot = (MachineSlot) option.tag();
            if (hit.pickParentItemId() != null) {
                PacketDistributor.sendToServer(new SmartTreeNetwork.SelectRecipe(
                        this.screen.pos, this.screen.side, hit.pickParentItemId(),
                        slot.recipeId().toString(), slot.key()));
            }
            return true;
        }
        if (!labelNode && shift) {
            // Shift+左键：拉黑（与中键同语义）
            PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleBlacklist(this.screen.pos, this.screen.side, itemId));
            return true;
        }
        if (labelNode && !hit.machines().isEmpty() && hit.pickParentItemId() != null) {
            return true;   // 点在机器行框上但没点中具体图标：无动作
        }
        if (hit.pickParentItemId() != null && hit.branchRecipe() != null) {
            // 分支选用会切换配方 → 机器选择随之清除（服务端按空 machineId 处理）
            PacketDistributor.sendToServer(new SmartTreeNetwork.SelectRecipe(
                    this.screen.pos, this.screen.side, hit.pickParentItemId(),
                    hit.branchRecipe().toString(), ""));
            return true;
        }
        if (hit.selectionLocked()) {
            // 恢复全展开（清选择）：材料节点用材料 id 作键（与物品同构）
            String key = itemId;
            if (!hit.material().isEmpty()) {
                var spec = MaterialSpec.parse(hit.material());
                key = spec != null ? spec.truncationKey() : itemId;
            }
            PacketDistributor.sendToServer(new SmartTreeNetwork.SelectRecipe(
                    this.screen.pos, this.screen.side, key, "", ""));
            return true;
        }
        return false;
    }

    /** 右键：绿色样板节点 = 展开/收起子树；普通节点 = 截断；材料节点（流体/化学品）= 截断（同一语义）；配方节点不响应 */
    @Override
    public void onNodeRightClick(SmartNodeData hit) {
        String itemId = itemIdOf(hit);
        boolean labelNode = !hit.label().isEmpty();
        // 非物品材料节点：与物品材料同语义的手动截断（金色叶子，可再右键取消）——
        // 截断键 = 材料规格里的 id（与物品截断同一记忆集合）
        if (!hit.material().isEmpty()) {
            var spec = MaterialSpec.parse(hit.material());
            PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleTruncation(
                    this.screen.pos, this.screen.side, spec != null ? spec.truncationKey() : "", true));
            return;
        }
        if (labelNode) {
            return;
        }
        if (hit.patternCovered()) {
            PacketDistributor.sendToServer(new SmartTreeNetwork.TogglePatternExpand(this.screen.pos, this.screen.side, itemId));
        } else {
            PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleTruncation(this.screen.pos, this.screen.side, itemId, false));
        }
    }

    /** 中键：拉黑（仅物品节点；配方/材料叶子是展示层不参与） */
    @Override
    public void onNodeMiddleClick(SmartNodeData hit) {
        if (!hit.label().isEmpty()) {
            return;
        }
        PacketDistributor.sendToServer(new SmartTreeNetwork.ToggleBlacklist(
                this.screen.pos, this.screen.side, itemIdOf(hit)));
    }

    /**
     * 双击进处理样板编辑（资格由 {@link SmartTreePresenter#doubleClickCapable} 判定：
     * 任意物品节点 / 带配方的材料节点 / 化学品配方机器行）。
     * 材料路径（材料节点/化学品机器行）：itemId 无意义（非物品产物），服务端按
     * 材料规格或配方 id 前缀（ae2intelligence:chem/）路由到化学品配方填充
     */
    @Override
    public boolean onNodeDoubleClick(SmartNodeData hit) {
        String itemId = itemIdOf(hit);
        if (!hit.material().isEmpty() || SmartTreePresenter.isChemicalRecipe(hit.recipeId())) {
            itemId = "";
        }
        PacketDistributor.sendToServer(new SmartTreeNetwork.OpenPatternEditor(
                this.screen.pos, this.screen.side, itemId,
                hit.recipeId() != null ? hit.recipeId().toString() : "", hit.material()));
        return true;
    }

    // ---------- 辅助 ----------

    /** 节点的物品 id（双击/拉黑/截断的载荷键；材料节点由调用方改写为材料键） */
    private static String itemIdOf(SmartNodeData hit) {
        return BuiltInRegistries.ITEM.getKey(hit.stack().getItem()).toString();
    }
}

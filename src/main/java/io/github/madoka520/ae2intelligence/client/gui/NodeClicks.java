package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.gui.tree.NodeGestures;
import io.github.madoka520.ae2intelligence.client.gui.tree.SmartTreePresenter;
import io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.NodeKind;
import io.github.madoka520.ae2intelligence.client.ui.widget.TreeGraph;
import io.github.madoka520.ae2intelligence.crafting.ChemRecipeIds;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import io.github.madoka520.ae2intelligence.network.records.ToggleTruncation;
import io.github.madoka520.ae2intelligence.network.records.ToggleBlacklist;
import io.github.madoka520.ae2intelligence.network.records.ToggleMachineBlacklist;
import io.github.madoka520.ae2intelligence.network.records.SelectRecipe;
import io.github.madoka520.ae2intelligence.network.records.OpenPatternEditor;
import io.github.madoka520.ae2intelligence.network.records.TogglePatternExpand;
import io.github.madoka520.ae2intelligence.network.records.ExpandNode;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.MachineSlot;
/**
 * 树节点的事件语义（从 SmartTreeScreen 抽出）：实现通用树组件的
 * {@link TreeGraph.Listener}，把手势回调翻译成 C2S 载荷。
 * <p>
 * 身份键（截断/选择/解锁/拉黑）统一用 {@link SmartNodeData}（组装时算好）；
 * 手势资格（哪个节点允许哪个手势）统一经 {@link NodeGestures}；
 * 化学品配方 id 判定统一经 {@link ChemRecipeIds}。
 * 输入路由（屏幕层守卫 → 画布）也经本类委托：黑名单弹窗打开时输入让位给 owo
 * overlay、"收起/展开"按钮悬浮在树视口内同样让位给按钮自身。
 * 拖拽平移/双击窗口/挂起单击等通用输入机制在树组件内部，不在这里。
 */
public final class NodeClicks implements TreeGraph.Listener<SmartNodeData> {

    private final SmartTreeScreen screen;

    /** 绑定树屏（发 C2S 载荷与视口操作的宿主） */
    public NodeClicks(SmartTreeScreen screen) {
        this.screen = screen;
    }

    // ---------- 输入入口（屏幕一行委托） ----------

    /** 是否有弹窗开着（黑名单 / 终端选择小窗 / 界面设置）：开着时树视口输入一律
     *  让位给 owo 弹层——让位判定的单一权威，新增弹窗只在这里登记 */
    private boolean popupOpen() {
        return this.screen.blacklistPanel.isOpen() || this.screen.wutSelectPanel.isOpen()
                || this.screen.uiSettingsPanel.isOpen();
    }

    /**
     * 树视口内的点击路由；返回 true = 已消费（屏幕不再走 owo 派发）。
     * 弹窗/收按钮让位守卫在这里，视口判定与节点/拖拽仲裁在画布。
     */
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return !this.popupOpen()
                && !this.insideCollapseButton(mouseX, mouseY)
                && this.screen.canvas != null
                && this.screen.canvas.mouseClicked(mouseX, mouseY, button);
    }

    /** 拖拽平移进行中（画布持有状态）；未在拖拽时返回 false 交回屏幕 */
    public boolean mouseDragged(double mouseX, double mouseY) {
        return this.screen.canvas != null && this.screen.canvas.mouseDragged(mouseX, mouseY);
    }

    /** 松开鼠标：结束拖拽平移（无论落点在哪都复位标记） */
    public void mouseReleased() {
        if (this.screen.canvas != null) {
            this.screen.canvas.mouseReleased();
        }
    }

    /** 树视口内的滚轮 = 缩放（画布以视口中心为锚点）；弹窗打开时不抢；悬浮件上
     *  （含展开的检查卡区域）不缩放——卡底下的树不可见，缩了也是瞎缩；
     *  分支导航列表内 = 滚列表并拦截（不透传给画布缩放，2026-09-14 用户定稿） */
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (this.popupOpen()) {
            return false;
        }
        if (this.screen.tree != null && this.screen.tree.onMouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        return !this.insideCollapseButton(mouseX, mouseY)
                && this.screen.canvas != null
                && this.screen.canvas.mouseScrolled(mouseX, mouseY, scrollY);
    }

    /** 点击/滚轮是否落在悬浮件上（"依次截断"/万能终端切换/检查卡——屏幕层树输入
     *  路由让位。检查卡展开时 = 整卡矩形：纯绘制层没有组件边界，占位由
     *  {@link InspectorCard#interactBounds()} 声明，底下的画布不可交互） */
    private boolean insideCollapseButton(double mouseX, double mouseY) {
        if (this.screen.collapseBtnRef != null && this.screen.collapseBtnRef.isInBoundingBox(mouseX, mouseY)) {
            return true;
        }
        if (this.screen.wutBtnRef != null && this.screen.wutBtnRef.isInBoundingBox(mouseX, mouseY)) {
            return true;
        }
        if (this.screen.inspectorRef != null) {
            var rect = this.screen.inspectorRef.interactBounds();
            return mouseX >= rect.getX() && mouseX < rect.getX() + rect.getWidth()
                    && mouseY >= rect.getY() && mouseY < rect.getY() + rect.getHeight();
        }
        return false;
    }

    // ---------- 节点事件（树组件回调 → C2S 载荷） ----------

    /**
     * 左键：机器图标点选 / Shift+左键拉黑 / 分支选用 / 解锁。
     * 机器图标与修饰左键立即送达（树组件不等双击窗口）；
     * 普通左键在双击资格节点上由树组件挂起到窗口结束再调进来。
     */
    @Override
    public boolean onNodeLeftClick(SmartNodeData hit, @Nullable TreeGraph.NodeOption option, boolean shift) {
        // 函数引用节点：左键 = 跳转到同类型物品的定义框（纯视口操作，不发任何包）
        if (hit.kind() == NodeKind.FUNCTION) {
            this.screen.focusFunctionDefinition(hit.key());
            return true;
        }
        // 展开节点（S-52 分页，纯客户端视图态 2026-09-19）：左键 = 再放 5 条，本地
        // 重建瞬时生效（不发包不落盘——行数据本来就在本地，只是行级过滤显隐）。
        // 全显收起态（amount=0）左键无操作（tooltip 未承诺左键动作）
        if (hit.kind() == NodeKind.EXPAND) {
            if (hit.pickParentItemId() != null && hit.amount() > 0) {
                this.screen.expandBranchesLocal(hit.pickParentItemId());
            }
            return true;
        }
        if (option != null) {
            // 机器图标点选（S-43）：图标是<b>纯机器级入口，且只在分支已选定后可达</b>——
            // 未选分支的机器行整行盖着遮罩（TreeGraph：图标不参与命中、无图标级悬停
            // 高亮），点击遮罩任意位置走下方节点手势=选用此分支，根本到不了这里。
            // 资格仍过 NodeGestures.machineSelectable 单一权威兜底（两端口径永不漂移）
            var slot = (MachineSlot) option.tag();
            if (NodeGestures.machineSelectable(hit)) {
                // 机器级选择 = 纯选择（2026-10-18 用户定稿"选择机器仅仅只是选择机器"）：
                // 本地翻高亮 + 服务端只写记忆不重发树——重发会整树重建，悬浮展开框
                // 闪烁、视口被拖动，高亮变化也被闪烁吞掉（用户实锤"没反应/跳动/闪烁"三连）
                this.screen.applyMachineChoiceLocal(hit.pickParentItemId(), slot.key());
                PacketDistributor.sendToServer(new SelectRecipe(
                        this.screen.anchor, hit.pickParentItemId(),
                        slot.recipeId().toString(), slot.key()));
            }
            return true;
        }
        if (shift && NodeGestures.blacklistable(hit)) {
            // Shift+左键：拉黑（与中键同语义）
            this.screen.markUserAction();
            PacketDistributor.sendToServer(new ToggleBlacklist(this.screen.anchor, hit.key()));
            return true;
        }
        // 未加载节点（S-58）：左键 = 请求服务端加载它的子树（C2S ExpandNode，整树重发）。
        // 必须排在"恢复全展开"之前——节点带着旧的配方选择记忆时，左键的意图仍是加载。
        // 只长出本节点下方的子树、节点自身不动：纯携带视口（同截断的反向操作——
        // 锚定会把节点拉回点击位反而整屏平移）
        if (NodeGestures.expandable(hit)) {
            this.screen.markUserAction(false);
            PacketDistributor.sendToServer(new ExpandNode(this.screen.anchor, hit.key()));
            return true;
        }
        if (!hit.label().isEmpty() && !hit.machines().isEmpty() && hit.pickParentItemId() != null) {
            if (hit.singleRecipeGroup()) {
                return true;   // 单配方组：没有配方可选，空白点击无事件（S-43 例外）
            }
            if (hit.branchRecipe() != null) {
                // 点在机器框空白处 = 选用该配方（配方级选择，机器选择随之清空）；
                // 居中当前分支（2026-12-13 定稿，同上）
                this.screen.centerOnNode(SmartTreePresenter.INSTANCE.nodeId(hit));
                PacketDistributor.sendToServer(new SelectRecipe(
                        this.screen.anchor, hit.pickParentItemId(),
                        hit.branchRecipe().toString(), ""));
            }
            return true;
        }
        if (NodeGestures.branchSelectable(hit)) {
            // 分支选用会切换配方 → 机器选择随之清除（服务端按空 machineId 处理）；
            // 居中当前分支（2026-12-13 定稿，同上）
            this.screen.centerOnNode(SmartTreePresenter.INSTANCE.nodeId(hit));
            PacketDistributor.sendToServer(new SelectRecipe(
                    this.screen.anchor, hit.pickParentItemId(),
                    hit.branchRecipe().toString(), ""));
            return true;
        }
        if (hit.selectionLocked()) {
            // 恢复全展开（清选择）：物品/材料统一用身份键（#sel 同格式）
            this.screen.markUserAction();
            PacketDistributor.sendToServer(new SelectRecipe(
                    this.screen.anchor, hit.key(), "", ""));
            return true;
        }
        return false;
    }

    /** 右键：绿色样板节点 = 展开/收起子树；普通节点 = 截断；材料节点（流体/化学品）= 截断（同一语义）；配方节点不响应 */
    @Override
    public void onNodeRightClick(SmartNodeData hit) {
        // 展开节点（S-52 分页，纯客户端）：右键 = 收回 5 条（下限 5；全显收起态同一
        // 入口——按钮常驻）；同样本地重建不发包
        if (hit.kind() == NodeKind.EXPAND) {
            if (hit.pickParentItemId() != null) {
                this.screen.collapseBranchesLocal(hit.pickParentItemId());
            }
            return;
        }
        // 非物品材料节点：与物品材料同语义的手动截断（金色叶子，可再右键取消）——
        // 身份键直接用 key（材料键，与物品截断同一记忆集合）。
        // markUserAction(false) 纯携带视口：截断/样板收起只删本节点<b>下方</b>的子树，
        // 节点自身不动，锚定把节点拉回点击位反而整屏平移像"视图重置"（2026-10-22 用户
        // 实锤）；选配方首击/解锁/拉黑仍是结构性锚定（分支收拢节点位移大，裸携带指空白）
        if (!hit.material().isEmpty()) {
            this.screen.markUserAction(false);
            PacketDistributor.sendToServer(new ToggleTruncation(
                    this.screen.anchor, hit.key()));
            return;
        }
        if (!hit.label().isEmpty()) {
            return;
        }
        this.screen.markUserAction(false);
        if (hit.patternCovered()) {
            PacketDistributor.sendToServer(new TogglePatternExpand(this.screen.anchor, hit.key()));
        } else {
            PacketDistributor.sendToServer(new ToggleTruncation(this.screen.anchor, hit.key()));
        }
    }

    /** 中键：机器图标/机器行 = 拉黑<b>那台机器</b>（TREE_SPEC S-20 2026-12-13 改版：
     *  键 = 槽图标的机器物品 id——拉黑熔炉后熔炼分支保留高炉等其它机器，旧配方 id 键
     *  会连分支一起拉黑，用户实锤"拉黑的实际上是当前分支而机器没被拉黑"）；单配方组
     *  物品节点 = 拉黑其机器行首选机器；物品节点 = 拉黑物品（配方/材料叶子不参与）。
     *  未选定分支的机器窗口<b>禁止一切交互</b>（左/中键同，S-43 两层入口）——只有
     *  "点击遮罩（整行任意位置）选分支"一个入口，先选分支才能拉黑/选用机器 */
    @Override
    public void onNodeMiddleClick(SmartNodeData hit, @Nullable TreeGraph.NodeOption option) {
        if (option != null) {
            if (hit.pickParentItemId() == null || !NodeGestures.machineSelectable(hit)) {
                return;   // 分支未选定：机器图标中键无动作（先点框空白选分支）
            }
            var slot = (MachineSlot) option.tag();
            this.blacklistMachine(hit, slot);
            return;
        }
        // 机器行整体中键 = 拉黑该行当前机器（选中者优先，否则首台）：单机器行永远不进
        // 展开态（无选择余地不展开），图标级命中只在展开态生效——不补这条单机器就
        // 无法拉黑（2026-09-14 实锤）
        if (!hit.label().isEmpty() && !hit.machines().isEmpty()) {
            if (!NodeGestures.machineSelectable(hit)) {
                return;   // 分支未选定：窗口只允许"点击遮罩选分支"（整行任意位置左键）
            }
            var slots = hit.machines();
            MachineSlot pick = null;
            for (MachineSlot slot : slots) {
                if (slot.selected()) {
                    pick = slot;
                    break;
                }
            }
            if (pick == null) {
                pick = slots.get(0);
            }
            this.blacklistMachine(hit, pick);
            return;
        }
        // 单配方组物品节点（自带 recipeId）：中键 = 拉黑其子机器行首选机器（槽图标
        // 物品 id；机器行缺失/全部无图标退回配方 id 兜底）——必须在物品黑名单分支
        // 之前（2026-12-11 用户实锤"对单机器的节点拉黑机器只会拉黑节点"；物品黑名单
        // 通道 = hub/叶子中键或 Shift+左键）
        if (NodeGestures.singleRecipeMachineBlacklist(hit)) {
            String key = this.screen.firstMachineKeyOf(hit.key(), hit.recipeId().toString());
            this.screen.markUserAction();
            PacketDistributor.sendToServer(new ToggleMachineBlacklist(this.screen.anchor, key));
            return;
        }
        if (!NodeGestures.blacklistable(hit)) {
            return;
        }
        this.screen.markUserAction();
        PacketDistributor.sendToServer(new ToggleBlacklist(
                this.screen.anchor, hit.key()));
    }

    /**
     * 拉黑一台机器（中键统一路径）：预判<b>当前分支是否随之消失</b>（2026-12-13 用户
     * 定稿"拉黑机器之后如果当前分支消失，则应该把视图中心锁定为上级节点"）——消失
     * 则居中上级物品节点，分支保留则维持点击锚定（行还在原地展开）。
     */
    private void blacklistMachine(SmartNodeData hit, MachineSlot target) {
        if (this.machineBlacklistKillsBranch(hit, target)) {
            this.screen.centerOnNode(hit.pickParentItemId());
        } else {
            this.screen.markUserAction();
        }
        PacketDistributor.sendToServer(new ToggleMachineBlacklist(
                this.screen.anchor, NodeGestures.machineBlacklistKey(target)));
    }

    /**
     * 拉黑这台机器后当前分支是否会消失（行内没有别的机器了）：与 {@code TreeEntries}
     * 的槽过滤同口径——同图标物品的槽全算这台机器；无图标槽的拉黑键退配方 id（服务
     * 端按配方过滤候选，组内其它候选客户端不可见，保守判消失——分支实际保留时上级
     * 节点也在视线内，偏差可接受）
     */
    private boolean machineBlacklistKillsBranch(SmartNodeData hit, MachineSlot target) {
        if (target.icon().isEmpty()) {
            return true;
        }
        var item = target.icon().getItem();
        for (MachineSlot slot : hit.machines()) {
            if (slot != target && !slot.icon().isEmpty()
                    && slot.icon().getItem() != item) {
                return false;   // 行内还有别的机器
            }
        }
        return true;
    }

    /**
     * 双击进处理样板编辑（资格由 {@link NodeGestures#doubleClickCapable} 判定：
     * 任意物品节点 / 带配方的材料节点 / 化学品配方机器行）。
     * 材料路径（材料节点/化学品机器行）：itemId 无意义（非物品产物），服务端按
     * 材料规格或配方 id 前缀（ae2intelligence:chem/）路由到化学品配方填充
     */
    @Override
    public boolean onNodeDoubleClick(SmartNodeData hit) {
        String itemId = hit.key();
        if (!hit.material().isEmpty() || ChemRecipeIds.is(hit.recipeId())) {
            itemId = "";
        }
        PacketDistributor.sendToServer(new OpenPatternEditor(
                this.screen.anchor, itemId,
                hit.recipeId() != null ? hit.recipeId().toString() : "", hit.material()));
        return true;
    }
}

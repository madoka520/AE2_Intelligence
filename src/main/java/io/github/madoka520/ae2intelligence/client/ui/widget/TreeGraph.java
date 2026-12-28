package io.github.madoka520.ae2intelligence.client.ui.widget;

import io.wispforest.owo.ui.core.OwoUIDrawContext;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * 通用树组件（与业务无关）：族谱式布局 + 多分支展开，绘制在
 * {@link CanvasComponent} 画布上（视口状态/拖拽/缩放由画布持有）。
 * <p>
 * 节点的呈现（图标/文字/颜色/行内选项/提示）与事件语义全部经
 * {@link Presenter} / {@link Listener} 由业务注入——本类只认识
 * "深度序列 → 父子树 → 布局 → 绘制/命中/悬停/行内选项展开动画/双击窗口"。
 * <p>
 * 内部分工（都是本包内的类，只读 TreeGraph 的状态）：{@link TreeLayout} 布局；
 * {@link TreeGeometry} 屏幕几何与命中矩形；{@link TreePainter} 绘制；
 * {@link ViewportNavigation} 视口导航（居中/锚定/飞行/跳转后退）；
 * {@link ClickArbiter} 双击判定；{@link ExpandAnim} 机器框展开的位移场；
 * {@link BranchNav} 分支导航列表。本类自己留着：对外契约、数据管线
 * （{@link #setData} 与重排）、点击路由、每帧编排（{@link #draw}），
 * 以及跨重建存活的 {@link Session}。
 * <p>
 * 交互约定：
 * <ul>
 * <li>行内选项（如机器框）默认<b>收起</b>只显示选中/首个，悬浮整行展开全部
 *     （按 Style.optionWrap 个一行折行；展开 = <b>位移覆盖</b>而非重排——布局恒为
 *     收起态规范几何，右翼邻居平移 ΔW·p、展开节点后代下移 ΔRows·p、其余节点零位移，
 *     框体宽高与格位可见性用同一进度 p 插值，任意瞬间几何自洽：不压邻居、连线不倒挂；
 *     500ms 离开宽限，禁用浮层遮挡）；点选项立即执行、不等双击窗口；
 *     收起态点击框体 = 普通节点点击（业务侧解释为选配方）；</li>
 * <li>双击窗口内同身份连点 = 双击；有双击资格的节点，其未修饰左键单击
 *     挂起到窗口结束再执行（双击发生时取消）——避免双击的第一下误触发单击；</li>
 * <li>Shift+左键 / 中键不参与挂起，立即送达。</li>
 * <li>节点外框形状由 {@link Presenter#diamondFrame} 决定（SPEC S-55）：物品/材料节点
 *     可画成<b>菱形</b>（图标正向居中、尺寸不变；外接框 = 图标边长的两倍，节点间距
 *     按外接框撑开），机器行恒为矩形。<b>命中与悬停恒按内容框</b>——图标那一圈矩形，
 *     与画矩形框时完全相同的区域；菱形的尖角只是装饰，不参与命中。</li>
 * </ul>
 */
public class TreeGraph<T> implements CanvasComponent.Content {

    /** 种子：DFS 序的（深度, 业务数据）序列，树按它还原父子结构 */
    public record Seed<T>(int depth, T data) {
    }

    /** 行内可点选选项（通用机器槽）：图标 + 选中态 + 业务令牌（tag 原样回传） */
    public record NodeOption(ItemStack icon, boolean selected, Object tag) {
    }

    /**
     * 业务 → 视图 的分派回调。图标/文字/颜色/角标/选项/分组在节点构建时
     * <b>快照一次</b>；paint/tooltip/nodeId/doubleClickCapable 每次交互实时调用。
     */
    public interface Presenter<T> {

        /** 物品图标；空 = 自绘（{@link #customPaint}）或文字回退节点 */
        ItemStack icon(T data);

        /** 文字回退内容；空 = 非文字节点 */
        String text(T data);

        /** 是否为非物品图标节点（走 {@link #paint} 自绘，如流体/化学品） */
        boolean customPaint(T data);

        /**
         * 非物品图标的自绘：调用方给出方框外沿的屏幕位置与尺寸和当前缩放，
         * 业务自行组织姿态/查看器渲染器与手绘兜底。
         */
        void paint(OwoUIDrawContext context, T data, int sx, int sy, int size, float zoom);

        /** 右下角数量角标（<=1 不显示） */
        int badge(T data);

        /** 多配方书签竖条（true = 节点框左侧画 2px 竖条，Style.bookmark 色）——
         *  2026-10-18 用户定稿"存在多种配方的物品节点即使是函数节点也应特别标识" */
        default boolean bookmark(T data) {
            return false;
        }

        /**
         * 节点外框形状：true = <b>菱形</b>（物品/材料节点——与机器行的矩形靠形状一眼
         * 区分，SPEC S-55）；默认 false = 矩形。只换外框的画法：图标仍正向居中、尺寸
         * 不变，<b>命中与悬停仍按内容框</b>（图标那一圈矩形，与矩形框时完全相同），
         * 手势/提示/连线全不受影响。菱形要把正着放的图标整个框住，外接框只能是图标
         * 边长的两倍（内接正方形只有菱形宽度的一半），所以菱形节点比矩形节点占位大、
         * 节点间距随之撑开。机器行与文字回退节点恒为矩形（本标记对其无效）
         */
        default boolean diamondFrame(T data) {
            return false;
        }

        /** 子行是否"分支"（分支导航列表只对分支类子行弹）：默认 true 保持既有行为；
         *  业务侧覆写排除配方/机器行——其子行全是材料，>6 格的配方悬停会弹出
         *  把材料当分支列的无意义列表（2026-10-22 用户实锤"分页的列表预览
         *  根本没法看"，材料分页修复后配方行恒全显材料必触发） */
        default boolean childrenAreBranches(T data) {
            return true;
        }

        /** 状态色（方框半透明底 + 描边） */
        int color(T data);

        /** 行内可点选选项（机器行等）；空列表 = 普通节点 */
        List<NodeOption> options(T data);

        /**
         * 行内选项当前是否可点选（默认可）。false = 该行选项被<b>遮罩</b>盖住——遮罩
         * <b>无色透明、不绘制</b>，只拦点击：图标不参与点击命中，点击框内任意位置都走
         * 普通节点手势；悬浮展开照常，悬停到图标上 tooltip 照常报出该选项，只是不给
         * 图标级悬停高亮（图标本身不可点）。业务侧用于"分支未选定先选分支"——整行即
         * "选用此分支"的可点目标，选定后遮罩撤走、图标可选（2026-12-13 用户定稿）。
         */
        default boolean optionsInteractive(T data) {
            return true;
        }

        /** 分组标记：相邻兄弟不同组时布局额外加间隙（如配方分支）；无分组返回 null */
        Object branchGroup(T data);

        /** 悬停提示行（hoveredOption = 悬停中的行内选项，可空） */
        List<Component> tooltip(T data, @Nullable NodeOption hoveredOption);

        /** 双击资格：只有可双击的节点其未修饰左键单击才挂起到双击窗口结束 */
        boolean doubleClickCapable(T data);

        /** 点击身份（双击判定"同一节点"的比较键） */
        String nodeId(T data);

        /** 分组框标记：true = 本节点的子树画在半透明定义框里（如同类型物品的函数定义）；默认无 */
        default boolean boxed(T data) {
            return false;
        }

        /**
         * 分组框标记：非 null = 本节点所属<b>分组</b>（该串同时作组键与框顶标题）。
         * 按<b>根</b>生效：种子里同组连续的根并排为一个块，整块画半透明框 +
         * 顶题（模组名等），块间垂直堆叠留空；null = 不参与分组。
         * 全图无任何分组时布局走原有路径（主树 + 定义带），完全不受影响
         */
        default String groupTitle(T data) {
            return null;
        }

        /**
         * 组块框顶题条内容自绘（group = 组键）：返回 true = 业务已画（如模组图标）；
         * false = 组件默认画题文文字。height 为题条像素高，每帧渲染线程调用
         * （懒加载纹理等重活在业务侧自行缓存）
         */
        default boolean paintGroupHeader(OwoUIDrawContext context, String group,
                                         int x, int y, int height, float zoom) {
            return false;
        }

        /** 组块框顶题条的悬停提示（如模组名）；空列表 = 无提示 */
        default List<Component> groupTooltip(String group) {
            return List.of();
        }
    }

    /** 节点事件：材料/物品节点四个手势 + 行内选项点选（并入左键，option 非空） */
    public interface Listener<T> {

        /**
         * 左键：option 非空 = 点在行内选项上（tag 携带业务数据）；
         * shift = 修饰左键（业务自行解释，如替代中键动作）。立即送达。
         */
        boolean onNodeLeftClick(T data, @Nullable NodeOption option, boolean shift);

        void onNodeRightClick(T data);

        /** 中键：option 非空 = 点在行内选项上（如拉黑该机器）；物品节点 = 拉黑物品 */
        void onNodeMiddleClick(T data, @Nullable NodeOption option);

        boolean onNodeDoubleClick(T data);
    }

    /** 视觉常量注入（连线/悬停/状态底/选项选中描边/分组定义框/组块框/选项每行图标数/
     *  面板朝向的文字色），业务从自家色板取值——每次建树<b>现取</b>（配色主题可切换，
     *  NEVER 缓存成 static final） */
    public record Style(int line, int hoverTint, int statusAlpha, int selectedTint, int functionBox,
                        int groupBox, int optionWrap, int bookmark, int text) {
    }

    /** 最近一次节点/选项点击锚点（点击身份 + 全屏坐标）：用户动作触发的树重发
     *  经它锚定视口——选配方收拢分支后节点布局坐标大幅漂移，裸携带旧 pan 会把
     *  视口留在新布局的空白处（2026-09-18 用户实锤"视图不知道跑哪去了"） */
    public record ClickAnchor(String nodeId, int x, int y) {
    }

    /**
     * 树会话状态（跨重建存活）：揭示的定义组 / 跳转后退栈与落点 / 落地高亮 /
     * 展开中的机器框目标 / 最近点击锚点。字段按"屏幕与树组件共享的活状态"语义
     * 直接公开读写（同 {@link TreeNode} 的包内数据载体惯例）。
     */
    public static final class Session {
        /** 已渲染的函数定义组（nodeId 集合）——定义组默认不渲染，首次点击其引用才放行 */
        public final java.util.HashSet<String> revealedDefs = new java.util.HashSet<>();
        /** 展开中的机器框目标（nodeId；null = 无）——悬浮展开跨重发保持（选完机器不塌） */
        @Nullable
        public String expandedOptionNodeId;
        /** 落地高亮目标（nodeId）与截止时刻（跳转定义后几秒；组件实例内的 highlightNode
         *  只是重绑缓存，权威在这里） */
        @Nullable
        public String highlightNodeId;
        public long highlightUntil;
        /** 函数跳转的后退栈（上限 16，见 push 处）与当前落点定义框（返回按钮锚） */
        public final java.util.ArrayDeque<JumpBackEntry> jumpBack = new java.util.ArrayDeque<>();
        @Nullable
        public String jumpTargetNodeId;
        /** 最近一次节点/选项点击锚点（视口跨重建锚定用；屏幕的 pendingUserAnchor 消费） */
        @Nullable
        public ClickAnchor lastClick;
    }

    /**
     * 函数跳转的后退栈条目（浏览器后退语义，上限 16）：跳转<b>前</b>的视口快照
     * {zoom, panX, panY} + 跳转<b>前</b>所在的定义框（null = 主树）。带框 id 是为
     * 后退后重锚返回按钮——二级跳转 A→B 后退一步，按钮要出现在一级框 A 上而非
     * 留在 B（2026-09-18 用户实锤）
     */
    record JumpBackEntry(double zoom, int panX, int panY, @Nullable String fromBoxId) {
    }

    /** 双击判定窗口（毫秒）：同身份连点间隔小于此值视为双击 */
    public static final long DOUBLE_CLICK_MS = 400;

    /** 离开展开行的收起宽限（毫秒）：立即缩回太突兀，稍作停留再收 */
    private static final long EXPAND_GRACE_MS = 500;

    /** 展开位移过渡时长（毫秒，ease-out cubic） */
    private static final long EXPAND_ANIM_MS = 160;

    final CanvasComponent canvas;

    final Presenter<T> presenter;

    final Style style;

    @Nullable
    Listener<T> listener;

    /** 跨重建存活的交互状态（屏幕持有一个 Session 逐实例转交；见四参构造器） */
    final Session session;

    /** 屏幕几何（布局坐标 → 屏幕坐标 / 方框尺寸 / 命中），只读本实例的状态 */
    final TreeGeometry<T> geometry = new TreeGeometry<>(this);

    /** 点击判定（双击窗口 + 挂起的单击：有双击资格的节点，未修饰左键单击等窗口结束再执行） */
    final ClickArbiter<T> clicks = new ClickArbiter<>(this);

    /** 视口导航（顶级居中 / 点击锚定 / 节点居中 / 整树适配 / 飞行动画 / 函数跳转与后退） */
    final ViewportNavigation<T> viewport = new ViewportNavigation<>(this);

    /** 分支导航列表（悬停多分支节点时在右侧弹出的迷你合成表列表） */
    final BranchNav<T> branchNav = new BranchNav<>(this);

    /** 绘制（定义框/组块框/节点与连线/机器框/落地增辉/HUD 按钮），画的过程中记下悬停目标与按钮的命中矩形 */
    private final TreePainter<T> painter = new TreePainter<>(this);

    /** 构建时的原始种子（选项行展开/收起重布局用） */
    final List<Seed<T>> seeds = new ArrayList<>();

    final List<TreeNode<T>> roots = new ArrayList<>();

    final List<TreeNode<T>> flat = new ArrayList<>();

    int graphWidth = 60;

    /** 最深内容行（行单位，小数）；普通树 == 最大深度 + 1 */
    double maxRow = 0;

    /** 当前可见节点里有菱形外框的（relayout 时判定）：间距下限改按菱形外接框算 */
    boolean anyDiamond;

    /**
     * 定义组（boxed 根）常显模式：开启时全部定义组直接参与布局/绘制/命中，
     * 不做"点击引用才揭示"的惰性过滤。默认关闭（树屏语义——定义组占画面，
     * 惰性揭示 2026-09-14 用户定稿）；管理总览开启（2026-09-20 用户定稿"管理
     * 样板用的界面，所有样板都该显示出来，函数定义组不该点击才出现"）。
     * 引用节点的左键跳转/落地增辉/后退栈在两种模式下照常工作
     */
    private boolean boxedAlwaysVisible = false;

    /** 悬停中的节点本体（null = 未悬停在节点上） */
    @Nullable
    TreeNode<T> hoveredNode;

    /** 悬停中的行内选项（null = 未悬停在选项图标上） */
    @Nullable
    NodeOption hoveredOption;

    /** 顶题条悬停中的组键（null = 未悬停；节点悬停优先） */
    @Nullable
    String hoveredGroup;

    /** 展开中的机器框节点（跨帧保留：默认收起只显示选中/首个，悬浮展开全部；
     *  每帧无任何悬停时按宽限收起，见 draw 尾部）。展开几何由 {@link #expandAnims}
     *  位移场叠加，本字段只管"目标是谁"（悬停/宽限状态机） */
    @Nullable
    TreeNode<T> expandedOptionNode;

    /** 机器框展开位移场（2026-09-18 定稿"只把边上的推开"）：布局只产<b>收起态</b>
     *  规范几何，展开不再是"重排"而是叠加一个由单一进度驱动的位移场——右翼邻居
     *  平移 ΔW·p、展开节点后代行偏移 +ΔRows·p、其余节点零位移；框体宽高与格位
     *  可见性用同一 p 插值，空间腾出多少框就长多少——过渡任意瞬间几何自洽：
     *  不压邻居、框底与子行永不倒挂（连线无闪烁）、左翼与上方纹丝不动。
     *  悬停换行时旧场回收 + 新场铺开同帧纯函数求和，一次平滑过渡 */
    private final java.util.ArrayList<ExpandAnim> expandAnims = new java.util.ArrayList<>();

    /** 机器框失去悬停的时刻（0 = 悬停中；宽限期内移回不收起） */
    private long expandLostSince;

    /** 布局推让动画进行中（x/行偏移向目标插值，见 draw 头部） */
    private boolean layoutAnimating;

    /** 落地高亮的定义框节点（截止时刻在 {@link Session#highlightUntil}） */
    @Nullable
    TreeNode<T> highlightNode;

    /** 右下角"返回"按钮的屏幕矩形（draw 时更新；栈空 = null 不画） */
    @Nullable
    int[] backBtn;

    /** 右下角"定位"按钮的屏幕矩形（draw 时更新；null = 本帧未画） */
    @Nullable
    int[] locateBtn;

    /** 树绘制在 canvas 上；呈现与事件经 presenter/listener 注入，视觉常量经 style。
     *  Session 自建（无跨重建保持需求的图：管理总览等） */
    public TreeGraph(CanvasComponent canvas, Presenter<T> presenter, Style style) {
        this(canvas, presenter, style, new Session());
    }

    /**
     * 树绘制在 canvas 上，交互状态装在<b>共享会话</b>里。屏幕层的重建会换组件实例
     * （携带视口）——曾经逐字段经 Carry 记录搬运，漏一个字段就是一次状态丢失 bug
     * （expandedHubs/revealedDefs/视口锚定三轮实锤，2026-09-18）；收敛成会话对象后
     * <b>新增状态默认跟走</b>，Carry 机制整体废除（2026-09-19）。实例内只留帧级
     * 瞬态（悬停/位移场/布局动画），重建语义上应复位的也自然复位
     */
    public TreeGraph(CanvasComponent canvas, Presenter<T> presenter, Style style, Session session) {
        this.canvas = canvas;
        this.presenter = presenter;
        this.style = style;
        this.session = session;
        canvas.setContent(this);
    }

    /** 设置节点事件监听（屏幕/业务侧实现） */
    public void setListener(@Nullable Listener<T> listener) {
        this.listener = listener;
    }

    /** 屏幕层悬停阻断区供给（检查卡展开区等，null = 无阻断）：画布输入是屏幕级
     *  直路由不经 owo，悬浮件只画不收输入时，其占位经此声明——阻断区内不触发
     *  节点悬停/机器框展开/分支导航/tooltip（点击与滚轮的让位在屏幕层守卫） */
    @Nullable
    private java.util.function.Supplier<net.minecraft.client.renderer.Rect2i> hoverBlock;

    /** 设置悬停阻断区供给（null = 清除） */
    public void setHoverBlock(@Nullable java.util.function.Supplier<net.minecraft.client.renderer.Rect2i> block) {
        this.hoverBlock = block;
    }

    /** 指针是否落在悬停阻断区内 */
    boolean insideHoverBlock(double gx, double gy) {
        var rect = this.hoverBlock == null ? null : this.hoverBlock.get();
        return rect != null && gx >= rect.getX() && gx < rect.getX() + rect.getWidth()
                && gy >= rect.getY() && gy < rect.getY() + rect.getHeight();
    }

    /**
     * 新树数据：按种子重建节点与布局。<b>不在此时定位视口</b>——定位由业务经
     * {@link #requestCenterRoot()} 请求、推迟到首帧 draw 执行（SPEC S-30：等渲染布局
     * 完成、画布拿到实际指派尺寸后再定位）。跨重建的交互状态（揭示/高亮/展开目标/后退栈）
     * 在共享 {@link Session} 里——按点击身份（nodeId）在新种子里重绑实例缓存：
     * 选完机器触发整树重发重建后，展开的机器框不塌陷（用户规则：选完机器
     * 不需要主动关闭展开的框）；高亮窗口内的重发也不丢高亮（含剩余时长）。
     * 位移场随重建重置，命中时建 p=1 稳态场（重发即新画面，不播 160ms 过渡）
     */
    public void setData(List<Seed<T>> seeds) {
        this.expandedOptionNode = null;
        this.expandAnims.clear();
        this.seeds.clear();
        this.seeds.addAll(seeds);
        // 重建也走动画：旧位置按 nodeId 接续（见 relayout），清单/树数据更新后
        // 存活节点从旧位置滑向新布局（如总览取出后补位），换目标/首次数据无匹配直接落位
        this.relayout(true);
        if (this.session.expandedOptionNodeId != null) {
            for (TreeNode<T> node : this.flat) {
                if (this.session.expandedOptionNodeId.equals(this.presenter.nodeId(node.data))
                        && !node.options.isEmpty()) {
                    this.expandedOptionNode = node;
                    this.expandAnims.add(new ExpandAnim(this, node, 1, 1));
                    break;
                }
            }
        }
        if (this.session.highlightNodeId != null) {
            for (TreeNode<T> node : this.flat) {
                if (node.boxed && this.session.highlightNodeId.equals(this.presenter.nodeId(node.data))) {
                    this.highlightNode = node;
                    break;
                }
            }
        }
    }

    /** 就地重建全部节点的行内选项快照：业务侧原地改了数据里的选项状态后调用
     *  （如机器级选择本地翻高亮）——选项个数不变、几何不动，不触发重排/重建/动画，
     *  悬浮展开框与视口完全不受影响（2026-10-18 用户定稿"选择机器仅仅只是选择机器"） */
    public void refreshOptions() {
        for (TreeNode<T> node : this.flat) {
            node.options.clear();
            node.options.addAll(this.presenter.options(node.data));
        }
    }

    /** 遍历全部节点的业务数据（本地就地状态刷新用，配合 {@link #refreshOptions()}） */
    public void forEachData(java.util.function.Consumer<T> action) {
        for (TreeNode<T> node : this.flat) {
            action.accept(node.data);
        }
    }

    /** 记录点击锚点（onMouseClicked 的全部真实点击路径调用：选项左键/选项中键/节点手势） */
    private void recordClick(TreeNode<T> node, double gx, double gy) {
        String id = this.presenter.nodeId(node.data);
        if (id != null) {
            this.session.lastClick = new ClickAnchor(id, (int) gx, (int) gy);
        }
    }

    /**
     * 按当前种子重跑布局：恒为<b>收起态</b>规范几何——机器框展开由位移场叠加
     * （{@link #expandAnims}），展开/收起 NEVER 触发重排（不会重定心级联/定义带
     * 重排）。视口的缩放/平移保持不动。
     */
    void relayout(boolean animate) {
        // 动画起点：按点击身份（nodeId）记录旧位置——身份键在"同实例重排"（机器框
        // 展开/收起）与"换数据实例的重建"（清单/树数据更新）两种场景下都稳定；
        // 按数据实例身份记（旧 IdentityHashMap）在重建时永远接不上（新实例全换，
        // 重建动画形同虚设）。首次构建无旧位置 = 直接落位
        var oldX = new HashMap<String, Double>();
        var oldRow = new HashMap<String, Double>();
        if (animate) {
            for (TreeNode<T> node : this.flat) {
                String id = this.presenter.nodeId(node.data);
                if (id != null) {
                    oldX.put(id, node.x);
                    oldRow.put(id, node.rowOffset);
                }
            }
        }
        var nodes = new ArrayList<TreeNode<T>>(this.seeds.size());
        int skipBelow = -1;   // 跳过中的定义子树：>=0 = 连同子孙整段跳到下一个不深于根的行
        for (Seed<T> seed : this.seeds) {
            if (skipBelow >= 0) {
                if (seed.depth() > skipBelow) {
                    continue;   // 未揭示定义组的子孙一起跳过（血泪：只跳根行会让整棵
                }               // 子树成孤儿，深度栈把它们嫁接到主树根下=树上凭空多出
                skipBelow = -1; // 别的物品的配方分支，2026-09-14 用户实锤"配方错乱"）
            }
            var node = new TreeNode<>(seed, this.presenter);
            // 函数定义组默认不渲染：未揭示（从未点击过其引用）的 boxed 根整段跳过——
            // 布局/绘制/命中全都不存在，主树独占画面（2026-09-14 用户定稿）。
            // 常显模式（boxedAlwaysVisible）不过滤：管理总览要全部样板可见（2026-09-20
            // 用户定稿），跳转/增辉/后退栈照常
            String id = this.presenter.nodeId(seed.data());
            if (!this.boxedAlwaysVisible && node.boxed
                    && (id == null || !this.session.revealedDefs.contains(id))) {
                skipBelow = seed.depth();
                continue;
            }
            nodes.add(node);
        }
        var layout = new TreeLayout<>(nodes, this.canvas.viewWidth(), this.style.optionWrap());
        this.roots.clear();
        this.flat.clear();
        this.roots.addAll(layout.roots);
        this.flat.addAll(layout.flat);
        this.maxRow = layout.maxRow;
        this.anyDiamond = this.flat.stream().anyMatch(TreeGeometry::isDiamond);
        this.graphWidth = layout.graphWidth;
        // 跳转落地目标重绑（relayout 重建全部节点实例，按 nodeId 找回）
        this.viewport.jumpTargetNode = null;
        if (this.session.jumpTargetNodeId != null) {
            for (TreeNode<T> node : this.flat) {
                if (node.boxed && this.session.jumpTargetNodeId.equals(this.presenter.nodeId(node.data))) {
                    this.viewport.jumpTargetNode = node;
                    break;
                }
            }
        }
        // 展开状态重绑（relayout 重建全部节点实例）：悬停目标与位移场锚点按 nodeId
        // 找回并重算作用集（拓扑可能已变）；找不回（数据变化吞掉了该行）丢弃
        // ——仍在悬停的话下一帧 drawNode 会重新建场
        if (this.expandedOptionNode != null) {
            String expandId = this.presenter.nodeId(this.expandedOptionNode.data);
            this.expandedOptionNode = expandId == null ? null : this.findOptionNode(expandId);
        }
        if (!this.expandAnims.isEmpty()) {
            var animIter = this.expandAnims.iterator();
            while (animIter.hasNext()) {
                ExpandAnim anim = animIter.next();
                TreeNode<T> rebound = this.findOptionNode(anim.nodeId);
                if (rebound == null) {
                    animIter.remove();
                } else {
                    anim.node = rebound;
                    anim.computeDisplacement();
                }
            }
        }
        if (animate) {
            for (TreeNode<T> node : this.flat) {
                String id = this.presenter.nodeId(node.data);
                Double oldXv = id == null ? null : oldX.get(id);
                if (oldXv != null) {
                    node.x = oldXv;
                }
                Double oldRowv = id == null ? null : oldRow.get(id);
                if (oldRowv != null) {
                    node.rowOffset = oldRowv;
                }
            }
            this.layoutAnimating = true;
        } else {
            this.layoutAnimating = false;   // 落位即终态：终止任何在途推让动画（起飞不空等）
        }
    }

    /** 按点击身份找回带行内选项的可见节点（展开目标/位移场锚点跨 relayout 重绑共用） */
    @Nullable
    private TreeNode<T> findOptionNode(String nodeId) {
        for (TreeNode<T> node : this.flat) {
            if (!node.options.isEmpty() && nodeId.equals(this.presenter.nodeId(node.data))) {
                return node;
            }
        }
        return null;
    }

    /** 请求顶级节点居中（首载/换目标/收割级联期间，SPEC S-30）；实际定位在下一帧渲染后执行 */
    public void requestCenterRoot() {
        this.viewport.requestCenterRoot();
    }

    /**
     * 请求视口锚定（用户动作触发的树重发）：下一帧 draw 把节点中心对齐到目标屏幕
     * 位置（平移补偿布局漂移——选配方收拢分支后节点坐标大幅移动，裸携带旧 pan
     * 会指向空白）。返回节点是否在树中（不在 = 不挂起，调用方保底用携带 pan）
     */
    public boolean requestAnchorViewport(String nodeId, int x, int y) {
        return this.viewport.requestAnchorViewport(nodeId, x, y);
    }

    /**
     * 请求节点<b>居中</b>于视口（2026-12-13：选中分支=当前分支、拉黑机器致分支
     * 消失=上级节点——与 {@link #requestAnchorViewport} 的"拉回点击位"并存，
     * 目标恒为画布视口中心，坐标在 draw 施放时按实际布局计算）。返回节点是否
     * 在树中（不在 = 不挂起，调用方保底用携带 pan）
     */
    public boolean requestCenterNode(String nodeId) {
        return this.viewport.requestCenterNode(nodeId);
    }

    /**
     * 纵向适配：缩放至整棵树高度恰好放进视口（上限 100%、下限 50%），内容居中。
     * "收"按钮的重置专用——深树的底层收起发生在视野外，不缩放到全貌的话
     * 每次点击的变化根本看不见（"点了没反应"的真正原因）
     */
    public void fitVertically() {
        this.viewport.fitVertically();
    }

    /** 定义组常显模式开关（见字段 javadoc）；须在 setData 之前设置 */
    public void setBoxedAlwaysVisible(boolean alwaysVisible) {
        this.boxedAlwaysVisible = alwaysVisible;
    }

    /**
     * 把视口平移到指定身份的分组定义框（缩放保持不动；找不到返回 false）。
     * 纵向与 screenY 同口径（层级 × 屏幕级距），横向与 screenX 同口径（布局 x × 横向间距）
     */
    public boolean focusDefinition(String key) {
        return this.viewport.focusDefinition(key);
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
    public void goBack() {
        this.viewport.goBack();
    }

    /**
     * 滚轮：指针在分支导航列表内 = 滚动列表（<b>拦截</b>，不透传给画布缩放——
     * 悬着列表想翻页却把整棵树缩放了是事故，2026-09-14 用户定稿）；返回是否消费
     */
    public boolean onMouseScrolled(double gx, double gy, double delta) {
        return this.branchNav.onMouseScrolled(gx, gy, delta);
    }

    /** 视口内坐标命中测试：遍历全部节点方框（几何与绘制完全一致，含 1px 描边余量） */
    @Nullable
    private TreeNode<T> hitNode(double gx, double gy) {
        for (TreeNode<T> node : this.flat) {
            // 命中区域 = 方框外沿（与绘制完全一致；机器框随折行加宽加高；菱形按内容框）
            if (this.geometry.inNodeFrame(node, gx, gy)) {
                return node;
            }
        }
        return null;
    }

    /** 选项点击命中：展开中的选项行 + 具体选项 */
    private record OptionHit<T>(TreeNode<T> node, NodeOption option) {
    }

    /**
     * 视口内坐标命中<b>展开中</b>机器框里的具体图标（过渡期只命中已"长出"的格位）：
     * 收起态只显示一台（在节点框内），点击它走普通节点命中（业务侧 = 选配方，两段式的第一击）
     */
    @Nullable
    private OptionHit<T> hitOption(double gx, double gy) {
        if (this.expandedOptionNode == null || this.expandProgressOf(this.expandedOptionNode) <= 0) {
            return null;
        }
        TreeNode<T> node = this.expandedOptionNode;
        // 被遮罩盖住的行：图标不参与命中，点击落到节点框（普通节点手势）
        if (node.options.isEmpty() || !this.presenter.optionsInteractive(node.data)) {
            return null;
        }
        for (int i = 0; i < node.options.size(); i++) {
            if (this.geometry.slotVisible(node, i) && this.geometry.optionIconRect(node, i).contains(gx, gy)) {
                return new OptionHit<>(node, node.options.get(i));
            }
        }
        return null;
    }

    /** 节点当前关联的位移场（null = 无） */
    @Nullable
    private ExpandAnim animOf(TreeNode<T> node) {
        for (ExpandAnim anim : this.expandAnims) {
            if (anim.node == node) {
                return anim;
            }
        }
        return null;
    }

    /** 节点的展开进度（0=收起，1=完全展开，过渡期 0..1）——框体宽高/格位可见性/
     *  选项绘制形态的唯一进度源，与位移场共用，几何恒自洽 */
    double expandProgressOf(TreeNode<T> node) {
        ExpandAnim anim = this.animOf(node);
        return anim == null ? 0 : Math.max(0, Math.min(1, anim.p));
    }

    /** 位移场目标管理（draw 尾部调用）：当前悬停目标过渡到 1，其余在场场回落到 0 */
    private void updateExpandTransitions() {
        long now = System.currentTimeMillis();
        ExpandAnim target = null;
        if (this.expandedOptionNode != null) {
            target = this.animOf(this.expandedOptionNode);
            if (target == null) {
                target = new ExpandAnim(this, this.expandedOptionNode, 0, 1);
                this.expandAnims.add(target);
            } else if (target.to < 1) {
                target.from = target.p;
                target.to = 1;
                target.startMs = now;
            }
        }
        for (ExpandAnim anim : this.expandAnims) {
            if (anim != target && anim.to > 0) {
                anim.from = anim.p;
                anim.to = 0;
                anim.startMs = now;
            }
        }
    }

    // ---------- 输入仲裁（画布转发：全屏坐标） ----------
    /**
     * 视口内的点击路由：行内选项优先（展开带在收起框之外，走普通节点命中
     * 会被当成空白处）；命中节点 → 节点手势；未命中返回 false（画布进入拖拽）。
     */
    @Override
    public boolean onMouseClicked(double gx, double gy, int button) {
        // 返回按钮（函数跳转后退）：飞回跳转前视口
        if (button == 0 && this.backBtn != null) {
            int[] r = this.backBtn;
            if (gx >= r[0] && gx < r[0] + r[2] && gy >= r[1] && gy < r[1] + r[3]) {
                this.goBack();
                return true;
            }
        }
        // 分支导航列表：点条目 = 视口飞到该分支子树中心（宽 hub 快速导航）
        if (button == 0 && this.branchNav.onMouseClicked(gx, gy)) {
            return true;
        }
        // 右下角"定位"按钮：平滑飞回（顶级节点居中 + 缩放回 100%，平移缩放同时插值）
        if (button == 0 && this.locateBtn != null) {
            int[] r = this.locateBtn;
            if (gx >= r[0] && gx < r[0] + r[2] && gy >= r[1] && gy < r[1] + r[3]) {
                int[] target = this.viewport.rootCenterTarget();
                if (target != null) {
                    this.viewport.animateViewportTo(1.0, target[0], target[1], 450);
                }
                return true;
            }
        }
        if (button == 0) {
            var option = this.hitOption(gx, gy);
            if (option != null) {
                // 选项点击立即执行，不参与双击窗口
                this.recordClick(option.node, gx, gy);
                if (this.listener != null) {
                    this.listener.onNodeLeftClick(option.node.data, option.option(), Screen.hasShiftDown());
                }
                return true;
            }
        }
        if (button == 2) {
            // 中键命中行内选项：携带选项送达（如拉黑该机器），消费不落空
            var optionHit = this.hitOption(gx, gy);
            if (optionHit != null) {
                this.recordClick(optionHit.node, gx, gy);
                if (this.listener != null) {
                    this.listener.onNodeMiddleClick(optionHit.node.data, optionHit.option());
                }
                return true;
            }
        }
        var node = this.hitNode(gx, gy);
        if (node == null) {
            return false;
        }
        this.recordClick(node, gx, gy);
        this.clicks.onNodeClicked(node, button);
        return true;
    }

    // ---------- 绘制 ----------
    /**
     * 每帧绘制入口（编排器）：视口结算 → 位置合成 → 定义框/组块/节点 → 落地高亮 →
     * 展开状态机 → HUD/分支导航 → tooltip 分派。各阶段拆为独立方法（2026-09-18
     * 用户指出 draw 过长后拆分——顺序即副作用顺序，勿调换）。
     */
    @Override
    public void draw(OwoUIDrawContext context, CanvasComponent canvas, int mouseX, int mouseY) {
        this.viewport.applyViewportUpdates();
        this.applyFramePositions();
        this.painter.drawFunctionLayer(context, mouseX, mouseY);
        this.hoveredGroup = null;
        this.painter.drawGroupBoxes(context, mouseX, mouseY);
        for (TreeNode<T> root : this.roots) {
            this.painter.drawNode(context, root, mouseX, mouseY);
        }
        this.painter.drawHighlight(context);
        this.updateExpandGrace();
        this.painter.drawHud(context, mouseX, mouseY);
        this.branchNav.drawBranchNav(context, mouseX, mouseY);
        this.routeTooltip();
    }

    /**
     * 帧位置合成：悬停复位 → 展开位移场推进（布局恒为收起态规范几何，叠加量每帧
     * 重算无残留）→ 推让动画指数逼近"规范+叠加"（收敛目标含叠加量——曾各写各的
     * 互相覆写、完成检测被叠加量糊住永不收敛，跳转起飞死等，2026-09-18 实锤
     * "首次点函数画面乱跳"）；非动画但叠加在场 → 直写合成位 → 挂起跳转起飞
     */
    private void applyFramePositions() {
        this.hoveredNode = null;
        this.hoveredOption = null;
        if (!this.expandAnims.isEmpty()) {
            long nowMs = System.currentTimeMillis();
            var animIter = this.expandAnims.iterator();
            while (animIter.hasNext()) {
                ExpandAnim anim = animIter.next();
                double t = Math.min(1.0, (nowMs - anim.startMs) / (double) EXPAND_ANIM_MS);
                anim.p = anim.from + (anim.to - anim.from) * (1.0 - Math.pow(1.0 - t, 3));
                if (t >= 1.0 && anim.to <= 0) {
                    animIter.remove();   // 收起完成：p 已归 0，叠加量随之归零
                }
            }
        }
        boolean overlayActive = false;
        for (TreeNode<T> node : this.flat) {
            double dx = 0;
            double dr = 0;
            for (ExpandAnim anim : this.expandAnims) {
                if (anim.p <= 0) {
                    continue;
                }
                if (anim.flank.contains(node)) {
                    dx += anim.deltaW * anim.p;
                }
                if (anim.descendants.contains(node)) {
                    dr += anim.deltaRows * anim.p;
                }
            }
            node.overlayDx = dx;
            node.overlayRow = dr;
            if (dx != 0 || dr != 0) {
                overlayActive = true;
            }
        }
        if (this.layoutAnimating) {
            boolean done = true;
            for (TreeNode<T> node : this.flat) {
                double tx = node.targetX + node.overlayDx;
                double dxv = tx - node.x;
                if (Math.abs(dxv) > 0.4) {
                    node.x += dxv * 0.3;
                    done = false;
                } else {
                    node.x = tx;
                }
                double tr = node.targetRow + node.overlayRow;
                double drv = tr - node.rowOffset;
                if (Math.abs(drv) > 0.02) {
                    node.rowOffset += drv * 0.3;
                    done = false;
                } else {
                    node.rowOffset = tr;
                }
            }
            this.layoutAnimating = !done;
        } else if (overlayActive) {
            for (TreeNode<T> node : this.flat) {
                node.x = node.targetX + node.overlayDx;
                node.rowOffset = node.targetRow + node.overlayRow;
            }
        }
        // 挂起的函数跳转起飞（两段式第二段）：布局动画落定后才飞——
        // 立刻飞会朝未落定的布局出发，落地偏移（2026-09-14 用户定稿）
        if (this.viewport.pendingFlyNodeId != null && !this.layoutAnimating) {
            this.viewport.launchPendingFly();
        }
    }

    /** 展开状态机：离开机器框的 500ms 宽限收起 + 位移场目标管理（展开/收起/换行过渡） */
    private void updateExpandGrace() {
        boolean onExpandedRow = this.expandedOptionNode != null && this.hoveredNode == this.expandedOptionNode;
        if (this.expandedOptionNode != null && !onExpandedRow) {
            long lostSince = this.expandLostSince;
            if (lostSince == 0) {
                this.expandLostSince = System.currentTimeMillis();
            } else if (System.currentTimeMillis() - lostSince > EXPAND_GRACE_MS) {
                this.expandedOptionNode = null;
                this.session.expandedOptionNodeId = null;
                this.expandLostSince = 0;
            }
        } else {
            this.expandLostSince = 0;
        }
        this.updateExpandTransitions();
    }

    /** 帧尾 tooltip 分派：分支导航展示期间让位（节点 tooltip 渲染在一切之上会盖住
     *  列表）→ 悬停节点 → 组块题条 → 清空 */
    private void routeTooltip() {
        if (this.branchNav.branchNavRect != null) {
            this.canvas.setTooltip(List.of());
        } else if (this.hoveredNode != null) {
            var tip = new ArrayList<>(this.presenter.tooltip(this.hoveredNode.data, this.hoveredOption));
            this.canvas.setTooltip(tip);
        } else if (this.hoveredGroup != null) {
            this.canvas.setTooltip(this.presenter.groupTooltip(this.hoveredGroup));
        } else {
            this.canvas.setTooltip(List.of());
        }
    }

}

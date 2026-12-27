package io.github.madoka520.ae2intelligence.client.ui.widget;

import io.github.madoka520.ae2intelligence.client.ui.DiamondSpan;
import io.github.madoka520.ae2intelligence.client.ui.PixelShapes;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIDrawContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static io.github.madoka520.ae2intelligence.client.ui.widget.TreeLayout.LEVEL_H;
import static io.github.madoka520.ae2intelligence.client.ui.widget.TreeLayout.NODE;

/**
 * 通用树组件（与业务无关）：族谱式布局 + 多分支展开，绘制在
 * {@link CanvasComponent} 画布上（视口状态/拖拽/缩放由画布持有）。
 * <p>
 * 节点的呈现（图标/文字/颜色/行内选项/提示）与事件语义全部经
 * {@link Presenter} / {@link Listener} 由业务注入——本类只认识
 * "深度序列 → 父子树 → 布局 → 绘制/命中/悬停/行内选项展开动画/双击窗口"。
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

    /** 双击判定窗口（毫秒）：同身份连点间隔小于此值视为双击 */
    public static final long DOUBLE_CLICK_MS = 400;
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
    private int[] branchNavRect;
    /** 分支导航排定的关闭时刻（0 = 未排定：悬停中或已关闭）；System.currentTimeMillis */
    private long branchNavCloseAt;
    /** 离开展开行的收起宽限（毫秒）：立即缩回太突兀，稍作停留再收 */
    private static final long EXPAND_GRACE_MS = 500;
    /** 跳转定义后的落地增辉时长（毫秒）：前 80% 恒亮 + 末 20% 淡出（2026-09-18
     *  用户定稿"持续 5 秒"——此前的短衰减版实锤"和没有一样根本看不出来"） */
    private static final long HIGHLIGHT_MS = 5000;
    /** 跳转平移动画时长（毫秒，ease-out cubic） */
    private static final long PAN_ANIM_MS = 300;
    /**
     * 函数跳转的后退栈条目（浏览器后退语义，上限 16）：跳转<b>前</b>的视口快照
     * {zoom, panX, panY} + 跳转<b>前</b>所在的定义框（null = 主树）。带框 id 是为
     * 后退后重锚返回按钮——二级跳转 A→B 后退一步，按钮要出现在一级框 A 上而非
     * 留在 B（2026-09-18 用户实锤）
     */
    private record JumpBackEntry(double zoom, int panX, int panY, @Nullable String fromBoxId) {
    }



    /** 待起飞的跳转（S-42 两段式，2026-09-14 用户定稿"等函数生成了再跳转"）：
     *  点击引用只做 揭示+重排+记后退栈，布局动画落定后由 draw 起飞+落地高亮 */
    @Nullable
    private String pendingFlyNodeId;
    @Nullable
    private TreeNode<T> jumpTargetNode;
    /** 右下角"返回"按钮的屏幕矩形（draw 时更新；栈空 = null 不画） */
    @Nullable
    private int[] backBtn;
    /** 右下角定位按钮的图标材质（MDI crosshairs-gps 烘焙，16×16，Apache-2.0） */
    private static final net.minecraft.resources.ResourceLocation LOCATE_ICON =
            new net.minecraft.resources.ResourceLocation(
                    "ae2intelligence", "textures/gui/locate.png");

    // ---------- 自绘 HUD/浮层配色（具名常量——魔法数字防漂移，2026-09-18 定稿） ----------
    /** HUD 按钮常态底色（深空灰蓝） */
    private static final int HUD_BG = 0xFF262B36;
    /** HUD 按钮悬停底色 */
    private static final int HUD_BG_HOVER = 0xFF3D4759;
    /** HUD 边框/导航面板边线常态色（蓝灰） */
    private static final int HUD_EDGE = 0xFF4A5568;
    /** HUD 边框悬停色（亮蓝灰） */
    private static final int HUD_EDGE_HOVER = 0xFF9FB6D9;
    /** HUD 次级文字色（缩放读数/迷你合成表箭头） */
    private static final int HUD_TEXT = 0xFFA8A8B8;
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
    /** 返回按钮常态/悬停底色（深空微透） */
    private static final int BACK_BG = 0xA00E141C;
    private static final int BACK_BG_HOVER = 0xD0121A24;
    /** 定义框 header 带的本色增辉 alpha（~31% 透明叠在框体上方） */
    private static final int HEADER_TINT_ALPHA = 0x50000000;

    private final CanvasComponent canvas;
    private final Presenter<T> presenter;
    private final Style style;
    @Nullable
    private Listener<T> listener;
    /** 构建时的原始种子（选项行展开/收起重布局用） */
    private final List<Seed<T>> seeds = new ArrayList<>();

    private final List<TreeNode<T>> roots = new ArrayList<>();
    private final List<TreeNode<T>> flat = new ArrayList<>();
    private int graphWidth = 60;
    /** 最深内容行（行单位，小数）；普通树 == 最大深度 + 1 */
    private double maxRow = 0;
    /** 当前可见节点里有菱形外框的（relayout 时判定）：间距下限改按菱形外接框算 */
    private boolean anyDiamond;

    /** 悬停中的节点本体（null = 未悬停在节点上） */
    @Nullable
    private TreeNode<T> hoveredNode;
    /** 悬停中的行内选项（null = 未悬停在选项图标上） */
    @Nullable
    private NodeOption hoveredOption;
    /** 展开中的机器框节点（跨帧保留：默认收起只显示选中/首个，悬浮展开全部；
     *  每帧无任何悬停时按宽限收起，见 draw 尾部）。展开几何由 {@link #expandAnims}
     *  位移场叠加，本字段只管"目标是谁"（悬停/宽限状态机） */
    @Nullable
    private TreeNode<T> expandedOptionNode;
    /** 机器框展开位移场（2026-09-18 定稿"只把边上的推开"）：布局只产<b>收起态</b>
     *  规范几何，展开不再是"重排"而是叠加一个由单一进度驱动的位移场——右翼邻居
     *  平移 ΔW·p、展开节点后代行偏移 +ΔRows·p、其余节点零位移；框体宽高与格位
     *  可见性用同一 p 插值，空间腾出多少框就长多少——过渡任意瞬间几何自洽：
     *  不压邻居、框底与子行永不倒挂（连线无闪烁）、左翼与上方纹丝不动。
     *  悬停换行时旧场回收 + 新场铺开同帧纯函数求和，一次平滑过渡 */
    private final java.util.ArrayList<ExpandAnim> expandAnims = new java.util.ArrayList<>();
    /** 展开位移过渡时长（毫秒，ease-out cubic） */
    private static final long EXPAND_ANIM_MS = 160;
    /** 布局推让动画进行中（x/行偏移向目标插值，见 draw 头部） */
    private boolean layoutAnimating;
    /** 机器框失去悬停的时刻（0 = 悬停中；宽限期内移回不收起） */
    private long expandLostSince;
    /** 落地高亮的定义框节点（截止时刻在 {@link Session#highlightUntil}） */
    @Nullable
    private TreeNode<T> highlightNode;
    /** 跳转/定位平移动画的目标/进度字段（ease-out cubic，见 draw 头部）：
     *  平移与缩放同时插值（定位按钮一路回 100%），panAnimZoom 记录最后应用的
     *  缩放值供外部改动（拖拽/滚轮）的取消检测 */
    private double panAnimZoom;
    private double panZoomFrom, panZoomTo;
    private long panAnimMs = PAN_ANIM_MS;
    private int panFromX, panFromY, panToX, panToY, panLastX, panLastY;
    private long panStartMs;
    private boolean panAnimating;

    /** 从当前视口平滑飞到目标视口（平移 + 缩放同时插值，ease-out cubic）；
     *  用户中途拖拽/缩放立即让位（见 draw 头部的取消检测） */
    private void animateViewportTo(double targetZoom, int targetPanX, int targetPanY, long durationMs) {
        this.panFromX = this.canvas.panX();
        this.panFromY = this.canvas.panY();
        this.panToX = targetPanX;
        this.panToY = targetPanY;
        this.panZoomFrom = this.canvas.zoom();
        this.panZoomTo = targetZoom;
        this.panLastX = this.panFromX;
        this.panLastY = this.panFromY;
        this.panAnimZoom = this.panZoomFrom;
        this.panAnimMs = durationMs;
        this.panStartMs = System.currentTimeMillis();
        this.panAnimating = true;
    }

    /** 双击检测：上次点击的节点身份与时间戳 */
    @Nullable
    private String lastClickId;
    private long lastClickTime;
    /** 挂起的单击动作（延迟到双击窗口结束再执行，双击时取消） */
    @Nullable
    private Runnable pendingClick;
    private long pendingClickDeadline;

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

    /** 跨重建存活的交互状态（屏幕持有一个 Session 逐实例转交；见四参构造器） */
    private final Session session;

    /**
     * 定义组（boxed 根）常显模式：开启时全部定义组直接参与布局/绘制/命中，
     * 不做"点击引用才揭示"的惰性过滤。默认关闭（树屏语义——定义组占画面，
     * 惰性揭示 2026-09-14 用户定稿）；管理总览开启（2026-09-20 用户定稿"管理
     * 样板用的界面，所有样板都该显示出来，函数定义组不该点击才出现"）。
     * 引用节点的左键跳转/落地增辉/后退栈在两种模式下照常工作
     */
    private boolean boxedAlwaysVisible = false;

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
    private boolean insideHoverBlock(double gx, double gy) {
        var rect = this.hoverBlock == null ? null : this.hoverBlock.get();
        return rect != null && gx >= rect.getX() && gx < rect.getX() + rect.getWidth()
                && gy >= rect.getY() && gy < rect.getY() + rect.getHeight();
    }

    /**
     * 新树数据：按种子重建节点与布局。<b>不在此时定位视口</b>——
     * 定位由业务经 {@link #requestCenterRoot()} 请求、推迟到首帧 draw 执行
     * （SPEC S-30：等渲染布局完成、画布拿到实际指派尺寸后再定位）。
     */
    /**
     * 新树数据。跨重建的交互状态（揭示/高亮/展开目标/后退栈）在共享
     * {@link Session} 里——按点击身份（nodeId）在新种子里重绑实例缓存：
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
                    this.expandAnims.add(new ExpandAnim(node, 1, 1));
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

    /** 最近一次节点/选项点击锚点（点击身份 + 全屏坐标）：用户动作触发的树重发
     *  经它锚定视口——选配方收拢分支后节点布局坐标大幅漂移，裸携带旧 pan 会把
     *  视口留在新布局的空白处（2026-09-18 用户实锤"视图不知道跑哪去了"） */
    public record ClickAnchor(String nodeId, int x, int y) {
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
    private void relayout(boolean animate) {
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
        this.anyDiamond = this.flat.stream().anyMatch(TreeGraph::isDiamond);
        this.graphWidth = layout.graphWidth;
        // 跳转落地目标重绑（relayout 重建全部节点实例，按 nodeId 找回）
        this.jumpTargetNode = null;
        if (this.session.jumpTargetNodeId != null) {
            for (TreeNode<T> node : this.flat) {
                if (node.boxed && this.session.jumpTargetNodeId.equals(this.presenter.nodeId(node.data))) {
                    this.jumpTargetNode = node;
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

    /** 树内容缩放后的像素宽（graphWidth × 横向屏幕间距，与 screenX 同口径） */
    private int contentWidth() {
        return (int) (this.graphWidth * this.pitchX());
    }

    /** 树内容缩放后的像素高：按屏幕级距公式计算，与 screenY 保持一致 */
    private int contentHeight() {
        return this.contentHeightAt(this.canvas.zoom());
    }

    /** 指定缩放下的内容屏幕高（{@link #contentHeight} 的显式缩放版，"收"的整树适配
     *  逐档试算用）：与 screenY 的屏幕级距保持一致（低倍率下比 graphHeight*zoom 更高）；
     *  maxRow 含最深行占用的整行（普通树 == 最大深度 + 1，与旧公式等价） */
    private int contentHeightAt(double zoom) {
        // 最深一行的底缘：矩形图沿用原式（4 + NODE + 6 个逻辑像素）；菱形图的外接框
        // 比逻辑行高大得多，按真实外框算（SPEC S-55）
        double below = this.anyDiamond
                ? Math.round(4 * zoom) + this.nodeOuterAt(zoom)
                : (4 + NODE + 6) * zoom;
        return (int) Math.round((this.maxRow - 1) * this.levelPitchAt(zoom) + below);
    }

    /** 待定位标记：置位后下一帧 draw（画布已完成布局）执行顶级节点居中 */
    private boolean pendingCenterRoot;

    /** 请求顶级节点居中（首载/换目标/收割级联期间，SPEC S-30）；实际定位在下一帧渲染后执行 */
    public void requestCenterRoot() {
        this.pendingCenterRoot = true;
    }

    /** 待施加的视口锚点：同样推迟到下一帧 draw——构造时画布尚未布局（screenX 需要
     *  真实 origin），与 pendingCenterRoot 同理 */
    @Nullable
    private ClickAnchor pendingAnchor;
    /** 待居中节点 id（选分支=当前分支 / 拉黑致分支消失=上级，2026-12-13）——见
     *  {@link #requestCenterNode} 与 applyViewportUpdates 的居中结算 */
    private String pendingCenterNode;

    /**
     * 请求视口锚定（用户动作触发的树重发）：下一帧 draw 把节点中心对齐到目标屏幕
     * 位置（平移补偿布局漂移——选配方收拢分支后节点坐标大幅移动，裸携带旧 pan
     * 会指向空白）。返回节点是否在树中（不在 = 不挂起，调用方保底用携带 pan）
     */
    public boolean requestAnchorViewport(String nodeId, int x, int y) {
        for (TreeNode<T> node : this.flat) {
            if (nodeId.equals(this.presenter.nodeId(node.data))) {
                this.pendingAnchor = new ClickAnchor(nodeId, x, y);
                return true;
            }
        }
        return false;
    }

    /**
     * 请求节点<b>居中</b>于视口（2026-12-13：选中分支=当前分支、拉黑机器致分支
     * 消失=上级节点——与 {@link #requestAnchorViewport} 的"拉回点击位"并存，
     * 目标恒为画布视口中心，坐标在 draw 施放时按实际布局计算）。返回节点是否
     * 在树中（不在 = 不挂起，调用方保底用携带 pan）
     */
    public boolean requestCenterNode(String nodeId) {
        for (TreeNode<T> node : this.flat) {
            if (nodeId.equals(this.presenter.nodeId(node.data))) {
                this.pendingCenterNode = nodeId;
                return true;
            }
        }
        return false;
    }

    /** 顶级节点（首个根）居中于视口，缩放复位 100%（首载/换目标，SPEC S-30：
     *  视线锚点是根，不是整树包围盒——包围盒居中会把深树的根顶到画面上部） */
    private void centerRoot() {
        int[] target = this.rootCenterTarget();
        if (target != null) {
            this.canvas.setViewport(1.0, target[0], target[1]);
        }
    }

    /** 顶级节点居中 + 100% 的目标视口 [panX, panY]（pan 的横向单位 = 100% 下的横向屏幕
     *  间距——矩形图该间距 = 1，即逻辑坐标；菱形图按外接框撑开后 ≠ 1）；
     *  无根/画布未布局返回 null。定位按钮与首载居中共用同一目标算法 */
    @Nullable
    private int[] rootCenterTarget() {
        if (this.roots.isEmpty()) {
            return null;
        }
        TreeNode<T> root = this.roots.get(0);
        double cx = root.x * this.pitchXAt(1.0) + TreeLayout.nodeContentWidth(root, this.style.optionWrap()) / 2.0;
        // 根在层级 0：内容坐标 y = 0*LEVEL_H + 4（TreeLayout.place），框中心 = 4 + NODE/2
        double cy = 4 + TreeLayout.NODE / 2.0;
        // 画布实际指派尺寸优先（draw 时布局已完成；尺寸异常时回退构造尺寸）
        int w = this.canvas.width() > 0 ? this.canvas.width() : this.canvas.viewWidth();
        int h = this.canvas.height() > 0 ? this.canvas.height() : this.canvas.viewHeight();
        return new int[]{(int) Math.round(w / 2.0 - cx), (int) Math.round(h / 2.0 - cy)};
    }

    /**
     * 纵向适配：缩放至整棵树高度恰好放进视口（上限 100%、下限 50%），内容居中。
     * "收"按钮的重置专用——深树的底层收起发生在视野外，不缩放到全貌的话
     * 每次点击的变化根本看不见（"点了没反应"的真正原因）
     */
    public void fitVertically() {
        this.pendingCenterRoot = false;   // 整树适配与顶级居中互斥：fit 即最终视口
        double logicalHeight = this.maxRow * LEVEL_H + NODE + 10;
        double zoom = Math.max(0.5, Math.min(1.0, this.canvas.viewHeight() / Math.max(1, logicalHeight)));
        // 菱形节点：行距下限随外接框放大，按逻辑行高估出来的缩放放不下整棵树——逐档
        // 下调（1/16 档 = 图标 1px）直到内容屏幕高放进视口，下限仍 50%（SPEC S-55）
        while (this.anyDiamond && zoom > 0.5 && this.contentHeightAt(zoom) > this.canvas.viewHeight()) {
            zoom = Math.max(0.5, zoom - 1.0 / 16);
        }
        this.canvas.setViewport(zoom, 0, 0);
        this.canvas.centerContent(this.contentWidth(), this.contentHeight());
    }

    /** 节点方框左上角的屏幕 X：布局坐标 × 横向屏幕间距 + 平移 + 画布原点。
     *  横向不直接用 zoom——低倍率下帧相对变大（frameSize 反向补偿），列带
     *  （LEAF_W=24 逻辑）×zoom 会装不下长大的帧，间距下限兜住相邻帧不重叠
     *  （与纵向 levelPitchScreen 的下限思想对称）。菱形节点的外接框以同一中心
     *  向外扩，左上角回退 diamondInset */
    private int screenX(TreeNode<T> node) {
        return this.canvas.originX() + (int) Math.round(node.x * this.pitchX()) + this.canvas.panX()
                - this.diamondInset(node);
    }

    /** 横向屏幕间距：max(zoom, (外框+间隙)/LEAF_W) —— 帧在低倍率下长大/钳制时
     *  横向跟着展开，并保证相邻帧之间恒有间隙（曾只有帧宽下限 → 贴在一起） */
    private double pitchX() {
        return this.pitchXAt(this.canvas.zoom());
    }

    /** 指定缩放下的横向屏幕间距（根节点居中按 100% 换算时用）：相邻<b>外框</b>的间隙
     *  下限 = 矩形 2px / 菱形 4px（顶点对顶点，尖角之间看着本来就稀） */
    private double pitchXAt(double zoom) {
        int outer = this.nodeOuterAt(zoom);
        return Math.max(zoom, (outer + (this.anyDiamond ? 4 : 2)) / (double) TreeLayout.LEAF_W);
    }

    /** 节点方框左上角的屏幕 Y：行偏移 × 屏幕级距（不直接缩放布局 Y，见方法体内说明）。
     *  行偏移对普通树就是深度；机器框多行占高让子树行位下移（小数行） */
    private int screenY(TreeNode<T> node) {
        // 低倍率下 26*zoom 会把层间空隙压到 2~3px，竖向连线细得像断裂；
        // 改为屏幕级距展开：保证父框底与子框顶之间至少留出画连线的空隙
        return this.canvas.originY() + (int) Math.round(node.rowOffset * this.levelPitchScreen() + 4 * this.canvas.zoom())
                + this.canvas.panY() - this.diamondInset(node);
    }

    /** 屏幕上的层级间距：常规随缩放，但不小于 方框+12px（连线至少有 ~5px 竖向长度） */
    private int levelPitchScreen() {
        return this.levelPitchAt(this.canvas.zoom());
    }

    /** 指定缩放下的层级间距（"收"的整树适配按它试算内容高）：下限 = 外框 + 11px */
    private int levelPitchAt(double zoom) {
        return (int) Math.max(LEVEL_H * zoom, this.nodeOuterAt(zoom) + 11.0);
    }

    /** 节点方框外沿的屏幕尺寸：统一 = 图标整像素尺寸 + 3（图标整数居中，两侧各 1px
     *  余量——方块 3D 模型的 GUI 渲染可超出自身四边形 1~2px；材料自绘经 iconPad
     *  同样整数居中，所有类型节点外框同尺寸，NEVER 再分紧/宽两档——曾致流体节点
     *  比物品"小一圈"，用户实锤） */
    private int frameSize() {
        return this.iconPx() + 3;
    }

    /** 节点<b>外框</b>边长（含 1px 描边）在指定缩放下的值：矩形 = 图标 + 4（内容框
     *  自己）；图里有菱形节点时按菱形外接框 2r 算——间距下限要让最大的那种节点也放得下
     *  （SPEC S-55） */
    private int nodeOuterAt(double zoom) {
        int icon = this.iconPxAt(zoom);
        return this.anyDiamond ? 2 * DiamondSpan.radius(icon) : icon + 4;
    }

    /** 节点是否画成菱形外框：Presenter 标记 + 方形内容（机器行/文字回退恒矩形） */
    private static <T2> boolean isDiamond(TreeNode<T2> node) {
        return node.diamond && node.options.isEmpty() && contentOf(node) != Content.TEXT;
    }

    /** 菱形节点的外接框（含描边 2r）比内容框（含描边 iconPx+4）每边宽出的量 ≈ 图标
     *  边长的一半（差 iconPx，偶数边长两侧各半；奇数边长差 iconPx+1，右下多出的那
     *  1px 来自图标相对角点中心的半像素偏移）；矩形节点 = 0 */
    private int diamondInset(TreeNode<T> node) {
        return isDiamond(node) ? this.iconPx() / 2 : 0;
    }

    /** 方形节点（非机器行、非文字回退）的方框尺寸：矩形 = frameSize；菱形 = 外接框
     *  （含描边 2r——与矩形同口径记"不含最右/最下那圈描边"的 2r−1，描边画在 sx-1 与
     *  sx+bw-1 上，命中/连线/定义框包围盒都按外接框走） */
    private int squareBox(TreeNode<T> node) {
        return isDiamond(node) ? 2 * DiamondSpan.radius(this.iconPx()) - 1 : this.frameSize();
    }

    /** 方框外沿的屏幕宽度：常规节点 = 方形尺寸；机器框 = 收起宽与展开网格宽按
     *  {@link #expandProgressOf} 插值（与位移场同一进度——空间腾多少框长多少，
     *  过渡任意瞬间不压邻居）；文字回退节点 = 内容缩放宽（不小于方形尺寸）。
     *  机器框内容按 iconZoom（带下限）缩放——图标网格用同一缩放，框用原始 zoom 会在
     *  低于下限时继续变小、图标停住 → 图标溢出框（用户实锤：缩放过程中机器溢出） */
    private int boxWidth(TreeNode<T> node) {
        if (!node.options.isEmpty()) {
            double p = this.expandProgressOf(node);
            double z = this.iconZoom();
            if (p >= 1) {
                return Math.max(this.frameSize(), (int) Math.round(
                        TreeLayout.expandedOptionWidth(node.options.size(), this.style.optionWrap()) * z));
            }
            if (p > 0) {
                double w = TreeLayout.NODE + (TreeLayout.expandedOptionWidth(
                        node.options.size(), this.style.optionWrap()) - TreeLayout.NODE) * p;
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
                TreeLayout.nodeContentWidth(node, this.style.optionWrap()) * this.canvas.zoom()));
    }

    /** 方框外沿的屏幕高度：机器框按 {@link #expandProgressOf} 在一行高与折行高之间
     *  插值——后代行偏移用同一进度下移（ΔRows·p），框底与子行 NEVER 倒挂
     *  （连线倒挂守卫永不触发 = 无闪烁）；其余 = 方形尺寸 */
    private int boxHeight(TreeNode<T> node) {
        if (node.options.isEmpty()) {
            return this.squareBox(node);
        }
        double p = this.expandProgressOf(node);
        if (p <= 0) {
            return this.frameSize();
        }
        int collapsed = this.frameSize();
        int lines = (node.options.size() + this.style.optionWrap() - 1) / this.style.optionWrap();
        int expanded = Math.max(this.frameSize(), (int) Math.round(
                (lines * (NODE + 2) - 2 + 2 * TreeLayout.OPTION_INSET) * this.iconZoom()) + 2);
        if (p >= 1) {
            return expanded;
        }
        return (int) Math.round(collapsed + (expanded - collapsed) * p);
    }

    /** 方框命中判断（含 1px 描边余量；点击命中与悬停高亮共用同一几何） */
    private static boolean inFrame(double gx, double gy, int sx, int sy, int bw, int size) {
        return gx >= sx - 1 && gx < sx + bw && gy >= sy - 1 && gy < sy + size;
    }

    /** 节点命中（点击与悬停共用，SPEC S-55）：矩形节点 = 方框外沿；菱形节点 = 外接框里
     *  居中的<b>内容框</b>（图标那一圈矩形——与画矩形框时完全相同的区域）。菱形的四个
     *  尖角只是装饰、不参与命中：NEVER 改用外接框，四个空角会把空白处的拖拽变成节点
     *  手势（误触截断/选分支） */
    private boolean inNodeFrame(TreeNode<T> node, double gx, double gy) {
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

    /** 视口内坐标命中测试：遍历全部节点方框（几何与绘制完全一致，含 1px 描边余量） */
    @Nullable
    private TreeNode<T> hitNode(double gx, double gy) {
        for (TreeNode<T> node : this.flat) {
            // 命中区域 = 方框外沿（与绘制完全一致；机器框随折行加宽加高；菱形按内容框）
            if (this.inNodeFrame(node, gx, gy)) {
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
            if (this.slotVisible(node, i) && this.optionIconRect(node, i).contains(gx, gy)) {
                return new OptionHit<>(node, node.options.get(i));
            }
        }
        return null;
    }

    /** 选项行里一个图标的屏幕矩形（绘制与命中共用同一几何：pitch = 图标 16px + 2px 间距） */
    private record IconRect(int x, int y, int size) {

        /** 点是否落在图标矩形内（命中范围含 1px 描边余量，与方框命中一致） */
        boolean contains(double gx, double gy) {
            return gx >= this.x - 1 && gx < this.x + this.size && gy >= this.y - 1 && gy < this.y + this.size;
        }
    }

    /** 机器框里第 index 个图标的屏幕矩形（绘制与命中共用同一几何）：
     *  收起态 = 单图标在方框内居中（与物品节点同观感）；展开态 = 每 optionWrap 个一行
     *  折行网格——格位恒按最终网格几何，过渡期未"长出"的格位由 {@link #slotVisible} 过滤 */
    private IconRect optionIconRect(TreeNode<T> node, int index) {
        int iw = Math.max(1, (int) Math.round(NODE * this.iconZoom()));
        int sx = this.screenX(node);
        int sy = this.screenY(node);
        if (this.expandProgressOf(node) <= 0) {
            // 收起态单图标居中：floor 保持整数原点（宽松帧内两侧各 1px 余量）
            return new IconRect(sx + Math.max(0, (this.boxWidth(node) - iw - 1) / 2),
                    sy + Math.max(0, (this.boxHeight(node) - iw - 1) / 2), iw);
        }
        int pitch = Math.max(1, (int) Math.round((NODE + 2) * this.iconZoom()));
        int pad = Math.max(1, (int) Math.round(TreeLayout.OPTION_INSET * this.iconZoom()));
        int line = index / this.style.optionWrap();
        int col = index % this.style.optionWrap();
        return new IconRect((int) Math.round(sx + pad + col * pitch), sy + pad + line * pitch, iw);
    }

    /**
     * 一次机器框展开/收起的位移场：目标节点 + 进度 + 位移常量 + 作用集合
     * （右翼/后代，按启动时的可见拓扑快照）。位置施加在 draw 头部：
     * {@code 节点位置 = 规范布局 + Σ(位移×进度)}——纯函数求和，悬停换行时
     * 旧场（回收）与新场（铺开）同帧叠加，一次平滑过渡、无需先收再开。
     */
    private final class ExpandAnim {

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

        ExpandAnim(TreeNode<T> node, double from, double to) {
            this.nodeId = TreeGraph.this.presenter.nodeId(node.data);
            this.node = node;
            this.deltaW = TreeLayout.expandedOptionWidth(node.options.size(), TreeGraph.this.style.optionWrap())
                    - TreeLayout.NODE;
            this.deltaRows = TreeLayout.expandedOptionRows(node.options.size(), TreeGraph.this.style.optionWrap()) - 1;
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
            for (TreeNode<T> root : TreeGraph.this.roots) {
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
    private double expandProgressOf(TreeNode<T> node) {
        ExpandAnim anim = this.animOf(node);
        return anim == null ? 0 : Math.max(0, Math.min(1, anim.p));
    }

    /** 展开过渡中格位是否已"长出"：图标矩形整体落在当前框体内才可见/可点
     *  （绘制与命中共用——框长到哪格位出到哪，不会点到看不见的机器） */
    private boolean slotVisible(TreeNode<T> node, int index) {
        IconRect icon = this.optionIconRect(node, index);
        return icon.x() + icon.size() <= this.screenX(node) + this.boxWidth(node)
                && icon.y() + icon.size() <= this.screenY(node) + this.boxHeight(node);
    }

    /** 位移场目标管理（draw 尾部调用）：当前悬停目标过渡到 1，其余在场场回落到 0 */
    private void updateExpandTransitions() {
        long now = System.currentTimeMillis();
        ExpandAnim target = null;
        if (this.expandedOptionNode != null) {
            target = this.animOf(this.expandedOptionNode);
            if (target == null) {
                target = new ExpandAnim(this.expandedOptionNode, 0, 1);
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
        if (button == 0 && this.branchNavRect != null && this.branchNavNode != null) {
            int[] r = this.branchNavRect;
            if (gx >= r[0] && gx < r[0] + r[2] && gy >= r[1] && gy < r[1] + r[3]) {
                int idx = (int) ((gy - r[1] - 2 + this.branchNavScroll) / BRANCH_NAV_ITEM_H);
                var children = this.branchNavNode.children;
                if (idx >= 0 && idx < children.size()) {
                    var target = children.get(idx);
                    this.flyToSubtree(target);
                    this.branchNavNode = null;
                    this.branchNavRect = null;
                    this.branchNavCloseAt = 0;
                }
                return true;   // 面板内任意点击都消费（含空白与滚动条），不穿透
            }
        }
        // 右下角"定位"按钮：平滑飞回（顶级节点居中 + 缩放回 100%，平移缩放同时插值）
        if (button == 0 && this.locateBtn != null) {
            int[] r = this.locateBtn;
            if (gx >= r[0] && gx < r[0] + r[2] && gy >= r[1] && gy < r[1] + r[3]) {
                int[] target = this.rootCenterTarget();
                if (target != null) {
                    this.animateViewportTo(1.0, target[0], target[1], 450);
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
        this.onNodeClicked(node, button);
        return true;
    }

    /** 命中节点后的手势路由（调用前已确认落在视口内且未命中选项） */
    private void onNodeClicked(TreeNode<T> node, int button) {
        long now = System.currentTimeMillis();
        // 双击：同身份 + 窗口内（与历史实现一致，不限定按键；命中即取消挂起的单击）
        if (this.tryDoubleClick(node, now)) {
            return;
        }
        this.lastClickId = this.presenter.nodeId(node.data);
        this.lastClickTime = now;
        switch (button) {
            case 1 -> {   // 右键
                if (this.listener != null) {
                    this.listener.onNodeRightClick(node.data);
                }
            }
            case 2 -> {   // 中键
                if (this.listener != null) {
                    this.listener.onNodeMiddleClick(node.data, null);
                }
            }
            case 0 -> {   // 左键
                boolean shift = Screen.hasShiftDown();
                if (this.listener == null) {
                    return;
                }
                // 有双击资格且未修饰的左键 → 挂起到窗口结束（双击发生时被取消）；
                // 修饰左键（shift）立即送达，不参与挂起
                if (!shift && this.presenter.doubleClickCapable(node.data)) {
                    this.deferClick(now, () -> this.listener.onNodeLeftClick(node.data, null, false));
                } else {
                    this.listener.onNodeLeftClick(node.data, null, shift);
                }
            }
            default -> { }
        }
    }

    /** 双击判定：双击资格 + 同身份 + 窗口内；命中则取消挂起单击并回调 */
    private boolean tryDoubleClick(TreeNode<T> node, long now) {
        String id = this.presenter.nodeId(node.data);
        if (this.listener == null
                || !this.presenter.doubleClickCapable(node.data)
                || id == null || !id.equals(this.lastClickId)
                || now - this.lastClickTime >= DOUBLE_CLICK_MS) {
            return false;
        }
        this.pendingClick = null;
        this.lastClickId = null;
        this.listener.onNodeDoubleClick(node.data);
        return true;
    }

    /** 把单击动作推迟到双击窗口结束后执行（双击发生时会被取消） */
    private void deferClick(long now, Runnable action) {
        this.pendingClick = action;
        this.pendingClickDeadline = now + DOUBLE_CLICK_MS;
    }

    /** 双击窗口结束 → 执行挂起的单击动作（双击时已被取消；每帧 draw 调用） */
    private void flushPendingClick() {
        if (this.pendingClick != null && System.currentTimeMillis() >= this.pendingClickDeadline) {
            Runnable action = this.pendingClick;
            this.pendingClick = null;
            action.run();
        }
    }

    // ---------- 绘制 ----------

    /**
     * 每帧绘制入口（编排器）：视口结算 → 位置合成 → 定义框/组块/节点 → 落地高亮 →
     * 展开状态机 → HUD/分支导航 → tooltip 分派。各阶段拆为独立方法（2026-09-18
     * 用户指出 draw 过长后拆分——顺序即副作用顺序，勿调换）。
     */
    @Override
    public void draw(OwoUIDrawContext context, CanvasComponent canvas, int mouseX, int mouseY) {
        this.applyViewportUpdates();
        this.applyFramePositions();
        this.drawFunctionLayer(context, mouseX, mouseY);
        this.hoveredGroup = null;
        this.drawGroupBoxes(context, mouseX, mouseY);
        for (TreeNode<T> root : this.roots) {
            this.drawNode(context, root, mouseX, mouseY);
        }
        this.drawHighlight(context);
        this.updateExpandGrace();
        this.drawHud(context, mouseX, mouseY);
        this.drawBranchNav(context, mouseX, mouseY);
        this.routeTooltip();
    }

    /** 帧首视口结算：待定位/待锚定 → 挂起单击 → 跳转/定位飞行动画（外部动视口即中止） */
    private void applyViewportUpdates() {
        // 顶级节点居中的定位点：渲染布局已完成（画布拿到实际尺寸），SPEC S-30
        if (this.pendingCenterRoot) {
            this.pendingCenterRoot = false;
            this.centerRoot();
        }
        // 视口锚定（用户动作重发后）：被操作节点中心对齐回点击时的屏幕位置
        if (this.pendingAnchor != null) {
            ClickAnchor anchor = this.pendingAnchor;
            this.pendingAnchor = null;
            for (TreeNode<T> node : this.flat) {
                if (anchor.nodeId().equals(this.presenter.nodeId(node.data))) {
                    int cx = this.screenX(node) + this.boxWidth(node) / 2;
                    int cy = this.screenY(node) + this.boxHeight(node) / 2;
                    this.canvas.setViewport(this.canvas.zoom(),
                            this.canvas.panX() + (anchor.x() - cx),
                            this.canvas.panY() + (anchor.y() - cy));
                    break;
                }
            }
        }
        // 节点居中（选分支=当前分支 / 拉黑致分支消失=上级节点，2026-12-13）：
        // 目标屏幕位置是画布视口中心（此时组件已布局，x/y/width/height 就绪）
        if (this.pendingCenterNode != null) {
            String wanted = this.pendingCenterNode;
            this.pendingCenterNode = null;
            for (TreeNode<T> node : this.flat) {
                if (wanted.equals(this.presenter.nodeId(node.data))) {
                    int cx = this.screenX(node) + this.boxWidth(node) / 2;
                    int cy = this.screenY(node) + this.boxHeight(node) / 2;
                    int vx = this.canvas.originX() + this.canvas.width() / 2;
                    int vy = this.canvas.originY() + this.canvas.height() / 2;
                    this.canvas.setViewport(this.canvas.zoom(),
                            this.canvas.panX() + (vx - cx),
                            this.canvas.panY() + (vy - cy));
                    break;
                }
            }
        }
        this.flushPendingClick();
        // 跳转/定位飞行动画：平移与缩放同时 ease-out 插值；
        // 发现外部改了视口（拖拽/滚轮）立即中止，用户主导
        if (this.panAnimating) {
            if (this.canvas.panX() != this.panLastX || this.canvas.panY() != this.panLastY
                    || this.canvas.zoom() != this.panAnimZoom) {
                this.panAnimating = false;
            } else {
                double t = Math.min(1.0, (System.currentTimeMillis() - this.panStartMs) / (double) this.panAnimMs);
                double eased = 1.0 - Math.pow(1.0 - t, 3);
                int px = (int) Math.round(this.panFromX + (this.panToX - this.panFromX) * eased);
                int py = (int) Math.round(this.panFromY + (this.panToY - this.panFromY) * eased);
                double z = this.panZoomFrom + (this.panZoomTo - this.panZoomFrom) * eased;
                this.canvas.setViewport(z, px, py);
                this.panLastX = px;
                this.panLastY = py;
                this.panAnimZoom = z;
                if (t >= 1.0) {
                    this.panAnimating = false;
                }
            }
        }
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
        if (this.pendingFlyNodeId != null && !this.layoutAnimating) {
            this.launchPendingFly();
        }
    }

    /**
     * 定义框层（先于全部节点/连线，后画的盖其上；嵌套定义按 DFS 序外框先画）：
     * 视口剔除 + 框体绘制 + 跳转落地框 header 右端的返回按钮（更新 this.backBtn）
     */
    private void drawFunctionLayer(OwoUIDrawContext context, int mouseX, int mouseY) {
        this.backBtn = null;
        int fvx = this.canvas.x(), fvy = this.canvas.y();
        int fvr = fvx + this.canvas.width(), fvb = fvy + this.canvas.height();
        for (TreeNode<T> node : this.flat) {
            if (node.boxed) {
                // 定义框剔除：包围盒与视口不相交则整框不画（返回按钮锚也一样跳过——
                // 屏外的框本来不可见）
                int[] fb = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
                this.subtreeBounds(node, fb);
                if (fb[0] > fvr || fb[2] < fvx || fb[1] > fvb || fb[3] < fvy) {
                    continue;
                }
                this.drawFunctionBox(context, node);
                if (node == this.jumpTargetNode && !this.session.jumpBack.isEmpty()) {
                    this.drawBackButton(context, node, mouseX, mouseY);
                }
            }
        }
    }

    /** 返回按钮 = 10px 小角标，住定义框 header 带右端（2026-09-18 用户定稿
     *  "函数块里要有 header 块，返回按钮放在里面"）：深空底 + 1px 描边
     *  （常态暗青/悬停亮青）+ ← 人字箭头；更新 this.backBtn 命中矩形 */
    private void drawBackButton(OwoUIDrawContext context, TreeNode<T> node, int mouseX, int mouseY) {
        int[] box = this.functionBoxScreenBounds(node);
        int bx = box[2] - 2 - 10;
        int by = box[1] + (this.functionHeaderH() - 10) / 2;
        boolean hov = mouseX >= bx && mouseX < bx + 10 && mouseY >= by && mouseY < by + 10;
        this.backBtn = new int[]{bx, by, 10, 10};
        int accent = hov ? this.style.selectedTint() : this.style.line();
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
    private void drawHighlight(OwoUIDrawContext context) {
        if (this.highlightNode != null) {
            long now = System.currentTimeMillis();
            if (now >= this.session.highlightUntil) {
                this.highlightNode = null;
            } else {
                this.drawHighlightFlash(context, this.highlightNode, now);
            }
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

    /** 右下角 HUD：定位按钮（顶级节点居中 + 缩放回 100%，图标=脚本生成的像素画
     *  14×14 圆环+四向刻度+中心点——字体烘焙在 16~20px 观感不稳，自绘一步到位）+
     *  缩放百分比读数；更新 this.locateBtn 命中矩形 */
    private void drawHud(OwoUIDrawContext context, int mouseX, int mouseY) {
        var font = Minecraft.getInstance().font;
        int hh = 16;
        int bw = 16;
        int btnX = this.canvas.originX() + this.canvas.width() - 6 - bw;
        int btnY = this.canvas.originY() + this.canvas.height() - 6 - hh;
        boolean btnHover = mouseX >= btnX && mouseX < btnX + bw && mouseY >= btnY && mouseY < btnY + hh;
        this.locateBtn = new int[]{btnX, btnY, bw, hh};
        context.fill(btnX, btnY, btnX + bw - 1, btnY + hh - 1, btnHover ? HUD_BG_HOVER : HUD_BG);
        context.fill(btnX - 1, btnY - 1, btnX + bw, btnY, btnHover ? HUD_EDGE_HOVER : HUD_EDGE);
        context.fill(btnX - 1, btnY + hh - 1, btnX + bw, btnY + hh, btnHover ? HUD_EDGE_HOVER : HUD_EDGE);
        context.fill(btnX - 1, btnY, btnX, btnY + hh - 1, btnHover ? HUD_EDGE_HOVER : HUD_EDGE);
        context.fill(btnX + bw - 1, btnY, btnX + bw, btnY + hh - 1, btnHover ? HUD_EDGE_HOVER : HUD_EDGE);
        context.blit(LOCATE_ICON, btnX + 1, btnY + 1, 14, 14, 0, 0, 14, 14, 14, 14);
        String zoomText = Math.round(this.canvas.zoom() * 100) + "%";
        float hs = 0.75f;
        float zw = font.width(zoomText) * hs;
        context.drawText(Component.literal(zoomText), btnX - 8 - zw, btnY + (hh - 8 * hs) / 2.0f, hs, HUD_TEXT);
    }

    /** 帧尾 tooltip 分派：分支导航展示期间让位（节点 tooltip 渲染在一切之上会盖住
     *  列表）→ 悬停节点 → 组块题条 → 清空 */
    private void routeTooltip() {
        if (this.branchNavRect != null) {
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

    /** 右下角"定位"按钮的屏幕矩形（draw 时更新；null = 本帧未画） */
    @Nullable
    private int[] locateBtn;

    /** 节点内容形态：选项行 / 自绘节点 / 文字回退（图标缺失）/ 物品图标 */
    private enum Content {
        OPTIONS, CUSTOM, TEXT, ITEM
    }

    /** 判定节点的内容形态（选项行优先，其次自绘标记，图标缺失才回退文字） */
    private static <T> Content contentOf(TreeNode<T> node) {
        if (!node.options.isEmpty()) {
            return Content.OPTIONS;
        }
        if (node.customPaint) {
            return Content.CUSTOM;
        }
        // 图标缺失（模组未装）才回退文字
        return !node.text.isEmpty() && node.icon.isEmpty() ? Content.TEXT : Content.ITEM;
    }

    /**
     * 画一个节点（绘制顺序有意为之，后画的盖住先画的）：
     * 子树连线（转角被上层方框盖住更干净）→ 状态色框（半透明底 + 描边，矩形或菱形）→
     * 多配方取景刻线 → 内容（选项行/自绘/文字/物品）→ 右下角数量角标 →
     * 悬停高亮并记录悬停目标。
     */
    private void drawNode(OwoUIDrawContext context, TreeNode<T> node, int mouseX, int mouseY) {
        int size = this.boxHeight(node);      // 方框外沿高度（机器框随折行加高）
        int bw = this.boxWidth(node);         // 方框外沿宽度（机器框/文字回退节点随内容加宽）
        int sx = this.screenX(node);          // 方框左上
        int sy = this.screenY(node);
        // 菱形节点（SPEC S-55）：sx/sy/bw/size 是外接框（含描边 2r×2r），中心像素角点在
        // 外接框正中；内容框 = 外接框每边缩进 diamondInset 后居中的那圈矩形
        boolean diamond = isDiamond(node);
        int r = (bw + 1) / 2;
        int cx = sx - 1 + r;
        int cy = sy - 1 + r;
        int inset = this.diamondInset(node);

        // 视口剔除（懒渲染，2026-09-14 用户定稿"屏幕外面的先不渲染"）：屏幕外的节点
        // 不画本体（物品 3D 渲染是最大开销）、不参与悬停；子树恒在本节点<b>下方</b>——
        // 底部出界可整枝剪掉递归，上/左/右出界仍递归（子节点可能进屏）
        int vx = this.canvas.x(), vy = this.canvas.y();
        int vr = vx + this.canvas.width(), vb = vy + this.canvas.height();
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
        int statusFill = (status & 0x00FFFFFF) | this.style.statusAlpha();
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
                this.drawDiamondTicks(context, cx, cy, r, this.style.bookmark());
            } else {
                this.drawCornerTicks(context, sx, sy, bw, size, this.style.bookmark());
            }
        }

        // 内容分发：选项行 / 自绘节点 / 文字回退 / 物品图标
        //（材料自绘传量化缩放 iconScale——整像素尺寸交给查看器渲染器，减少半像素边）。
        // 菱形节点按内容框定位（sx+inset, sy+inset, frameSize）——与矩形节点同一个
        // 原点公式，材料自绘的兜底色块不会按外接框画成大方块
        switch (contentOf(node)) {
            case OPTIONS -> this.drawOptionsRow(context, node, sx, sy, mouseX, mouseY);
            case CUSTOM -> this.presenter.paint(context, node.data, sx + inset, sy + inset,
                    this.frameSize(), this.iconScale());
            case TEXT -> this.drawText(context, node, sx, sy, bw, size);
            case ITEM -> this.drawItem(context, node, sx + inset, sy + inset);
        }

        // 右下角数量角标（<=1 由渲染器自跳过）。菱形的右下角是斜边：角标贴斜边外侧
        // （文本块左上角距描边 1px、向右下延伸），字号仍按内容框算
        var font = Minecraft.getInstance().font;
        if (diamond) {
            StackSizeRenderer.renderAt(context, font, cx + r / 2 + 1, cy + r - r / 2,
                    this.frameSize() + 1, node.badge, this.style.text());
        } else {
            StackSizeRenderer.renderAtFrame(context, font, sx - 1, sy - 1, bw + 1, size + 1, node.badge,
                    this.style.text());
        }

        if (this.inNodeFrame(node, mouseX, mouseY) && !this.insideBranchNav(mouseX, mouseY)
                && !this.insideHoverBlock(mouseX, mouseY)) {
            if (diamond) {
                // 悬停高亮贴着菱形走：画矩形环会露出那圈看不见的命中矩形
                PixelShapes.fillDiamond(context, cx, cy, r, this.style.hoverTint());
                PixelShapes.diamond(context, cx, cy, r, this.style.hoverTint());
            } else {
                context.fill(sx - 2, sy - 2, sx + bw + 1, sy + size + 1, this.style.hoverTint);
            }
            this.hoveredNode = node;
            // 只有多于一台机器才展开：单机器无选择余地（唯一机器默认选中），
            // 展开只会让边框几何跳一下（收起单格 ≠ 一格网格的带内边距尺寸）
            if (node.options.size() > 1) {
                this.expandedOptionNode = node;
                this.session.expandedOptionNodeId = this.presenter.nodeId(node.data);
            }
        }
    }

    /** 定义框顶部 header 带高度（屏幕像素）：住"::定义"标签 + 返回按钮；空间取自
     *  组件间隙行（COMPONENT_GAP_ROWS=1 行 ≥26px），框内节点不为其让位。
     *  2026-09-18 用户定稿"函数块里要有 header 块，返回按钮放在里面" */
    private int functionHeaderH() {
        return Math.max(12, (int) Math.round(10 * this.canvas.zoom()));
    }

    /**
     * 定义框的屏幕外沿矩形 {x0, y0, x1, y1}：子树包围盒外扩 pad + 顶部 header 带
     * （{@link #functionHeaderH}）。绘制（drawFunctionBox）/返回按钮锚定/落地高亮
     * 三方共用——曾三处各算各的几何致高亮框与实际框错位（2026-09-18 用户实锤），
     * 几何收敛单一权威
     */
    private int[] functionBoxScreenBounds(TreeNode<T> node) {
        int[] bounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        this.subtreeBounds(node, bounds);
        // 绘制 pad 随缩放换算成屏幕像素（布局预留是逻辑像素，缩小时跟着缩；
        // 布局侧 BOX_RESERVE 比本值多 2px 余量，任意缩放不重叠）
        int pad = Math.max(1, (int) Math.round(TreeLayout.BOX_PAD * this.canvas.zoom()));
        int header = this.functionHeaderH();
        return new int[]{bounds[0] - pad, bounds[1] - pad - header, bounds[2] + pad, bounds[3] + pad};
    }

    /**
     * 分组定义框：header 带（本色稍浓底，住返回按钮——无文字标签、无底缘分隔线，
     * 2026-09-18 用户定稿）+ 框体（本色半透明底）+ 1px 外描边，颜色由
     * Style.functionBox 注入。返回按钮由 draw 主循环锚进 header 右端。
     * 在所有节点/连线之前绘制
     */
    private void drawFunctionBox(OwoUIDrawContext context, TreeNode<T> node) {
        int[] b = this.functionBoxScreenBounds(node);
        int x0 = b[0];
        int y0 = b[1];
        int x1 = b[2];
        int y1 = b[3];
        int color = this.style.functionBox();
        int headerH = this.functionHeaderH();
        // header 带（函数块的题头条）：比框体稍浓的本色底，读作独立区块（浓淡对比
        // 分隔，不画底缘线）
        context.fill(x0, y0, x1, y0 + headerH, (color & 0x00FFFFFF) | HEADER_TINT_ALPHA);
        // 框体（内容区）：本色半透明底
        context.fill(x0, y0 + headerH, x1, y1, (color & 0x00FFFFFF) | this.style.statusAlpha());
        // 外框 1px 描边
        context.fill(x0 - 1, y0 - 1, x1 + 1, y0, color);
        context.fill(x0 - 1, y1, x1 + 1, y1 + 1, color);
        context.fill(x0 - 1, y0, x0, y1, color);
        context.fill(x1, y0, x1 + 1, y1, color);
    }

    /** 递归收集子树的屏幕包围盒（bounds = [minX, minY, maxX, maxY]，与绘制方框几何严格一致：
     *  方框含 1px 描边，范围 = [sx-1, sx+bw] × [sy-1, sy+size]） */
    private void subtreeBounds(TreeNode<T> node, int[] bounds) {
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

    /**
     * 组块框：种子序里同组<b>连续根</b>的并集包围盒画半透明底 + 1px 描边 + 顶题条
     * （框内上缘，题文随缩放但设下限，与图标缩放下限同思想）。无组根跳过；
     * 纯装饰层——画在节点之下、不参与命中/悬停。布局侧（分组模式）已按
     * BOX_RESERVE 预留侧边与 GROUP_GAP_ROWS 预留块间空隙，任意缩放不重叠
     */
    private void drawGroupBoxes(OwoUIDrawContext context, int mouseX, int mouseY) {
        int i = 0;
        while (i < this.roots.size()) {
            String group = this.roots.get(i).group;
            if (group == null) {
                i++;
                continue;
            }
            int[] bounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            int j = i;
            while (j < this.roots.size() && group.equals(this.roots.get(j).group)) {
                this.subtreeBounds(this.roots.get(j), bounds);
                j++;
            }
            this.drawGroupFrame(context, group, bounds, mouseX, mouseY);
            i = j;
        }
    }

    /** 顶题条悬停中的组键（null = 未悬停；节点悬停优先） */
    @Nullable
    private String hoveredGroup;

    /** 单个组块框：包围盒外扩 GROUP_PAD，上缘再加顶题条高度；题条内容优先业务自绘
     *  （模组图标等），未接自绘时画题文文字；悬停题条记录组键（tooltip 用） */
    private void drawGroupFrame(OwoUIDrawContext context, String title, int[] bounds,
                                int mouseX, int mouseY) {
        int pad = Math.max(2, (int) Math.round(TreeLayout.GROUP_PAD * this.canvas.zoom()));
        int titleH = Math.max(10, (int) Math.round(TreeLayout.GROUP_TITLE_H * this.canvas.zoom()));
        int x0 = bounds[0] - pad;
        int y0 = bounds[1] - pad - titleH;
        int x1 = bounds[2] + pad;
        int y1 = bounds[3] + pad;
        int color = this.style.groupBox();
        context.fill(x0, y0, x1, y1, (color & 0x00FFFFFF) | this.style.statusAlpha());
        context.fill(x0 - 1, y0 - 1, x1 + 1, y0, color);
        context.fill(x0 - 1, y1, x1 + 1, y1 + 1, color);
        context.fill(x0 - 1, y0, x0, y1, color);
        context.fill(x1, y0, x1 + 1, y1, color);
        float scale = Math.max(0.6f, (float) this.canvas.zoom());
        if (!this.presenter.paintGroupHeader(context, title, x0 + 4, y0 + 1, titleH - 2, scale)) {
            context.drawText(Component.literal(title),
                    x0 + 4, y0 + (titleH - 9 * scale) / 2.0f, scale, color);
        }
        // 顶题条悬停 → 组 tooltip（节点悬停优先：节点绘制在后，命中会覆盖）
        if (mouseX >= x0 && mouseX < x1 && mouseY >= y0 && mouseY < y0 + titleH) {
            this.hoveredGroup = title;
        }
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
        // 定义组默认不渲染：该组还没被点击过（不在渲染中）时，先放行 + 重排再找——
        // 首次点击引用 = 渲染它并跳过去（2026-09-14 用户定稿）
        boolean rendering = false;
        for (TreeNode<T> node : this.flat) {
            if (node.boxed && key.equals(this.presenter.nodeId(node.data))) {
                rendering = true;
                break;
            }
        }
        if (!rendering) {
            boolean known = false;
            for (Seed<T> seed : this.seeds) {
                if (this.presenter.boxed(seed.data())
                        && key.equals(this.presenter.nodeId(seed.data()))) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                return false;
            }
            this.session.revealedDefs.add(key);
            // 场景变化：整段落位不播推让动画（揭示的定义组在下方定义带，重排多半在
            // 视口外；播变形动画只会让起飞无谓推迟，还与位移场/推让动画互相拖扯——
            // 2026-09-18 用户实锤"首次点击函数节点画面乱跳"）——下一帧直接起飞
            this.relayout(false);
        }
        for (TreeNode<T> node : this.flat) {
            if (node.boxed && key.equals(this.presenter.nodeId(node.data))) {
                // 跳转 = 场景切换：清掉双击窗口——引用与定义共享点击身份，
                // "点引用 → 落地后紧接着点定义"不该被误判成定义节点的双击
                this.lastClickId = null;
                this.pendingClick = null;
                // 后退栈：记起飞前的视口与当时所在的定义框（后退重锚按钮用）；
                // 2026-09-14 用户实锤"跳过去之后没法回原来的地方"
                if (this.session.jumpBack.size() >= 16) {
                    this.session.jumpBack.removeLast();
                }
                this.session.jumpBack.push(new JumpBackEntry(this.canvas.zoom(), this.canvas.panX(),
                        this.canvas.panY(), this.session.jumpTargetNodeId));
                // 两段式（用户定稿"等函数生成了再跳转"）：此刻只挂起目标，
                // 布局动画落定后由 draw 起飞 + 落地高亮（launchPendingFly）
                this.session.jumpTargetNodeId = key;
                this.pendingFlyNodeId = key;
                return true;
            }
        }
        return false;
    }

    /** 挂起跳转的起飞段（draw 头部在布局动画落定后调用）：视口飞到定义框
     *  子树包围盒中心 + 落地高亮 + 返回按钮锚定 */
    private void launchPendingFly() {
        String key = this.pendingFlyNodeId;
        this.pendingFlyNodeId = null;
        if (key == null) {
            return;
        }
        for (TreeNode<T> node : this.flat) {
            if (node.boxed && key.equals(this.presenter.nodeId(node.data))) {
                // 视口中心 = 函数实现（定义框整个子树包围盒）的中心
                this.animateCenterToBounds(node, this.canvas.zoom());
                this.highlightNode = node;
                this.session.highlightUntil = System.currentTimeMillis() + HIGHLIGHT_MS;
                this.jumpTargetNode = node;
                return;
            }
        }
    }

    /** 视口平移动画飞到指定节点子树包围盒的中心（缩放沿给定值不变）——
     *  跳转落地与后退重定心共用 */
    private void animateCenterToBounds(TreeNode<T> node, double zoom) {
        int[] bounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        this.subtreeBounds(node, bounds);
        int bcx = (bounds[0] + bounds[2]) / 2;
        int bcy = (bounds[1] + bounds[3]) / 2;
        int w = this.canvas.width() > 0 ? this.canvas.width() : this.canvas.viewWidth();
        int h = this.canvas.height() > 0 ? this.canvas.height() : this.canvas.viewHeight();
        // 视口中心 = 画布原点 + 半宽/半高（包围盒是全屏坐标，别拿画布局部半宽去减——
        // 漏掉原点会让框落在中心偏左上正好一个画布局偏移的位置）
        int vcx = this.canvas.originX() + w / 2;
        int vcy = this.canvas.originY() + h / 2;
        // 平移动画飞过去（缩放不变）；用户中途拖拽/缩放会让位（draw 头部中止检测）
        this.animateViewportTo(zoom,
                this.canvas.panX() - (bcx - vcx),
                this.canvas.panY() - (bcy - vcy), PAN_ANIM_MS);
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
        if (this.session.jumpBack.isEmpty()) {
            return;
        }
        JumpBackEntry back = this.session.jumpBack.pop();
        this.session.jumpTargetNodeId = back.fromBoxId();
        this.jumpTargetNode = null;
        if (back.fromBoxId() != null) {
            for (TreeNode<T> node : this.flat) {
                if (node.boxed && back.fromBoxId().equals(this.presenter.nodeId(node.data))) {
                    this.jumpTargetNode = node;
                    this.animateCenterToBounds(node, back.zoom());
                    return;
                }
            }
            // 来源框不在渲染中（理论不可达——跳转来源框必然已揭示）：退化为快照恢复
        }
        this.animateViewportTo(back.zoom(), back.panX(), back.panY(), PAN_ANIM_MS);
    }

    /** 指针是否落在分支导航列表内（上一帧矩形；悬停冻结与点击命中共用） */
    private boolean insideBranchNav(double gx, double gy) {
        int[] r = this.branchNavRect;
        return r != null && gx >= r[0] && gx < r[0] + r[2] && gy >= r[1] && gy < r[1] + r[3];
    }

    /**
     * 滚轮：指针在分支导航列表内 = 滚动列表（<b>拦截</b>，不透传给画布缩放——
     * 悬着列表想翻页却把整棵树缩放了是事故，2026-09-14 用户定稿）；返回是否消费
     */
    public boolean onMouseScrolled(double gx, double gy, double delta) {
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
    private void drawBranchNav(OwoUIDrawContext context, int mouseX, int mouseY) {
        TreeNode<T> navNode = null;
        if (this.hoveredNode != null
                && this.presenter.childrenAreBranches(this.hoveredNode.data)
                && this.hoveredNode.children.size() > BRANCH_NAV_THRESHOLD) {
            navNode = this.hoveredNode;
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
        int x = this.screenX(navNode) + this.boxWidth(navNode) + 10;
        int y = this.screenY(navNode) - 2;
        int rows = navItems.size();
        int visibleRows = Math.min(rows, BRANCH_NAV_MAX_ROWS);
        int h = visibleRows * itemH + 4;
        this.branchNavRect = new int[]{x, y, w, h};
        // 面板：半透明底 + 1px 描边（与 HUD 按钮同族配色）
        context.fill(x, y, x + w, y + h, NAV_BG);
        context.fill(x, y, x + w, y + 1, HUD_EDGE);
        context.fill(x, y + h - 1, x + w, y + h, HUD_EDGE);
        context.fill(x, y, x + 1, y + h, HUD_EDGE);
        context.fill(x + w - 1, y, x + w, y + h, HUD_EDGE);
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
            String label = this.presenter.text(child.data);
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
        context.fill(ax, mid - 1, ax + 6, mid + 1, HUD_TEXT);
        context.fill(ax + 6, mid - 3, ax + 7, mid + 3, HUD_TEXT);
        context.fill(ax + 7, mid - 2, ax + 8, mid + 2, HUD_TEXT);
        context.fill(ax + 8, mid - 1, ax + 9, mid + 1, HUD_TEXT);
        // 产物图标（= 悬停 hub 的物品，JEI 合成表的输出位）
        if (!hub.icon.isEmpty()) {
            pose.pushPose();
            pose.translate(x + w - 18, iy + 2, 0);
            context.renderItem(hub.icon, 0, 0);
            pose.popPose();
        }
    }

    /** 视口飞到某节点整个子树包围盒的中心（缩放不变；分支导航/通用跳转共用） */
    private void flyToSubtree(TreeNode<T> node) {
        int[] bounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        this.subtreeBounds(node, bounds);
        int bcx = (bounds[0] + bounds[2]) / 2;
        int bcy = (bounds[1] + bounds[3]) / 2;
        int w = this.canvas.width() > 0 ? this.canvas.width() : this.canvas.viewWidth();
        int h = this.canvas.height() > 0 ? this.canvas.height() : this.canvas.viewHeight();
        int vcx = this.canvas.originX() + w / 2;
        int vcy = this.canvas.originY() + h / 2;
        this.animateViewportTo(this.canvas.zoom(),
                this.canvas.panX() - (bcx - vcx),
                this.canvas.panY() - (bcy - vcy), PAN_ANIM_MS);
    }

    /**
     * 跳转落地高亮 = <b>框体自增辉</b>（GitHub 锚点闪高形态：不加任何新形状/动效，
     * 框自己变亮）：框底叠一层本色增辉 + 描边叠一层白，<b>前 4 秒恒亮、最后 1 秒
     * 淡出归零</b>（2026-09-18 用户定稿"持续 5 秒"——短衰减版实锤"和没有一样"）。
     * 粗矩形脉动/光环呼吸/角标扫描线均被否——高亮只改已有元素的亮度，勿再加戏
     */
    private void drawHighlightFlash(OwoUIDrawContext context, TreeNode<T> node, long now) {
        long start = this.session.highlightUntil - HIGHLIGHT_MS;
        float p = Math.min(1f, (now - start) / (float) HIGHLIGHT_MS);
        // 恒亮保持 + 末段 1s 淡出
        float fade = p < 0.8f ? 1f : 1f - (p - 0.8f) / 0.2f;
        if (fade <= 0.02f) {
            return;
        }
        int[] b = this.functionBoxScreenBounds(node);
        int color = this.style.functionBox();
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
        int csx = this.screenX(child);
        int csy = this.screenY(child);
        int cbw = this.boxWidth(child);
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
        int lvx = this.canvas.x();
        int lvy = this.canvas.y();
        int lvr = lvx + this.canvas.width();
        int lvb = lvy + this.canvas.height();
        int lineL = Math.min(parentBottomX, childTopX) - 1;
        int lineR = Math.max(parentBottomX, childTopX) + 1;
        if (lineR < lvx - 40 || lineL > lvr + 40 || childTopY + 1 < lvy - 40 || parentBottomY > lvb + 40) {
            return;
        }
        if (onlyChild || Math.abs(parentBottomX - childTopX) <= 1) {
            int straightX = Math.min(parentBottomX, childTopX);
            context.fill(straightX, parentBottomY, straightX + 1, childTopY + 1, this.style.line);
            return;
        }
        int midY = (parentBottomY + childTopY) / 2;
        // 肘形三段（1px 细线，段间重叠 1px 保证连续）
        context.fill(parentBottomX, parentBottomY, parentBottomX + 1, midY + 1, this.style.line);
        int left = Math.min(parentBottomX, childTopX);
        int right = Math.max(parentBottomX, childTopX);
        context.fill(left, midY, right + 1, midY + 1, this.style.line);
        context.fill(childTopX, midY, childTopX + 1, childTopY + 1, this.style.line);
    }

    /**
     * 机器框：收起态只画选中/首个选项（居中，与物品节点同观感）；展开态画折行网格
     * 全部格位——格位恒按最终网格几何，过渡期未"长出"的格位（框还没长到）不画。
     * 展开/收起由 {@link #expandProgressOf} 进度驱动（位移场同源，几何恒自洽）
     */
    private void drawOptionsRow(OwoUIDrawContext context, TreeNode<T> node, int sx, int sy,
                                int mouseX, int mouseY) {
        if (this.expandProgressOf(node) > 0) {
            for (int i = 0; i < node.options.size(); i++) {
                if (this.slotVisible(node, i)) {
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
        NodeOption slot = node.options.get(slotIndex);
        IconRect icon = this.optionIconRect(node, rectIndex);
        int x0 = icon.x();
        int y0 = icon.y();
        int iw = icon.size();
        if (!slot.icon().isEmpty()) {
            var pose = context.pose();
            pose.pushPose();
            pose.translate(x0, y0, 0);   // 整数原点 + 量化尺寸（同 drawItem，边缘不丢）
            pose.scale(this.iconScale(), this.iconScale(), 1);
            context.renderItem(slot.icon(), 0, 0);
            pose.popPose();
        }
        boolean expanded = this.expandProgressOf(node) > 0;
        // 已选用的选项：注入描边色标出（仅展开态——收起态显示的就是选中者，无需标）
        if (expanded && slot.selected()) {
            context.fill(x0 - 1, y0 - 1, x0 + iw, y0, this.style.selectedTint);
            context.fill(x0 - 1, y0 + iw - 1, x0 + iw, y0 + iw, this.style.selectedTint);
            context.fill(x0 - 1, y0, x0, y0 + iw - 1, this.style.selectedTint);
            context.fill(x0 + iw - 1, y0, x0 + iw, y0 + iw - 1, this.style.selectedTint);
        }
        // 悬停的选项高亮（仅展开态——收起态悬停由节点级悬停底色承担，tooltip 走机器列表）。
        // 被遮罩盖住的行（图标不可点选）不给图标级高亮，但照常记下悬停目标——tooltip
        // 要报出悬停的是哪台机器（2026-12-13 用户定稿"鼠标悬浮在机器上应该可以看到
        // 机器的名字"）
        if (expanded && icon.contains(mouseX, mouseY)) {
            if (this.presenter.optionsInteractive(node.data)) {
                context.fill(x0 - 1, y0 - 1, x0 + iw, y0 + iw, this.style.hoverTint);
            }
            this.hoveredOption = slot;
        }
    }

    /** 文字回退节点：按文字渲染（owo drawText 自带缩放），在方框内居中 */
    private void drawText(OwoUIDrawContext context, TreeNode<T> node, int sx, int sy, int bw, int size) {
        var font = Minecraft.getInstance().font;
        String label = node.text;
        float scale = (float) this.canvas.zoom();
        float textW = font.width(label) * scale;
        float textH = 8.0f * scale;
        context.drawText(Component.literal(label),
                (float) (sx + (bw - textW) / 2.0), (float) (sy + (size - textH) / 2.0), scale, this.style.text());
    }

    /** 物品图标：整数像素原点 + 量化尺寸渲染——在宽松帧（图标+3）内整数居中
     *  （两侧各 1px 余量容纳方块 3D 模型的四边形外溢；紧框方案实测会让物品/机器溢出）。
     *  (sx, sy) = <b>内容框</b>左上（矩形节点即节点框；菱形节点由 drawNode 先减掉外扩量） */
    private void drawItem(OwoUIDrawContext context, TreeNode<T> node, int sx, int sy) {
        int pad = Math.max(0, (this.frameSize() - this.iconPx()) / 2);
        var pose = context.pose();
        pose.pushPose();
        pose.translate(sx + pad, sy + pad, 0);
        pose.scale(this.iconScale(), this.iconScale(), 1);
        context.renderItem(node.icon, 0, 0);
        pose.popPose();
    }

    /** 贴图缩停下限：zoom 低于此值时物品/机器/流体图标与方框不再缩小（间距继续缩，
     *  横纵级距的下限公式自适应放大的帧）。暂定 0.6——UI 右下角有缩放读数，
     *  用户实测后报值定档 */
    static final double MIN_ICON_ZOOM = 0.6;

    /** 图标/方框的实际渲染缩放（带下限） */
    private double iconZoom() {
        return Math.max(this.canvas.zoom(), MIN_ICON_ZOOM);
    }

    /** 图标的屏幕像素尺寸：round(16×zoom)——贴图四边形恒为整像素；
     *  <b>整数倍缩放（16 的倍数档）+ 半像素原点会让 NEAREST 采样恰好丢掉
     *  最右/最下一排像素（用户实锤：整倍档必有右下缝），所以原点也必须整像素对齐 */
    private int iconPx() {
        return this.iconPxAt(this.canvas.zoom());
    }

    /** 指定缩放下的图标屏幕像素尺寸（缩放先钳到缩停下限）——外框/间距按任意缩放试算用 */
    private int iconPxAt(double zoom) {
        return Math.max(1, (int) Math.round(NODE * Math.max(zoom, MIN_ICON_ZOOM)));
    }

    /** 图标渲染缩放 = 整数量化尺寸 / 16px 基准（原点整像素 + 尺寸整像素 = 边缘不丢） */
    private float iconScale() {
        return this.iconPx() / (float) NODE;
    }
}

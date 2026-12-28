/**
 * 归属：〔共用〕——合成树屏与样板管理总览共用（布局/组块框/滑移动画两侧同源）。
 * <p>
 * 通用界面组件（与业务无关）：可平移/缩放的画布（{@link io.github.madoka520.ae2intelligence.client.ui.widget.CanvasComponent}，
 * 平移不钳制、滚轮缩放、点击仲裁）与绘制其上的通用树组件
 * （{@link io.github.madoka520.ae2intelligence.client.ui.widget.TreeGraph}，
 * 深度序列 → 父子树 → 保留带布局 → 绘制/命中/悬停/行内选项展开动画/双击窗口）。
 * <p>
 * 本包只依赖 MC/owo 类型，不 import 任何 ae2intelligence 业务类。
 * 节点的呈现（图标/文字/颜色/选项/提示）与事件语义分别经
 * {@link io.github.madoka520.ae2intelligence.client.ui.widget.TreeGraph.Presenter} 与
 * {@link io.github.madoka520.ae2intelligence.client.ui.widget.TreeGraph.Listener}
 * 由业务侧注入；视觉常量（连线/悬停/描边色）经
 * {@link io.github.madoka520.ae2intelligence.client.ui.widget.TreeGraph.Style} 传入。
 * <p>
 * 树组件的内部分工（都是包内可见的类，业务侧不直接用）：{@link io.github.madoka520.ae2intelligence.client.ui.widget.TreeLayout}
 * 布局引擎；{@link io.github.madoka520.ae2intelligence.client.ui.widget.TreeGeometry} 屏幕几何与命中矩形；
 * {@link io.github.madoka520.ae2intelligence.client.ui.widget.TreePainter} 绘制；
 * {@link io.github.madoka520.ae2intelligence.client.ui.widget.ViewportNavigation} 视口导航；
 * {@link io.github.madoka520.ae2intelligence.client.ui.widget.ClickArbiter} 双击判定；
 * {@link io.github.madoka520.ae2intelligence.client.ui.widget.ExpandAnim} 机器框展开的位移场；
 * {@link io.github.madoka520.ae2intelligence.client.ui.widget.BranchNav} 分支导航列表。
 * 业务侧只碰 TreeGraph 的公开契约（Presenter / Listener / Style / Session）和它的公开方法。
 */
package io.github.madoka520.ae2intelligence.client.ui.widget;

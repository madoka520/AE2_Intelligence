/**
 * 归属：〔共用〕——合成树屏与样板管理总览共用（布局/组块框/滑移动画两侧同源）。
 * <p>
 * 通用界面组件（与业务无关）：可平移/缩放的画布（{@link io.github.madoka520.ae2intelligence.client.gui.widget.CanvasComponent}，
 * 平移不钳制、滚轮缩放、点击仲裁）与绘制其上的通用树组件
 * （{@link io.github.madoka520.ae2intelligence.client.gui.widget.TreeGraph}，
 * 深度序列 → 父子树 → 保留带布局 → 绘制/命中/悬停/行内选项展开动画/双击窗口）。
 * <p>
 * 本包只依赖 MC/owo 类型，不 import 任何 ae2intelligence 业务类。
 * 节点的呈现（图标/文字/颜色/选项/提示）与事件语义分别经
 * {@link io.github.madoka520.ae2intelligence.client.gui.widget.TreeGraph.Presenter} 与
 * {@link io.github.madoka520.ae2intelligence.client.gui.widget.TreeGraph.Listener}
 * 由业务侧注入；视觉常量（连线/悬停/描边色）经
 * {@link io.github.madoka520.ae2intelligence.client.gui.widget.TreeGraph.Style} 传入。
 */
package io.github.madoka520.ae2intelligence.client.gui.widget;

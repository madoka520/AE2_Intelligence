/**
 * 树业务语义层〔编码〕：服务端树行数据 → 通用树组件（client.ui.widget）的"怎么呈现、怎么响应"。
 * 管理总览复用的是 widget 通用组件而非本包。
 *
 * TreeEntries 组装视图模型 SmartNodeData（含身份键 key——截断/选择/解锁/拉黑/双击身份统一消费，
 * 禁止在事件代码里重推）与节点种类 NodeKind；SmartTreePresenter 实现 TreeGraph.Presenter
 * （图标/文字/颜色/选项/tooltip/材料自绘/双击资格）；手势资格单一权威在 NodeGestures
 * （点击行为与 tooltip 共用）；NodeTooltip 生成节点 tooltip；BatchEncodePlan 是批量编码的客户端计划（纯函数）。
 *
 * 依赖方向：屏幕（上一层 client.gui）用本包，本包不反向依赖屏幕。事件的落点 NodeClicks
 * （TreeGraph.Listener：四手势回调 → C2S 载荷）要读写屏幕的十几个成员，所以和屏幕放在同一包。
 */
package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData;

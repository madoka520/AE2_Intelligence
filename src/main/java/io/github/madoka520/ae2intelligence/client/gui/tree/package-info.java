/**
 * 树业务语义层：服务端树行数据 → 通用树组件（widget 包）的"怎么呈现、怎么响应"。
 * <p>
 * 归属：〔编码〕——本包整体服务编码终端的合成树屏；管理总览复用的是 widget 通用组件而非本包。
 * <p>
 * {@link io.github.madoka520.ae2intelligence.client.gui.tree.TreeEntries} 组装视图模型
 * {@link io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData}（含身份键 key——
 * 截断/选择/解锁/拉黑/双击身份统一消费，禁止在事件代码里重推）与节点种类
 * {@link io.github.madoka520.ae2intelligence.client.gui.tree.records.NodeKind}；
 * {@link io.github.madoka520.ae2intelligence.client.gui.tree.SmartTreePresenter} 实现
 * {@code TreeGraph.Presenter}（图标/文字/颜色/选项/tooltip/材料自绘/双击资格），
 * {@link io.github.madoka520.ae2intelligence.client.gui.tree.NodeClicks} 实现
 * {@code TreeGraph.Listener}（四手势回调 → C2S 载荷）；手势资格单一权威在
 * {@link io.github.madoka520.ae2intelligence.client.gui.tree.NodeGestures}（点击行为与 tooltip 共用）。
 */
package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData;

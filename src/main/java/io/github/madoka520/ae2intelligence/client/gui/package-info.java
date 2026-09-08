/**
 * 智能合成树界面（纯客户端，owo-lib 声明式 UI）。
 * <p>
 * 渲染流水线：服务端的树行数据（{@link io.github.madoka520.ae2intelligence.crafting.TreeData.Row}）
 * → {@link io.github.madoka520.ae2intelligence.client.gui.TreeEntries} 组装展示条目
 * （查看器机器名/图标增强、机器槽构建、节点种类判定）→
 * {@link io.github.madoka520.ae2intelligence.client.gui.widget.CanvasComponent}（画布：
 * 视口/拖拽/缩放/点击仲裁）上的 {@link io.github.madoka520.ae2intelligence.client.gui.widget.TreeGraph}
 * （通用树组件：布局/绘制/命中/悬停/行内选项展开动画/双击窗口）。
 * <p>
 * {@link io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen} 是界面的壳
 * （数据回调/生命周期/区块重建），职责拆给协作者：呈现分派
 * {@link io.github.madoka520.ae2intelligence.client.gui.SmartTreePresenter}、事件语义
 * {@link io.github.madoka520.ae2intelligence.client.gui.NodeClicks}、控件构建
 * {@link io.github.madoka520.ae2intelligence.client.gui.ScreenWidgets}、黑名单弹窗
 * {@link io.github.madoka520.ae2intelligence.client.gui.BlacklistPanel}。
 * <p>
 * 查看器（EMI/JEI 二选一，都装优先 EMI）协作：抽象层在
 * {@link io.github.madoka520.ae2intelligence.client.gui.browser} 包（接口/分派/收割编排/实现）；
 * {@link io.github.madoka520.ae2intelligence.client.gui.SmartTreeEmiPlugin} 与
 * {@link io.github.madoka520.ae2intelligence.client.gui.SmartTreeJeiPlugin}
 * 只负责各自查看器的界面集成注册（面板避让/拖放），回调汇到 SmartTreeScreen 的共用三方法。
 * {@link io.github.madoka520.ae2intelligence.client.gui.UiStyle} 是全部视觉常量的单一权威。
 */
package io.github.madoka520.ae2intelligence.client.gui;

/**
 * 智能合成树界面（纯客户端，owo-lib 声明式 UI）——本包根层只放"屏幕外壳"：
 * {@link io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen}（壳：数据回调/生命周期/区块重建）、
 * 控件构建 {@link io.github.madoka520.ae2intelligence.client.gui.ScreenWidgets}、
 * 黑名单弹窗 {@link io.github.madoka520.ae2intelligence.client.gui.BlacklistPanel}、
 * 网格铺格 {@link io.github.madoka520.ae2intelligence.client.gui.InventorySections}、
 * 空容器菜单 {@link io.github.madoka520.ae2intelligence.client.gui.SmartTreeDummyMenu}（EMI 只认容器屏）、
 * 通用格子 {@link io.github.madoka520.ae2intelligence.client.gui.ItemSlot}、
 * 视觉常量 {@link io.github.madoka520.ae2intelligence.client.gui.UiStyle}、
 * S2C 载荷投递 {@link io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreenHooks}。
 * <p>
 * 子包分层（依赖单向向左）：{@code tree}（树业务语义：节点模型/身份键/手势资格/事件/呈现分派）→
 * {@code browser}（查看器抽象 + 收割 + 材料键空间描述符）→ {@code widget}（通用画布/树组件，零业务 import）；
 * {@code integration}（EMI/JEI 界面插件注册）只依赖本层与 browser。
 */
package io.github.madoka520.ae2intelligence.client.gui;

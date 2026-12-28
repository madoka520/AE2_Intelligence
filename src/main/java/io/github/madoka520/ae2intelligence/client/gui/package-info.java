/**
 * 智能终端界面层（纯客户端，owo-lib 声明式 UI）——本包根层只放"屏幕外壳"与其直接构件：
 * {@link io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen}〔编码〕（合成树壳：数据回调/生命周期/区块重建）、
 * {@link io.github.madoka520.ae2intelligence.client.gui.PatternManageScreen}〔管理〕（样板管理总览：每条样板一节点/每模组一框）、
 * {@link io.github.madoka520.ae2intelligence.client.gui.PatternCacheScreen}〔管理〕（样板缓存容器屏）、
 * {@link io.github.madoka520.ae2intelligence.client.gui.SmartPatternEditScreen}〔管理〕（样板就地编辑屏：
 * AE2 编码终端界面原样，仅编码按钮提示词换成就地编辑语义，配合 menu/SmartPatternEditMenu）、
 * 控件构建 {@link io.github.madoka520.ae2intelligence.client.gui.ScreenWidgets}〔共用〕、
 * 黑名单弹窗 {@link io.github.madoka520.ae2intelligence.client.gui.BlacklistPanel}〔编码〕、
 * 网格铺格 {@link io.github.madoka520.ae2intelligence.client.gui.InventorySections}〔编码〕、
 * 空容器菜单 {@link io.github.madoka520.ae2intelligence.client.gui.SmartTreeDummyMenu}〔编码〕（EMI 只认容器屏）、
 * 检查卡 {@link io.github.madoka520.ae2intelligence.client.gui.InspectorCard}〔编码〕、
 * 界面设置 {@link io.github.madoka520.ae2intelligence.client.gui.UiSettingsPanel}、
 * 元件 Limit 配置屏 {@link io.github.madoka520.ae2intelligence.client.gui.MiscCellConfigScreen}、
 * 总览呈现 {@link io.github.madoka520.ae2intelligence.client.gui.PatternGraphPresenter} /
 * {@link io.github.madoka520.ae2intelligence.client.gui.PatternNode}、模组图标缓存
 * {@link io.github.madoka520.ae2intelligence.client.gui.ModLogos}〔管理〕、
 * 返回按钮注入 {@link io.github.madoka520.ae2intelligence.client.gui.TerminalBackButtonHook}〔跨侧——管理回总览 / 编码回树屏〕、
 * WUT 终端切换（按 ae2wtlib 版本号分流：新版开选择小窗、旧版循环切换）WutCycleUi /
 * {@link io.github.madoka520.ae2intelligence.client.gui.WutSelectPanel}〔跨侧〕、
 * S2C 载荷投递 {@link io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreenHooks}〔编码〕、
 * 树的事件落点 {@link io.github.madoka520.ae2intelligence.client.gui.NodeClicks}〔编码〕
 * （{@code TreeGraph.Listener}：四手势回调 → C2S 载荷；它要读写屏幕的十几个成员，所以和屏幕同包）。
 * 构件类同包直写屏幕字段是刻意惯例（屏幕字段保持包私有，勿改成 public）。
 * 屏幕直接用到的通用控件（格子 {@link io.github.madoka520.ae2intelligence.client.ui.ItemSlot}、色板与取色
 * {@link io.github.madoka520.ae2intelligence.client.ui.UiStyle}、单字槽位按钮 GlyphSlotButton）在上一层包 client.ui。
 * 子包的依赖方向（单向）：本层屏幕 → {@code tree}（树业务语义：节点模型 / 身份键 / 手势资格 / tooltip /
 * 呈现 / 批量编码计划）→ {@code browser}（查看器抽象 + 收割 + 材料键空间描述符）→
 * {@code client.ui.widget}（通用画布 / 树组件，零业务 import）；{@code integration}（EMI/JEI 界面插件注册）
 * 依赖本层与 browser，不被它们反向依赖（JEI 的 runtime 由插件转交给 JeiBrowser 持有）。
 */
package io.github.madoka520.ae2intelligence.client.gui;

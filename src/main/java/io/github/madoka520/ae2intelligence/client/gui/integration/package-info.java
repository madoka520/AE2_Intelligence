/**
 * 查看器界面集成插件（各自注册，回调汇到 SmartTreeScreen 共用三方法：
 * getGuiBounds/getTargetSlotBounds/setTargetFromBrowser）：
 * {@link io.github.madoka520.ae2intelligence.client.gui.integration.SmartTreeEmiPlugin}〔编码〕（EMI 面板避让/拖放）、
 * {@link io.github.madoka520.ae2intelligence.client.gui.integration.SmartTreeJeiPlugin}〔编码〕（JEI 同职责）、
 * {@link io.github.madoka520.ae2intelligence.client.gui.integration.Ae2JeiBridgePlugin}〔共用：补的是 AE2 生态配方分类，不属于哪个终端〕
 * （纯 JEI 环境补 AE2 压印/充电/水晶转化三类分类，并挂 ExtendedAE 扩展工作台位）。
 * 查看器数据侧（收割/查询/渲染）不走本包，见 browser 包。
 */
package io.github.madoka520.ae2intelligence.client.gui.integration;

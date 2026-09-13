/**
 * 配方查看器抽象层：EMI / JEI 二选一（都装优先 EMI），接口 + 运行时分派 + 各自实现。
 * <p>
 * 归属：〔编码〕——收割与类别查询服务合成树；MaterialKinds 材料描述符被树屏的材料叶子消费。
 * <p>
 * 前置声明上两条依赖都是 optional（NeoForge 依赖声明不支持"或"关系），
 * "必需二选一"由模组构造器强制检查兜底。收割编排（轮次/未解析判定/发包）与
 * 查看器无关，在 {@link io.github.madoka520.ae2intelligence.client.gui.browser.TreeHarvest}
 * 两实现共享一份判定。材料键空间的客户端描述符
 * {@link io.github.madoka520.ae2intelligence.client.gui.browser.MaterialKinds}（标题/图标绘制/
 * tooltip/上溯收割门控）也在本包——新增键空间在此注册描述符。
 * 屏幕集成（避让/拖放）不走本包，见 client/gui/integration 的三个查看器插件。
 */
package io.github.madoka520.ae2intelligence.client.gui.browser;

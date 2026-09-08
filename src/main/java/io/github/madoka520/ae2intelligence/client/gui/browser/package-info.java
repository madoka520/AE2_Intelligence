/**
 * 配方查看器抽象层：EMI / JEI 二选一（都装优先 EMI），接口 + 运行时分派 + 各自实现。
 * <p>
 * 前置声明上两条依赖都是 optional（NeoForge 依赖声明不支持"或"关系），
 * "必需二选一"由模组构造器强制检查兜底。收割编排（轮次/未解析判定/发包）与
 * 查看器无关，在 {@link io.github.madoka520.ae2intelligence.client.gui.browser.TreeHarvest}
 * 两实现共享一份判定。屏幕集成（避让/拖拽）不走本包，见 client/gui 下两个查看器插件类。
 */
package io.github.madoka520.ae2intelligence.client.gui.browser;

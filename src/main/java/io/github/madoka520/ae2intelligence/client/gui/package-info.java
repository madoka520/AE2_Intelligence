/**
 * 智能合成树界面（纯客户端，owo-lib 声明式 UI）。
 * <p>
 * 渲染流水线：服务端的树行数据（{@link io.github.madoka520.ae2intelligence.crafting.TreeData.Row}）
 * → {@link io.github.madoka520.ae2intelligence.client.gui.TreeEntries} 组装展示条目
 * （JEI 机器名/图标增强、机器槽构建）→
 * {@link io.github.madoka520.ae2intelligence.client.gui.TreeLayout} 两遍法布局
 * （保留带摆放，宽节点不越带）→
 * {@link io.github.madoka520.ae2intelligence.client.gui.TreeGraphComponent} 绘制与命中。
 * <p>
 * {@link io.github.madoka520.ae2intelligence.client.gui.SmartTreeScreen} 是界面的壳
 * （数据回调/生命周期/区块重建），职责拆给协作者：输入语义
 * {@link io.github.madoka520.ae2intelligence.client.gui.NodeClicks}、控件构建
 * {@link io.github.madoka520.ae2intelligence.client.gui.ScreenWidgets}、黑名单弹窗
 * {@link io.github.madoka520.ae2intelligence.client.gui.BlacklistPanel}。
 * <p>
 * EMI 协作：{@link io.github.madoka520.ae2intelligence.client.gui.SmartTreeEmiPlugin}
 * 注册界面集成（面板避让/拖放）并提供就绪检查；
 * {@link io.github.madoka520.ae2intelligence.client.gui.EmiRecipeHarvester}
 * 从 EMI 的 byOutput 烘焙索引收割机器配方喂给服务端（JEI 版需逐条构建布局，已迁移）；
 * {@link io.github.madoka520.ae2intelligence.client.gui.EmiMethodLookup} 查分类标题/工作台位图标。
 * {@link io.github.madoka520.ae2intelligence.client.gui.UiStyle} 是全部视觉常量的单一权威。
 */
package io.github.madoka520.ae2intelligence.client.gui;

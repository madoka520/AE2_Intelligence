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
 * JEI 协作：{@link io.github.madoka520.ae2intelligence.client.gui.SmartTreeJeiPlugin}
 * 持有 runtime；{@link io.github.madoka520.ae2intelligence.client.gui.JeiRecipeHarvester}
 * 借各模组自己的 JEI 插件收割机器配方喂给服务端；
 * {@link io.github.madoka520.ae2intelligence.client.gui.JeiMethodLookup} 查分类标题/催化剂图标。
 * {@link io.github.madoka520.ae2intelligence.client.gui.UiStyle} 是全部视觉常量的单一权威。
 */
package io.github.madoka520.ae2intelligence.client.gui;

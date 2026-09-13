/**
 * AE2 Intelligence：Applied Energistics 2 的附属模组。
 * <p>
 * 核心玩法是「智能合成树」：一个可放置在 AE2 线缆上的智能样板编码终端
 * （{@link io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal}），
 * 右键打开纯客户端的图形化合成树界面，展示目标物品的全部配方分支，
 * 支持截断/黑名单/配方选择/样板折叠等交互（决策跨终端、跨会话持久化）。
 * <p>
 * 标注约定：〔编码〕= 服务智能样板编码终端（合成树/批量编码），〔管理〕= 服务智能样板
 * 管理终端（样板总览/缓存/就地编辑/终端融合），〔共用〕= 两侧基础设施，〔跨侧〕= 横跨两侧屏。
 * <p>
 * 包结构（数据流顺序）：
 * <ol>
 *   <li>{@link io.github.madoka520.ae2intelligence.crafting} —— 合成树引擎（公共侧）〔共用〕：
 *       递归解析、行编解码、全局缓存记忆（管理总览的配方类型推断也消费本包）</li>
 *   <li>{@link io.github.madoka520.ae2intelligence.parts} —— AE2 部件本体 + C2S 服务端处理
 *       〔编码/管理各一部件，共用宿主基类〕</li>
 *   <li>{@link io.github.madoka520.ae2intelligence.network} —— S2C/C2S 载荷定义与注册〔共用传输层〕</li>
 *   <li>{@link io.github.madoka520.ae2intelligence.client.gui} —— 客户端界面（渲染流水线）
 *       〔两侧屏幕混排，逐类标注见该包导览〕</li>
 * </ol>
 * 其余：{@code command}（/ae2int 调试指令）、{@code mixin.client}（创造物品栏搜索框焦点行为）、
 * {@code SmartTreeConfig}（全局黑名单/模组屏蔽配置）、{@code menu}〔管理：缓存/就地编辑两个真实容器〕、
 * {@code item}〔两侧无线终端各一，条件注册〕、{@code compat}〔按桥各归其侧〕、
 * {@code api}〔对外：融合注册归管理、openSmartTree 归编码〕。
 */
package io.github.madoka520.ae2intelligence;

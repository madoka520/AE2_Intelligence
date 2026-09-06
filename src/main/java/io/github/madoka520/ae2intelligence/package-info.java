/**
 * AE2 Intelligence：Applied Energistics 2 的附属模组。
 * <p>
 * 核心玩法是「智能合成树」：一个可放置在 AE2 线缆上的智能样板编码终端
 * （{@link io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal}），
 * 右键打开纯客户端的图形化合成树界面，展示目标物品的全部配方分支，
 * 支持截断/黑名单/配方选择/样板折叠等交互（决策跨终端、跨会话持久化）。
 * <p>
 * 包结构（数据流顺序）：
 * <ol>
 *   <li>{@link io.github.madoka520.ae2intelligence.crafting} —— 合成树引擎（公共侧）：
 *       递归解析、行编解码、全局缓存记忆</li>
 *   <li>{@link io.github.madoka520.ae2intelligence.parts} —— AE2 部件本体 + C2S 服务端处理</li>
 *   <li>{@link io.github.madoka520.ae2intelligence.network} —— S2C/C2S 载荷定义与注册</li>
 *   <li>{@link io.github.madoka520.ae2intelligence.client.gui} —— 客户端界面（渲染流水线）</li>
 * </ol>
 * 其余：{@code command}（/ae2int 调试指令）、{@code mixin.client}（创造物品栏搜索框焦点行为）、
 * {@code SmartTreeConfig}（全局黑名单/模组屏蔽配置）。
 */
package io.github.madoka520.ae2intelligence;

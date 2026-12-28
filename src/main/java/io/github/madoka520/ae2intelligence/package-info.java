/**
 * AE2 Intelligence：Applied Energistics 2 的附属模组。
 * <p>
 * 根包只有模组入口 {@link io.github.madoka520.ae2intelligence.AE2Intelligence}：只做接线
 * （前置检查、配置注册、各注册表挂总线、AE2 接线的事件监听），不持有任何注册对象 / 日志 / id。
 * <b>模组内没有任何别的类 import 根包</b>——依赖方向是单向的：入口 → 各功能包 → 底座。
 * <p>
 * 核心玩法是「智能合成树」：一个可放置在 AE2 线缆上的智能样板编码终端
 * （{@link io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal}），
 * 右键打开纯客户端的图形化合成树界面，展示目标物品的全部配方分支，
 * 支持截断/黑名单/配方选择/样板折叠等交互（决策跨终端、跨会话持久化）。
 * <p>
 * 标注约定：〔编码〕= 服务智能样板编码终端（合成树/批量编码），〔管理〕= 服务智能样板
 * 管理终端（样板总览/缓存/就地编辑/终端融合），〔共用〕= 两侧基础设施，〔跨侧〕= 横跨两侧屏。
 * <p>
 * 包结构：
 * <ol>
 *   <li>底座（不依赖任何功能包）：{@link io.github.madoka520.ae2intelligence.core}（mod id / 日志 /
 *       数据组件）、{@link io.github.madoka520.ae2intelligence.config}（配置）</li>
 *   <li>{@link io.github.madoka520.ae2intelligence.crafting} —— 合成树引擎（公共侧）〔共用〕：
 *       递归解析、行编解码、全局缓存记忆（管理总览的配方类型推断也消费本包）</li>
 *   <li>{@link io.github.madoka520.ae2intelligence.parts} —— AE2 部件本体 + C2S 服务端处理
 *       〔编码/管理各一部件，共用宿主基类〕</li>
 *   <li>{@link io.github.madoka520.ae2intelligence.network} —— S2C/C2S 载荷定义与注册〔共用传输层〕</li>
 *   <li>{@link io.github.madoka520.ae2intelligence.client.gui} —— 客户端界面（渲染流水线）
 *       〔两侧屏幕混排，逐类标注见该包导览〕</li>
 *   <li>{@link io.github.madoka520.ae2intelligence.registry} —— 注册对象的持有者（物品 / 菜单 / 创造页）</li>
 * </ol>
 * 其余：{@code command}（/ae2int 调试指令）、{@code mixin.client}（创造物品栏搜索框焦点行为）、
 * {@code menu}〔管理：缓存/就地编辑两个真实容器〕、{@code block}（样板缓存器）、{@code cell}（智能元件引擎）、
 * {@code item}〔两侧无线终端各一，条件注册〕、{@code compat}〔按桥各归其侧〕、
 * {@code api}〔对外：融合注册归管理、openSmartTree 归编码〕。
 */
package io.github.madoka520.ae2intelligence;

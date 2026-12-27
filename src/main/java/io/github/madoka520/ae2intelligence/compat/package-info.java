/**
 * 可选第三方模组的联动桥：每个类对应一个 optional 模组，holder 内部类隔离类加载
 * （模组缺失时零触碰），未安装时调用方一律拿到降级结果（null/false）。
 * <p>
 * 归属：FusableTerminals〔管理——终端融合的注册表与宿主检测〕。
 * （本分支 1.20.1 不带无线终端、化学品与 MEGA/封包合成：AmCompatibility、
 * WutCycling、WirelessTerminalHooks、SmartTerminalMenuHost 已随对应功能链删除。）
 * <p>
 * <b>兼容点分布图</b>（"针对别的模组"的代码，按 dist 隔离与架构分层刻意分开）：
 * <ul>
 * <li>本包（common 侧）：终端融合检测（FusableTerminals——AE2 原版/ExtendedAE/未来模组）。</li>
 * <li>client/gui/browser：EMI/JEI 适配实现（EmiBrowser/JeiBrowser）+ 分派/收割编排（架构层，
 * 缺查看器自动降级 NoopBrowser）；</li>
 * <li>client/gui/integration：EMI/JEI 界面插件与 AE2 JEI 桥（Ae2JeiBridgePlugin 补 AE2 本体
 * 三类配方分类）。</li>
 * </ul>
 */
package io.github.madoka520.ae2intelligence.compat;

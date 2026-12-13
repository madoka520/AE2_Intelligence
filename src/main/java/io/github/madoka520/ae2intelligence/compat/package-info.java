/**
 * 可选第三方模组的联动桥：每个类对应一个 optional 模组，holder 内部类隔离类加载
 * （模组缺失时零触碰），未安装时调用方一律拿到降级结果（null/false）。
 * <p>
 * 归属：AmCompatibility〔编码——化学品 GenericStack 进样板输入，Applied Mekanistics〕、
 * FusableTerminals 与 SmartTerminalMenuHost〔管理——终端融合的注册表与宿主工厂〕、
 * WutCycling〔跨侧——WUT 终端切换：按 ae2wtlib 版本号分流，新版选择小窗 / 旧版循环切换，四个屏幕共用〕、
 * WirelessTerminalHooks〔跨侧——ae2wtlib 引导 holder：无线终端物品注册/WUT 对接，
 * 字段与注册方法直接引用 ItemWT，调用方（主类构造器）必须先 isLoaded 守卫〕。
 * <p>
 * <b>兼容点分布图</b>（"针对别的模组"的代码共三处，按 dist 隔离与架构分层刻意分开）：
 * <ul>
 * <li>本包（common 侧）：ae2wtlib（WirelessTerminalHooks/WutCycling/SmartTerminalMenuHost）、
 * appmek+Mekanism（AmCompatibility）、终端融合检测（FusableTerminals——AE2 原版/ExtendedAE/未来模组）。</li>
 * <li><b>Mekanism/appmek 化学品联动是单点桥、消费面横跨三包</b>：全项目唯一直接触碰
 * Mekanism 类的位置是 {@code AmCompatibility}（holder 隔离，缺库零触碰），其余一律经它的
 * 门面（chemicalStack/chemicalKey/enabled）——crafting.records.MaterialSpec 的 chem 键空间、
 * parts.PartPatternEditor 的化学品配方双击编辑、browser.MaterialKinds 的化学品描述符
 * （图标/取名走 AEKeyRendering 键渲染注册表，chemicalKey 注册表反查）与
 * browser.Emi/JeiBrowser 的化学品收割（harvestChemicals 产出反查）都只是消费方，
 * 源码里没有任何 Mekanism import；</li>
 * <li>client/gui/browser：EMI/JEI 适配实现（EmiBrowser/JeiBrowser）+ 分派/收割编排（架构层，
 * 缺查看器自动降级 NoopBrowser）；</li>
 * <li>client/gui/integration：EMI/JEI 界面插件与 AE2 JEI 桥（Ae2JeiBridgePlugin 补 AE2 本体
 * 三类配方分类）。</li>
 * </ul>
 * item 包的两个无线物品不是兼容补丁（是依赖 ae2wtlib 的本模组游戏内容），
 * 其 common 判别门面 WirelessSmartAccessTerminals 也留在 item。
 */
package io.github.madoka520.ae2intelligence.compat;

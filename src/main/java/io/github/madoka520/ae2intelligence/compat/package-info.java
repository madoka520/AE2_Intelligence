/**
 * 可选第三方模组的<b>联动底座</b>〔共用〕：每个类对应一类 optional 依赖，holder 内部类隔离类加载
 * （模组缺失时零触碰），未安装时调用方一律拿到降级结果（null/false）。
 * <p>
 * <b>本包只被依赖，不依赖模组内的上层包</b>（只依赖 core 与 AE2 / 第三方 API）——引擎（crafting）、
 * 元件（cell）、部件（parts）、无线终端（wireless）、界面都可以直接调它。需要上层类型的联动不在这里：
 * 无线终端的对接与自持会话在 wireless（它的会话要用 parts），封包合成机的候选在
 * parts.PackagedAutoCompat（返回值是引擎类型）。
 * <ul>
 * <li>{@link io.github.madoka520.ae2intelligence.compat.AmCompatibility}〔编码〕：Applied Mekanistics——
 * 化学品注册 id → AE2 键 / GenericStack。全项目唯一直接触碰 Mekanism 类的位置；crafting.records.MaterialSpec
 * 的 chem 键空间、client.gui.browser 的化学品收割与图标都只是消费方，源码里没有任何 Mekanism import；</li>
 * <li>{@link io.github.madoka520.ae2intelligence.compat.MegaCompatibility}：MEGA Cells——大宗压缩链
 * （杂物元件判大宗时链感知网络总量）；</li>
 * <li>{@link io.github.madoka520.ae2intelligence.compat.FusableTerminals}〔管理〕：终端融合的注册表
 * （AE2 原版 / ExtendedAE / 经 api.registerFusableTerminal 登记的终端）与融合清单的读写；</li>
 * <li>{@link io.github.madoka520.ae2intelligence.compat.SmartTerminalFusionRecipe}〔管理〕：终端融合配方
 * （特殊合成配方），序列器由它自己登记（{@code register}）；</li>
 * <li>{@link io.github.madoka520.ae2intelligence.compat.WirelessSmartAccessTerminals}〔跨侧〕：common 代码
 * 判别无线智能样板管理终端的门面——只按注册表 id 查物品，零 ae2wtlib 类型引用；无线终端本体在 wireless 包。</li>
 * </ul>
 * EMI / JEI 的适配在客户端：client.gui.browser（收割）与 client.gui.integration（界面插件与 AE2 JEI 桥）。
 */
package io.github.madoka520.ae2intelligence.compat;

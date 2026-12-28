/**
 * 无线智能终端（ae2wtlib 可选联动）〔跨侧〕：两个无线终端物品、它们与 ae2wtlib 的对接，以及
 * <b>物品自持会话</b>——无线终端链接上网络即可用全部功能，不要求网络里有有线部件。
 * <p>
 * <b>位置：在 parts 之上。</b>会话对象实现 parts 的 {@code TreeTerminalSession} / {@code ManagerTerminalSession}，
 * 与有线部件同构（服务端处理器不区分）；parts 不反向依赖本包——样板编辑的宿主经 parts 的
 * {@code PatternEditorHost} 接口交给编辑器。
 * <ul>
 * <li>{@link io.github.madoka520.ae2intelligence.wireless.WirelessTerminalHooks}：ae2wtlib 引导 holder
 * （物品注册 / WUT 对接 / 可链接注册）。<b>类加载契约</b>：本包的类直接引用 ItemWT，缺 ae2wtlib 时不可加载，
 * 调用方（主类构造器）必须先 {@code isLoaded} 守卫再触碰——无守卫触碰会把这串引用带进主类的链接期校验；</li>
 * <li>{@link io.github.madoka520.ae2intelligence.wireless.WirelessTerminalSessions}：按玩家持有树会话与管理会话，
 * 持久状态随身存物品组件；</li>
 * <li>{@link io.github.madoka520.ae2intelligence.wireless.WirelessEditorMenuHost} /
 * {@link io.github.madoka520.ae2intelligence.wireless.SmartTerminalMenuHost}：以物品堆为宿主的菜单宿主；</li>
 * <li>{@link io.github.madoka520.ae2intelligence.wireless.WutCycling}：经万能终端（WUT）打开时的终端切换
 * （按 ae2wtlib 版本号分流，四个屏幕共用）。</li>
 * </ul>
 * common 代码要判别「这个堆是不是无线智能样板管理终端」，一律走 compat 的
 * {@code WirelessSmartAccessTerminals} 门面（零 wtlib 类型引用），不直接碰本包的类。
 */
package io.github.madoka520.ae2intelligence.wireless;

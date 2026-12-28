/**
 * AE2 部件本体与它们的服务端业务〔编码 / 管理〕，外加两个会话接口——有线部件和无线终端
 * （wireless 包）都实现它们，服务端处理器只认接口。
 * <p>
 * {@link io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal}〔编码〕
 * 继承 AE2 的样板编码终端部件：右键向客户端发开屏包（客户端首帧渲染后再请求树）；
 * 状态持久化在部件 NBT（目标/截断/黑名单/配方选择，旧格式自动迁移），
 * 解析时与全局记忆/配置合并出"生效状态"。
 * <p>
 * {@link io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal}〔管理〕
 * 智能样板管理终端部件：样板总览/终端融合切换/样板缓存入口。
 * <p>
 * {@link io.github.madoka520.ae2intelligence.parts.TreeTerminalSession} /
 * {@link io.github.madoka520.ae2intelligence.parts.ManagerTerminalSession}〔共用〕：树会话 / 管理会话接口，
 * 序列化与解析的纯逻辑在 {@link io.github.madoka520.ae2intelligence.parts.TreeSerialization}、
 * {@link io.github.madoka520.ae2intelligence.parts.PatternGraphs}（两实现共享零复制）；
 * {@link io.github.madoka520.ae2intelligence.parts.SmartTreeHost}：树宿主的共用契约（网格 + 收割暂存）。
 * <p>
 * {@link io.github.madoka520.ae2intelligence.parts.PatternBatchEncoder}〔编码〕批量编码投放链；
 * {@link io.github.madoka520.ae2intelligence.parts.PartPatternEditor}〔编码〕双击编辑预填与兜底——
 * 编辑宿主经 {@link io.github.madoka520.ae2intelligence.parts.PatternEditorHost}（有线 = 部件自身，
 * 无线 = 物品宿主），本包不认识无线类；
 * {@link io.github.madoka520.ae2intelligence.parts.PackagedAutoCompat}〔编码〕：封包合成机内部配方 →
 * 合成树候选（宿主解析树时并入，要引擎类型，所以和宿主放一起而不在 compat）。
 * <p>
 * C2S 载荷的服务端入口在 network 包的 SmartTreeHandlers（公共侧的最上层）。
 */
package io.github.madoka520.ae2intelligence.parts;

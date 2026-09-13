/**
 * AE2 部件本体与服务端载荷处理。
 * <p>
 * {@link io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal}〔编码〕
 * 继承 AE2 的样板编码终端部件：右键向客户端连发「打开界面 + 存储清单 + 当前树」；
 * 状态持久化在部件 NBT（目标/截断/黑名单/配方选择/可见深度，旧格式自动迁移），
 * 解析时与全局记忆/配置合并出"生效状态"。
 * <p>
 * {@link io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal}〔管理〕
 * 智能样板管理终端部件：样板总览/终端融合切换/样板缓存入口。
 * <p>
 * PatternBatchEncoder〔编码〕批量编码投放链；PartPatternEditor〔编码〕双击编辑预填与兜底；
 * SmartTreeHost〔共用〕两个部件的宿主基类。
 * <p>
 * {@link io.github.madoka520.ae2intelligence.parts.PartPatternEditor} 负责双击节点打开
 * 处理样板编辑时的预填与兜底；C2S 载荷的服务端入口在 network 包的 SmartTreeHandlers。
 */
package io.github.madoka520.ae2intelligence.parts;

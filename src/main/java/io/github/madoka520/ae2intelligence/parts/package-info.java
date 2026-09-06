/**
 * AE2 部件本体与服务端载荷处理。
 * <p>
 * {@link io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal}
 * 继承 AE2 的样板编码终端部件：右键向客户端连发「打开界面 + 存储清单 + 当前树」；
 * 状态持久化在部件 NBT（目标/截断/黑名单/配方选择/可见深度，旧格式自动迁移），
 * 解析时与全局记忆/配置合并出"生效状态"。
 * <p>
 * {@link io.github.madoka520.ae2intelligence.parts.SmartTreeHandlers} 是全部 C2S 载荷的
 * 服务端入口（统一骨架：定位部件 → 应用变更 → 重发整棵树）；
 * {@link io.github.madoka520.ae2intelligence.parts.PartPatternEditor} 负责双击节点打开
 * 处理样板编辑时的预填与兜底。
 */
package io.github.madoka520.ae2intelligence.parts;

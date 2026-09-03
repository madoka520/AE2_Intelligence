package io.github.madoka520.ae2intelligence.parts;

import appeng.api.parts.IPartItem;
import appeng.parts.encoding.PatternEncodingTerminalPart;

/**
 * 智能样板编码终端的部件本体。
 * <p>
 * 当前直接继承 AE2 的样板编码终端部件：可放置到线缆上、右键打开标准的
 * 样板编码界面，行为与原版一致。"智能"功能后续在此类上扩展。
 * 世界模型沿用 AE2 原版三态模型（off/on/有频道），与原版外观严格一致。
 */
public class PartSmartPatternEncodingTerminal extends PatternEncodingTerminalPart {

    public PartSmartPatternEncodingTerminal(IPartItem<?> partItem) {
        super(partItem);
    }
}

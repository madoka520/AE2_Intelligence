package io.github.madoka520.ae2intelligence.core;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

/** 模组日志：全模组共用这一个 logger（正常路径一律 debug，info 只许一次性初始化） */
public final class ModLog {

    public static final Logger LOGGER = LogUtils.getLogger();

    /** 工具类只放静态成员，禁止实例化 */
    private ModLog() {
    }
}

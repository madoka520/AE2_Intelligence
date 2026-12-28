package io.github.madoka520.ae2intelligence.wireless;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ae2wtlib 版本分流的回归测试：无线通用终端切换按钮在"带终端选择的版本"上打开选择
 * 小窗、在更早的版本上按之前的代码直接循环切换。分界 = 19.5.0（1.21.1 线各版本 jar
 * 实测：{@code AE2wtlibAPI.selectTerminal} / {@code SelectTerminalPacket} /
 * {@code TerminalSelectionButton} 自 19.5.0 起才有，19.4.1 没有）。
 */
class WutCyclingVersionTest {

    @Test
    void 分界是19_5_0_19_4算旧版_19_5起算新版() {
        assertFalse(WutCycling.atLeast(19, 4), "19.4.x 还没有终端选择（最后一个是 19.4.1）");
        assertTrue(WutCycling.atLeast(19, 5), "19.5.0 起自带选择小窗");
    }

    @Test
    void 旧版19_2_6和更早的都算旧版() {
        assertFalse(WutCycling.atLeast(19, 2), "19.2.6（dev 曾钉的旧版）：自家按钮直接切换");
        assertFalse(WutCycling.atLeast(19, 1), "19.1.x-beta");
        assertFalse(WutCycling.atLeast(19, 0));
    }

    @Test
    void 后续版本都算新版() {
        assertTrue(WutCycling.atLeast(19, 6), "19.6.1（她真实环境在用的新版）");
        assertTrue(WutCycling.atLeast(20, 0), "再往后的主版本号");
    }

    @Test
    void 版本号解析不出数字时兜底按新版() {
        // Maven ArtifactVersion 对解析不了的版本号回 0——开发期版本号可能是没展开的占位符，
        // 而开发期跑的一定是新代码
        assertTrue(WutCycling.atLeast(0, 0));
    }
}

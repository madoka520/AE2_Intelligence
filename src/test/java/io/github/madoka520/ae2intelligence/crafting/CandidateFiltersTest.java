package io.github.madoka520.ae2intelligence.crafting;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 倒空容器自指规则（S-59，§2.4d）的纯单元测试——不触 MC 运行时（注册表 / 流体能力），
 * 只锁"①能力特征 + ②结构特征"的判定表：哪些组合算倒空、哪些 MUST 不算。
 */
class CandidateFiltersTest {

    // ① 能力特征：流体容器倒空后剩下的容器 == 产物（水桶 → 桶、装着流体的储罐 → 空储罐）

    @Test
    void 能力特征_流体容器倒空后的容器是产物_算倒空() {
        // 水桶 → 桶：不同物品，没有合成剩余物也认得（靠流体能力倒一下）
        assertTrue(CandidateFilters.isEmptyingContainer(false, true, 1, 1, false, true));
    }

    @Test
    void 能力特征_第三方空罐形态_也算倒空() {
        // 输入倒空后变成第三种物品（既不是合成剩余物也不是同物品）：能力特征是唯一认得它的
        assertTrue(CandidateFilters.isEmptyingContainer(false, true, 1, 1, false, true));
        assertFalse(CandidateFilters.isEmptyingContainer(false, false, 1, 1, false, false));
    }

    // ② 结构特征 a：产物 = 输入的合成剩余物（经验瓶 → 玻璃瓶，不是流体容器）

    @Test
    void 结构特征_产物是输入的合成剩余物_算倒空() {
        assertTrue(CandidateFilters.isEmptyingContainer(false, false, 1, 1, true, false));
    }

    @Test
    void 结构特征_产物是合成剩余物时不限数量() {
        // "X → 3 个空瓶"这种多给容器的回收同样不是获得容器的途径
        assertTrue(CandidateFilters.isEmptyingContainer(false, false, 1, 3, true, false));
    }

    // ② 结构特征 b：产物 = 输入本身（储罐）——流体容器 + 不增产 两个限定 MUST 同时成立

    @Test
    void 同物品_流体容器_不增产_算倒空() {
        assertTrue(CandidateFilters.isEmptyingContainer(true, true, 1, 1, false, false));
    }

    @Test
    void 同物品_流体容器_增产_不算() {
        // "1 进 2 出"是增殖配方，是正当的获得途径
        assertFalse(CandidateFilters.isEmptyingContainer(true, true, 1, 2, false, false));
    }

    @Test
    void 同物品_不是流体容器_不算() {
        // 清空过滤器 / 模式切换这类"同物品进同物品出"的工具配方不在本规则内
        assertFalse(CandidateFilters.isEmptyingContainer(true, false, 1, 1, false, false));
    }

    // 普通配方恒不受影响

    @Test
    void 普通配方_任何特征都不满足_不算倒空() {
        assertFalse(CandidateFilters.isEmptyingContainer(false, false, 2, 1, false, false));
    }

    @Test
    void 同物品分支_不看剩余物与倒空结果() {
        // 同物品时判定只看"流体容器 + 不增产"，另外两个特征不参与（不会因它们为真而放宽）
        assertFalse(CandidateFilters.isEmptyingContainer(true, false, 1, 1, true, true));
        assertTrue(CandidateFilters.isEmptyingContainer(true, true, 2, 2, false, false));
    }
}

package io.github.madoka520.ae2intelligence.parts;

import appeng.api.networking.IGrid;
import io.github.madoka520.ae2intelligence.network.records.TerminalAnchor;
import io.github.madoka520.ae2intelligence.network.records.PatternDef;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * 样板管理会话宿主：管理侧处理器（SmartTreeHandlers 管理段）只认本接口。
 * 实现者两个（2026-12-07 无线自持改造）：有线 {@link PartSmartPatternAccessTerminal}
 * 部件实例（世界坐标锚）与无线物品自持会话（不要求网络里存在有线部件）。
 * 扫描/匹配/签名等纯逻辑统一在 {@link PatternGraphs}，两实现共享零复制。
 */
public interface ManagerTerminalSession {

    /** 会话锚（载荷回传用） */
    TerminalAnchor anchor();

    /** 会话所在维度 */
    Level level();

    /** 宿主可达的网格（不可达时 null） */
    @Nullable
    IGrid grid();

    /** 发送样板关系图（打开全量 / 轮询按查看者签名比对未变不重发） */
    void sendPatternGraph(ServerPlayer player, boolean refreshOnly);

    /** 双击样板节点 → 就地编辑该条已有样板（写回供应器原槽位，不耗空白样板） */
    void editExistingPattern(ServerPlayer player, PatternDef target, int index);

    /** 单击样板节点 → 取出该条样板到背包 */
    void takePattern(ServerPlayer player, PatternDef target, int index);

    /** 切换到某个样板管理终端（内置/融合清单校验 + 代开菜单） */
    void switchTerminal(ServerPlayer player, String terminalId);

    /**
     * 样板缓存入口的频道门禁：部件 = 主节点 isActive；无线 = 恒 true
     * （与树侧同款——缓存器箱子语义，链接成功即可开）
     */
    default boolean channelActive() {
        return true;
    }

    /** 玩家视角的可切换终端清单（内置 + 融合；无线实现只有背包随身融合） */
    List<String> switchableTerminalsFor(Player player);

    /** 该玩家当前是否处于"经万能终端打开"的会话（重开链路沿用按钮可见性） */
    boolean isViaWutSession(UUID player);
}

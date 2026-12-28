package io.github.madoka520.ae2intelligence.parts;

import appeng.api.networking.IGrid;
import io.github.madoka520.ae2intelligence.network.records.TerminalAnchor;
import io.github.madoka520.ae2intelligence.network.records.BatchEncodePatterns;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/**
 * 合成树会话宿主：处理器（SmartTreeHandlers 树侧）只认本接口，不区分锚点形态。
 * 实现者两个（2026-12-07 无线自持改造）：
 * <ul>
 * <li><b>有线</b>：{@link PartSmartPatternEncodingTerminal} 部件实例（世界坐标锚）；</li>
 * <li><b>无线</b>：{@code WirelessTerminalSessions.TreeSession}（物品自持会话——链接上
 * 网络即可用，<b>不要求网络里存在有线部件</b>；目标/黑名单随身存物品组件）。</li>
 * </ul>
 * 序列化/解析/存储收集等纯逻辑统一在 {@link TreeSerialization}，两实现共享零复制。
 */
public interface TreeTerminalSession extends SmartTreeHost {

    /** 会话锚（载荷回传用） */
    TerminalAnchor anchor();

    /** 会话所在维度（部件 = 自身维度；无线 = 玩家所在维度） */
    Level level();

    /** 当前合成树目标键（部件 NBT / 无线物品组件，持久随身） */
    @Nullable
    String targetKey();

    /** 设置目标键（实现负责持久化标记） */
    void setTargetKey(@Nullable String targetKey);

    /** 物品黑名单（可变集合——处理器直接增删后调 {@link #persist}；部件 NBT / 无线组件） */
    Set<Item> blacklist();

    /**
     * 截断镜像（可变）：权威在全局 {@code SmartTreeMemory}，此集合只是处理器同步写入的
     * 旧数据兜底镜像（无线实现为会话内集合——无线没有"旧部件数据"，恒不参与解析）
     */
    Set<Item> truncations();

    /** 配方选择镜像（同 {@link #truncations}，权威在全局记忆） */
    LinkedHashMap<Item, ResourceLocation> recipeSelections();

    /**
     * 手动加载的节点键（TREE_SPEC S-58 未加载节点）：左键未加载节点时处理器写入，
     * 解析时名单内的键不受自动深度与深度硬上限约束。会话级不落盘（内存集合），
     * 换目标清空
     */
    Set<String> expansions();

    /** 状态持久化（部件 = markForSave；无线 = 写定位堆物品组件） */
    void persist();

    /** 序列化当前树（行格式见 TreeData；纯逻辑在 TreeSerialization） */
    default String serializeTree() {
        return TreeSerialization.serialize(this);
    }

    /** 重解析目标并整树重发（超长由 SmartTreeNetwork 分块） */
    default void resendTree(ServerPlayer player) {
        io.github.madoka520.ae2intelligence.network.SmartTreeNetwork
                .sendTreeData(player, this.serializeTree());
    }

    /** 网络样板状态·供应器口径（批量编码判重用；显示口径见 TreeSerialization） */
    default io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver.PatternState buildPatternState(Level level) {
        return TreeSerialization.patternState(this.grid(), level, false);
    }

    /** 收集网络存储的全部物品（按名称排序，上限截断） */
    default List<ItemStack> collectStorage() {
        return TreeSerialization.collectStorage(this.grid());
    }

    /** 双击节点 → 打开处理样板编辑（预填/兜底逻辑见 PartPatternEditor） */
    void openPatternEditor(ServerPlayer player, String itemId, String recipeId, String materialSpec);

    /** 切换到原版样板编码终端界面（部件以自身为宿主；无线以物品为宿主） */
    void switchToVanillaEncoding(ServerPlayer player);

    /** 批量编码样板：编码投放后重发树 + 推送存储清单 */
    void batchEncodePatterns(ServerPlayer player, List<BatchEncodePatterns.Entry> entries);

    /**
     * 样板缓存入口的频道门禁：部件 = 主节点 isActive（有电+有频道）；无线 = 恒 true
     * （2026-10-14 用户定稿"缓存器箱子语义/离线也能开"的延伸——无线链接成功即可开，
     * 缓存器自身的 stillValid 由缓存器锚独立把关）
     */
    default boolean channelActive() {
        return true;
    }
}

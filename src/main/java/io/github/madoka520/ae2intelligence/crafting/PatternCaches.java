package io.github.madoka520.ae2intelligence.crafting;

import appeng.api.networking.IGrid;
import io.github.madoka520.ae2intelligence.parts.PartSmartPatternAccessTerminal;
import io.github.madoka520.ae2intelligence.parts.PartSmartPatternEncodingTerminal;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 样板缓存的<b>网络身份</b>解析（2026-09-19 用户定稿"不同网络分份 + 终端须有频道"）：
 * AE2 不提供公开的网络稳定 id（IGrid 无 id 访问器，javap 实证）——每个智能终端
 * 部件（编码/管理）在自家 NBT 存一个随机 UUID，<b>网络的缓存键 = 该网络上全部
 * 我方部件 UUID 的最小值</b>，收敛值回写到每个部件（拆掉"最小的那台"不换键；
 * AE2 量子网络桥同款思路——网络级持久身份住在成员的 NBT 里）。
 * <p>
 * 语义：同一网络的所有终端共享同一份缓存；两个不同网络各是各的；网络分裂/合并
 * 后按剩余成员的最小值重新收敛（分裂后不含最小成员的一侧会切到该侧最小成员的
 * 缓存——切侧内容不合并，孤儿数据留档无害）。
 */
public final class PatternCaches {

    /** 部件 NBT 的缓存网络 UUID 键（两个部件类共用） */
    public static final String TAG_UUID = "CacheUuid";

    /** 工具类只放静态成员，禁止实例化 */
    private PatternCaches() {
    }

    /**
     * 缓存网络身份的宿主契约：两台智能终端部件实现（uuid 住部件 NBT，setter 负责
     * 标脏宿主方块实体——AE2 部件 NBT 落盘走 host.markForSave）
     */
    public interface Anchor {
        /** 部件 NBT 里存的缓存网络 UUID（null = 从未参与收敛，首次访问时分配） */
        @Nullable
        UUID rawCacheUuid();

        /** 写回收敛后的 UUID（实现须 markForSave） */
        void setCacheUuid(UUID uuid);
    }

    /**
     * 解析部件所在网络的缓存键（带收敛）：收集网络上两台智能终端部件的 UUID，
     * 裁决出网络键后回写给所有成员——之后任意成员损坏/拆除，键都由幸存成员的
     * 共识维持。无电网（部件不在任何网络上，理论不可达——部件在电缆上必有节点）
     * 退回部件自身 UUID 兜底。
     * <p>
     * <b>裁决规则（2026-10-13 修复）：有数据的份优先</b>——候选键里谁的缓存非空谁赢，
     * 多个非空再取最小。纯"最小 UUID 收敛"有个设计缺陷：带着更小 UUID 的终端入网
     * （异网拆装过来/独立成网时期各自生成过）会把整网键拽走，旧键下已写的数据就地
     * 失联（实锤：批量编码写入编码终端键下的 27 条样板，管理终端入网后键被拽走，
     * 打开缓存只见空份）。数据优先让"写过数据的键"赢回归属，全空候选才退回最小值
     * （两网各自写过再连通的合流仍取最小，一侧数据留档无害）。收敛回写后全体成员
     * 键一致，后续裁决恒走"单候选"快速路径，不再逐键探测存档。
     */
    public static UUID networkKeyFor(Anchor anchor) {
        IGrid grid = ((appeng.api.parts.IPart) anchor).getGridNode().getGrid();
        if (grid == null) {
            return anchor.rawCacheUuid() != null ? anchor.rawCacheUuid()
                    : UUID.randomUUID();
        }
        java.util.List<Anchor> members = new java.util.ArrayList<>();
        collect(grid, PartSmartPatternAccessTerminal.class, members);
        collect(grid, PartSmartPatternEncodingTerminal.class, members);
        if (!members.contains(anchor)) {
            members.add(anchor);   // 刚放置还没进机器表（或查询竞态）：锚自己也算一员
        }
        // 候选 = 成员已持有的互异 UUID（升序；null 不参选——新成员入网随主）
        java.util.TreeSet<UUID> ids = new java.util.TreeSet<>();
        for (Anchor member : members) {
            UUID u = member.rawCacheUuid();
            if (u != null) {
                ids.add(u);
            }
        }
        UUID min;
        if (ids.isEmpty()) {
            min = UUID.randomUUID();   // 全新网络：任何成员都没参与过
        } else if (ids.size() == 1) {
            min = ids.first();   // 已收敛的稳态（常态）：唯一候选，零探测
        } else {
            min = ids.first();   // 全空兜底 = 最小（老行为）
            var node = ((appeng.api.parts.IPart) anchor).getGridNode();
            var server = node.getLevel() != null ? node.getLevel().getServer() : null;
            if (server != null) {
                for (UUID u : ids) {
                    if (PatternCacheData.hasStoredData(server, u)) {
                        min = u;   // 非空份里最小的赢回网络键
                        break;
                    }
                }
            }
        }
        for (Anchor member : members) {
            UUID u = member.rawCacheUuid();
            if (u == null || !u.equals(min)) {
                member.setCacheUuid(min);   // 收敛回写（含新生成时全员落盘）
            }
        }
        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.debug("[缓存分份] 锚={} 成员数={} 候选={} 裁决={}",
                ((appeng.api.parts.IPart) anchor).getClass().getSimpleName(), members.size(), ids, min);
        return min;
    }

    /** 网络上某类部件里实现了 Anchor 的成员。
     *  <p>AE2 源码事实（GridHelper#owner javadoc / AEBasePart#createMainNode / Grid#add）：
     *  部件网格节点的 owner 就是<b>部件自身</b>（{@code createManagedNode(this)}），
     *  <b>不是</b>宿主方块实体；Grid 按 owner 的<b>精确类</b>建索引，getMachineNodes
     *  即精确类查找——本遍历拿到的 owner 直接就是 partClass 的实例，转 Anchor 即得。
     *  <p>旧版误判 owner 为 IPartHost 走"扫六面对号"，instanceof 恒假 → <b>收集恒空</b> →
     *  分份键从未跨终端收敛（每台终端各自铸钥匙、各看各的缓存；批量编码写的份，
     *  管理终端永远读不到）——2026-10-13 用户实锤"先放终端再生成样板，管理终端
     *  缓存仍空"破案。 */
    private static <P> void collect(IGrid grid, Class<P> partClass, java.util.List<Anchor> out) {
        for (var node : grid.getMachineNodes(partClass)) {
            if (node.getOwner() instanceof Anchor anchor && partClass.isInstance(anchor)) {
                out.add(anchor);
            }
        }
    }

    /**
     * 取部件所在网络的缓存（分份键 = {@link #networkKeyFor}；旧全局缓存整体迁移进
     * 第一个打开它的网络——迁移只做一次，此后旧键永不再读）
     */
    public static PatternCacheData cacheFor(Anchor anchor) {
        var node = ((appeng.api.parts.IPart) anchor).getGridNode();
        Level level = node.getLevel();
        if (level == null || level.getServer() == null) {
            throw new IllegalStateException("缓存访问需要服务端上下文");
        }
        return PatternCacheData.getFor(level.getServer(), networkKeyFor(anchor));
    }

    /**
     * 解析旧"网络分份"缓存（2026-10-13 缓存实体化后<b>仅供迁移</b>）：取网上任一
     * 智能终端做锚走 {@link #cacheFor}（触发键收敛与数据优先裁决——有数据的旧键赢），
     * 供样板缓存器方块一次性导入存量。网上没有终端时返回 null（旧键无法归属，
     * 存量留档无害）。
     */
    @javax.annotation.Nullable
    public static PatternCacheData legacyDataFor(IGrid grid) {
        java.util.List<Anchor> members = new java.util.ArrayList<>();
        collect(grid, PartSmartPatternAccessTerminal.class, members);
        collect(grid, PartSmartPatternEncodingTerminal.class, members);
        if (members.isEmpty()) {
            return null;
        }
        var node = ((appeng.api.parts.IPart) members.get(0)).getGridNode();
        if (node.getLevel() == null || node.getLevel().getServer() == null) {
            return null;
        }
        return cacheFor(members.get(0));
    }
}

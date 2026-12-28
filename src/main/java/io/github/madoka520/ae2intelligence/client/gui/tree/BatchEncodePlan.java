package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.client.gui.tree.records.NodeKind;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData;
import io.github.madoka520.ae2intelligence.client.ui.widget.TreeGraph;
import io.github.madoka520.ae2intelligence.core.ModLog;
import io.github.madoka520.ae2intelligence.network.records.BatchEncodePatterns;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * 批量编码的客户端计划（纯计算：不发包、不提示）：数闸门、挑待编码条目。
 * 聊天栏提示、空白样板预检与分包发送留在 SmartTreeScreen.onBatchEncode。
 *
 * @param unselected 未选分支的多配方物品/材料名（非空 = 整批拒绝，一条都不发）
 * @param entries    待编码条目（物品 id 或自描述材料键、配方 id、机器清单；128 条一包由调用方切）
 */
public record BatchEncodePlan(List<String> unselected, List<BatchEncodePatterns.Entry> entries) {

    /** 树上的未加载节点数（S-58）：按展示条目数——S-52 分页收起的分支本就不在计划里，不计 */
    public static int countUnloaded(List<TreeGraph.Seed<SmartNodeData>> seeds) {
        int unloaded = 0;
        for (var seed : seeds) {
            if (seed.data().kind() == NodeKind.UNLOADED) {
                unloaded++;
            }
        }
        return unloaded;
    }

    /** 按展示条目组计划：跳过不可编码的条目，多配方未选分支的记进 unselected（判定与排障日志见方法体内注释） */
    public static BatchEncodePlan of(List<TreeGraph.Seed<SmartNodeData>> seeds) {
        var entries = new ArrayList<BatchEncodePatterns.Entry>();
        var seen = new java.util.HashSet<String>();
        var unselected = new ArrayList<String>();
        // 遍历展示条目（seeds）而非原始行（rows）：条目表经 S-52 分页过滤后与行表**不同长**，
        // 用行下标去取条目必错位——要么越界崩溃、要么静默读错行的数据（2026-10-12 用户实锤
        // "没有样板时点生成样板崩溃"：无样板大树分支多、分页生效，778 长条目表取下标 788 越界）。
        // 条目即玩家当前所见（分页收起的分支本就不在计划里），机器槽/样板覆盖等增强数据齐备
        for (int i = 0; i < seeds.size(); i++) {
            var data = seeds.get(i).data();
            if ("r".equals(data.fn()) || "x".equals(data.fn())
                    || (!data.label().isEmpty() && !data.machines().isEmpty())) {
                continue;   // 函数引用 / 展开节点（S-52 伪节点不可编码）/ 机器行（机器行物品是占位空气，只作下面物品行的配方与机器提示来源）
            }
            // 材料配方（化学品/流体输出）与物品同构参与批量：单配方/已选直接编，
            // 多配方未选走同一闸门；Entry.itemId 用自描述材料键（服务端按键空间路由），
            // 真实需求量由服务端从配方定义读取（客户端不传）
            var materialSpec = data.material().isEmpty() ? null
                    : io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.parse(data.material());
            if (!data.material().isEmpty() && materialSpec == null) {
                continue;   // 材料规格解析失败：按不可编码处理
            }
            // 绿节点（已有样板，含缓存器口径）不在此预筛——服务端是唯一裁决方
            // （covered 供应器口径跳过 / 缓存命中走部署链），客户端筛会把缓存部署饿死
            // （2026-10-18 缓存样板也变绿后两口径在客户端不可分，统一交服务端报告跳过原因）
            // 未指定的配方（多配方物品/材料未选分支）：拒绝整个批量——数 depth+1 机器行的分支数
            if (data.recipeId() == null) {
                // 扫完整棵子树数 depth+1 的机器行（分支 DFS 交错——分支1→材料→分支2→材料…，
                // 在首个更深行就停的话永远只数到 1 个分支，闸门失效的根因）；
                // 分页视图下只数得见可见机器行（min(分支数, BRANCH_PAGE=5)），阈值 >1 判定不受影响
                int branches = 0;
                for (int j = i + 1; j < seeds.size()
                        && seeds.get(j).depth() > seeds.get(i).depth(); j++) {
                    if (seeds.get(j).depth() == seeds.get(i).depth() + 1
                            && !seeds.get(j).data().machines().isEmpty()) {
                        branches++;
                    }
                }
                if (branches > 1) {
                    // 材料节点用键空间描述符的本地化标题（裸 id 如 mekanism:hydrogen 对玩家不友好）
                    unselected.add(materialSpec != null
                            ? io.github.madoka520.ae2intelligence.client.gui.browser.MaterialKinds
                                    .of(materialSpec.kind()).title(materialSpec, data.label()).getString()
                            : data.stack().getHoverName().getString());
                    continue;
                }
                // 排障：闸门放行/拦截的判定依据（多配方未选却放行时看 branches 数与行形态）
                ModLog.LOGGER.debug("[批量闸门] {} recipeId={} 分支数={} 判定={}",
                        materialSpec != null ? materialSpec.truncationKey()
                                : data.stack().getHoverName().getString(),
                        data.recipeId(), branches, branches > 1 ? "拦截" : "放行");
            }
            String recipeId = data.recipeId() == null ? null : data.recipeId().toString();
            // 机器清单 = 子机器行（depth+1）携带的全部机器槽图标（选中/首选排首位——
            // 服务端按序匹配贴机器供应器；2026-10-18 用户定稿"没有首选机器时自动放入
            // 列表里其它机器"，同一条配方这些机器都能执行）
            var machineItems = new ArrayList<String>();
            if (i + 1 < seeds.size() && seeds.get(i + 1).depth() == seeds.get(i).depth() + 1
                    && !seeds.get(i + 1).data().machines().isEmpty()) {
                var machineRow = seeds.get(i + 1).data();
                if (recipeId == null && machineRow.recipeId() != null) {
                    recipeId = machineRow.recipeId().toString();
                }
                var slots = machineRow.machines();
                if (slots != null && !slots.isEmpty()) {
                    var pick = slots.stream().filter(s -> s.selected()).findFirst().orElse(slots.get(0));
                    if (pick != null && !pick.icon().isEmpty()) {
                        machineItems.add(BuiltInRegistries.ITEM.getKey(pick.icon().getItem()).toString());
                    }
                    for (var slot : slots) {
                        if (slot != pick && !slot.icon().isEmpty()) {
                            machineItems.add(BuiltInRegistries.ITEM.getKey(slot.icon().getItem()).toString());
                        }
                    }
                }
            }
            if (recipeId == null) {
                continue;   // 原料/截断/环：没有可编码配方
            }
            // 物品行 → 物品 id；材料行 → 自描述材料键（"键空间:id"，服务端按形态路由到材料配方编码）
            var itemId = materialSpec != null ? materialSpec.truncationKey()
                    : BuiltInRegistries.ITEM.getKey(data.stack().getItem()).toString();
            if (!seen.add(itemId)) {
                continue;
            }
            entries.add(new BatchEncodePatterns.Entry(itemId, recipeId, machineItems));
        }
        return new BatchEncodePlan(unselected, entries);
    }
}

package io.github.madoka520.ae2intelligence.client.gui.browser;

import io.github.madoka520.ae2intelligence.crafting.TreeData;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.LinkedHashSet;
import java.util.List;

/**
 * 收割编排（查看器无关）：树更新后按需收割——树上出现"无配方/无材料"节点时，
 * 从当前查看器（{@link RecipeBrowsers}，EMI/JEI）收割任意模组机器配方发给服务端重解析，
 * 最多 3 轮直到收敛（树展开可能暴露新的未解析物品）。
 * <p>
 * 未解析判定必须看子行的结构，不能只看本行字段（历史教训：物品行自身永远不带摘要，
 * 曾把所有已解析物品都误判进收割名单，收割全覆盖后每条配方都被收割出重复候选，机器行双份）。
 */
public final class TreeHarvest {

    /** 工具类只放静态成员，禁止实例化 */
    private TreeHarvest() {
    }

    /** 收割轮数上限（防未收敛循环）与当前根目标（变化时重置轮数）；静态状态：单屏幕场景足够 */
    private static final int MAX_ROUNDS = 3;
    private static int harvestRounds = 0;
    private static String lastHarvestRoot = "";

    /** 树数据到达后调用：按需收割外部配方并发给服务端重解析（见类注释） */
    public static void harvestAndSend(BlockPos pos, Direction side, List<TreeData.Row> rows,
                                      java.util.Map<String, String> recipeSelections) {
        String rootId = rows.isEmpty() ? ""
                : BuiltInRegistries.ITEM.getKey(rows.get(0).stack().getItem()).toString();
        if (!rootId.equals(lastHarvestRoot)) {
            lastHarvestRoot = rootId;
            harvestRounds = 0;
        }
        if (harvestRounds >= MAX_ROUNDS || !RecipeBrowsers.available()) {
            return;
        }
        // 收集未解析物品（判定必须看子行的结构，不能只看本行字段）：
        // 1) 原料叶子：无配方、无任何子行（截断/环/黑名单/多配方 hub 除外——hub 有配方节点子行）；
        // 2) 配方已定但提不出材料：配方/方式子行的材料摘要为空。
        // （物品行自身永远不带摘要——此前把所有已解析物品都误判进收割名单，
        //  收割全覆盖后每条配方都被收割出重复候选，机器行出现双份）
        var unresolved = new LinkedHashSet<Item>();
        var unresolvedChemicals = new LinkedHashSet<String>();
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (!row.label().isEmpty()) {
                // 材料行（label=键 是展示层门控）：没有机器行子行 = 还没上溯展开，
                // 收割它的生产配方（溶解室/洗矿机…），下一轮树会展开成完整材料链。
                // 是否有可上溯的配方源由键空间描述符声明（化学品 true，流体暂无）
                if (!row.material().isEmpty()) {
                    var spec = io.github.madoka520.ae2intelligence.crafting.MaterialSpec.parse(row.material());
                    if (spec != null && io.github.madoka520.ae2intelligence.client.gui.MaterialKinds
                            .of(spec.kind()).harvestUpstream()) {
                        var next = i + 1 < rows.size() ? rows.get(i + 1) : null;
                        boolean hasMethodChild = next != null && next.depth() == row.depth() + 1
                                && !next.label().isEmpty();
                        if (!hasMethodChild) {
                            unresolvedChemicals.add(spec.id());
                        }
                    }
                    continue;
                }
                // 方法行材料摘要为空 → 其父物品（DFS 序的上一行）需要收割补材料。
                // 典型场景：Mekanism 机器配方在原版索引里提不出材料（getIngredients 空），
                // 解析出"有机器无材料"的方法行——hub 与单组两种形态都要覆盖，
                // 查看器里的同款配方带真实材料，收割回来即被采用（hasReal 淘汰空材料候选）
                if (row.recipeId() != null && row.inputsSummary().isEmpty() && i > 0) {
                    unresolved.add(rows.get(i - 1).stack().getItem());
                }
                continue;
            }
            var next = i + 1 < rows.size() ? rows.get(i + 1) : null;
            boolean hasMethodChild = next != null && next.depth() == row.depth() + 1 && !next.label().isEmpty();
            if (row.recipeId() == null) {
                if (!row.truncated() && !row.cycle() && !row.blacklisted() && !hasMethodChild) {
                    unresolved.add(row.stack().getItem());
                }
            } else if (hasMethodChild && next.inputsSummary().isEmpty()) {
                unresolved.add(row.stack().getItem());
            } else if (!row.processing() && !row.truncated() && !row.cycle() && !row.blacklisted()) {
                // 3) 仅以合成配方解析的物品：机器配方（粉碎机/熔炼…）在查看器里存在但
                // 原版索引提不出材料被丢弃，合成配方有材料又让上面的收割判定不触发——
                // 主动收割，机器行与合成分支并列进树（Mekanism 家族物品的典型形态）。
                // 选择锁定的物品也收割（配方先进暂存，玩家解锁选择时分支即刻可用）；
                // 重复收割由服务端稳定键去重挡住（新增 0 条不重发，无级联）
                unresolved.add(row.stack().getItem());
            }
        }
        boolean sent = false;
        if (!unresolved.isEmpty()) {
            var defs = RecipeBrowsers.harvest(unresolved);
            if (!defs.isEmpty()) {
                harvestRounds++;
                PacketDistributor.sendToServer(new SmartTreeNetwork.ExternalRecipes(pos, side, defs));
                sent = true;
            }
        }
        if (!unresolvedChemicals.isEmpty()) {
            var chemicalDefs = RecipeBrowsers.get().harvestChemicals(unresolvedChemicals);
            if (!chemicalDefs.isEmpty()) {
                if (!sent) {
                    harvestRounds++;
                }
                PacketDistributor.sendToServer(new SmartTreeNetwork.ChemicalRecipes(pos, side, chemicalDefs));
            }
        }
    }
}

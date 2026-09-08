package io.github.madoka520.ae2intelligence.client.gui.browser;

import io.github.madoka520.ae2intelligence.crafting.ChemRecipeIds;
import io.github.madoka520.ae2intelligence.crafting.TreeData;
import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

import java.util.LinkedHashSet;
import java.util.List;

/**
 * 收割编排（查看器无关）：树更新后按需收割——树上出现"无配方/无材料"节点时，
 * 从当前查看器（{@link RecipeBrowsers}，EMI/JEI）收割任意模组机器配方发给服务端重解析，
 * 最多 3 轮直到收敛（树展开可能暴露新的未解析物品）。
 * <p>
 * 未解析判定必须看子行的结构，不能只看本行字段（历史教训：物品行自身永远不带摘要，
 * 曾把所有已解析物品都误判进收割名单，收割全覆盖后每条配方都被收割出重复候选，机器行双份）。
 * <p>
 * 轮次上限必须显著大于树的深度/2：每轮合并只让"当轮的空行"长出材料，下一棵树才暴露
 * 更深一层的空行（每轮约向下解析 2 层）。深树（铜链到 15 层）需要 7~8 轮才收敛，
 * 上限 3 会在碎屑/更深节点刚暴露时掐死级联（用户实测卡在"机器行无材料"）。
 */
public final class TreeHarvest {

    /** 工具类只放静态成员，禁止实例化 */
    private TreeHarvest() {
    }

    /** 按<b>深度回溯</b>找方法行的直接父物品行（深度 d-1 的最近前置非 label 行；DFS 保证即父行） */
    @Nullable
    private static Item parentItemRow(List<TreeData.Row> rows, int index, int depth) {
        if (depth <= 0) {
            return null;
        }
        for (int j = index - 1; j >= 0; j--) {
            var back = rows.get(j);
            if (back.depth() < depth - 1) {
                return null;   // 越过父层仍未找到：结构异常，放弃
            }
            if (back.depth() == depth - 1 && back.label().isEmpty()) {
                return back.stack().getItem();
            }
        }
        return null;
    }

    /** 收割轮数上限（防未收敛循环）与当前根目标（变化时重置轮数）；静态状态：单屏幕场景足够 */
    private static final int MAX_ROUNDS = 16;
    private static int harvestRounds = 0;
    private static String lastHarvestRoot = "";

    /**
     * 树数据到达后调用：按需收割外部配方并发给服务端重解析（见类注释）。
     *
     * @return 是否派发了收割（true = 服务端还会因合并重发一次树，收割级联进行中）
     */
    public static boolean harvestAndSend(BlockPos pos, Direction side, List<TreeData.Row> rows,
                                         java.util.Map<String, String> recipeSelections) {
        String rootId = rows.isEmpty() ? ""
                : BuiltInRegistries.ITEM.getKey(rows.get(0).stack().getItem()).toString();
        if (!rootId.equals(lastHarvestRoot)) {
            lastHarvestRoot = rootId;
            harvestRounds = 0;
        }
        if (harvestRounds >= MAX_ROUNDS) {
            io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.info(
                    "[收割] 轮次已达上限({})，本棵树停止收割（若仍有空机器行属于收割不完整）", MAX_ROUNDS);
            return false;
        }
        if (!RecipeBrowsers.available()) {
            return false;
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
                    if (spec != null && MaterialKinds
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
                // 方法行材料摘要为空 → 其父物品需要收割补材料。
                // 典型场景：Mekanism 机器配方在原版索引里提不出材料（getIngredients 空），
                // 解析出"有机器无材料"的方法行——查看器里的同款配方带真实材料，
                // 收割回来即被采用（hasReal 淘汰空材料候选）。
                // 例外：化学品配方行（ae2intelligence:chem/…）的输入是流体/化学品叶子，
                // 不进物品摘要——摘要为空是正常形态；且其父行是材料节点不是物品行，
                // 深度回溯会收割到无关物品，白烧轮次。
                // 父物品 = 按<b>深度回溯</b>的直接父行（DFS 序上一行在 hub 多组形态下
                // 是前一组的最后一个材料/机器图标——历史缺陷，第 2+ 组永远收不到链）
                if (row.recipeId() != null && row.inputsSummary().isEmpty()
                        && !ChemRecipeIds.is(row.recipeId())) {
                    var parent = parentItemRow(rows, i, row.depth());
                    if (parent != null) {
                        io.github.madoka520.ae2intelligence.AE2Intelligence.LOGGER.info(
                                "[收割] 形态2: {} 的机器行无材料，收割其配方", parent.getDefaultInstance().getHoverName().getString());
                        unresolved.add(parent);
                    }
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
                sent = true;
            }
        }
        return sent;
    }
}

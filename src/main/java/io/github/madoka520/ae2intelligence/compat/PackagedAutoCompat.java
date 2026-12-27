package io.github.madoka520.ae2intelligence.compat;

import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PackagedAuto（封包合成）/ PackagedAvaritia（封包无尽贪婪）可选联动
 * （2026-10-22 用户定稿"兼容一下封包无尽贪婪，检测到其提供的配方"）：把玩家在
 * 打包体系里配置的配方并入树。
 * <p>
 * <b>为什么需要联动</b>：封包系的配方<b>不在配方管理器里</b>——玩家在编码器
 * （Encoder）里配置，配方存机器/持有器物品的 NBT（{@code IPackageRecipeInfo} 列表）。
 * 原版索引看不到；查看器侧仅 JEI 分类（EMI 无）。注：其<b>样板</b>若在网络样板容器里，
 * 产物经 AE2 合成服务 craftables 与本模组绿点同口径可见（2026-10-22 用户问答澄清）——
 * 本联动补的是<b>配方分支</b>（材料→产物树路径），两者互补。
 * <p>
 * <b>数据源</b>：扫描网络上全部封包系机器（类名前缀 {@code thelm.packaged}——
 * 同时覆盖本体与无尽贪婪等附属）中的<b>编码器</b>（{@code EncoderBlockEntity} 的公开
 * 字段 {@code patternItemHandlers[].recipeInfo}——当前装载的全部配方）。附属（如封包
 * 无尽贪婪）的配方类型同样经同一编码器装载，扫描天然覆盖。机器在场即生效；按内容键
 * 去重。packagedauto 不在场时恒空（Holder 隔离）。
 * <p>
 * 并入位置 = 编码终端部件的 {@code externalRecipes()} 视图合并——树解析（检测）、
 * 配方组计数（闸门口径）、编码反查（双击/批量）三处共用。分类 = 封包合成自家 JEI 分类
 * id（JEI 侧可解析出真名/图标；EMI 侧走 {@code packagedauto:crafter} 兜底图标，见
 * RecipeSource 候选构造）。
 */
public final class PackagedAutoCompat {

    /** 工具类只放静态成员，禁止实例化 */
    private PackagedAutoCompat() {
    }

    /** packagedauto 是否在场（附属随本体，本体不在附属不可用） */
    public static boolean enabled() {
        return net.minecraftforge.fml.ModList.get().isLoaded("packagedauto");
    }

    /** 网络上封包系编码器当前装载的配方（按产物物品分组；无 = 空表） */
    public static Map<Item, List<RecipeTreeResolver.ExternalRecipe>> recipes(
            appeng.api.networking.IGrid grid) {
        if (!enabled() || grid == null) {
            return Map.of();
        }
        return Holder.recipes(grid);
    }

    /**
     * 探针（/ae2int probe，2026-10-22 排障"无尽封包装样板全部检测不到"）：逐环报告
     * 虚拟样板链路——AE 解包机的节点活性/装载配方数/暴露样板数 + 其网络的
     * craftables 总数与目标物品是否在内。返回 null = packagedauto 不在场。
     */
    @Nullable
    public static java.util.List<String> probe(net.minecraft.world.level.Level level,
                                               net.minecraft.core.BlockPos center,
                                               net.minecraft.world.item.Item target) {
        if (!enabled() || level == null || level.isClientSide()) {
            return null;
        }
        return Holder.probe(level, center, target);
    }

    /** 类加载隔离层：packagedauto 缺库时本嵌套类不被加载（对齐 MegaCompatibility 范式） */
    private static final class Holder {

        static Map<Item, List<RecipeTreeResolver.ExternalRecipe>> recipes(
                appeng.api.networking.IGrid grid) {
            var out = new HashMap<Item, List<RecipeTreeResolver.ExternalRecipe>>();
            var seen = new HashSet<String>();
            for (Class<?> machineClass : grid.getMachineClasses()) {
                if (!machineClass.getName().startsWith("thelm.packaged")) {
                    continue;   // 封包系机器（本体 + 各附属同前缀）
                }
                for (var machine : grid.getMachines(machineClass)) {
                    if (!(machine instanceof thelm.packagedauto.block.entity.EncoderBlockEntity encoder)) {
                        continue;
                    }
                    for (var handler : encoder.patternItemHandlers) {
                        var info = handler.recipeInfo;
                        if (info == null || !info.isValid()) {
                            continue;
                        }
                        collect(info, out, seen);
                    }
                }
            }
            return out;
        }

        static java.util.List<String> probe(net.minecraft.world.level.Level level,
                                            net.minecraft.core.BlockPos center,
                                            net.minecraft.world.item.Item target) {
            var out = new java.util.ArrayList<String>();
            appeng.api.networking.IGrid grid = null;
            int unpackagers = 0;
            int encoders = 0;
            // 扫指令源周围 8 区块半径(覆盖玩家基地的机器布置;1.21.1 Level 无全量 BE 列表)
            int cChunkX = center.getX() >> 4;
            int cChunkZ = center.getZ() >> 4;
            for (int cx = cChunkX - 8; cx <= cChunkX + 8; cx++) {
                for (int cz = cChunkZ - 8; cz <= cChunkZ + 8; cz++) {
                    if (!level.hasChunk(cx, cz)) {
                        continue;
                    }
                    for (var be : level.getChunk(cx, cz).getBlockEntities().values()) {
                        if (be instanceof thelm.packagedauto.integration.appeng.blockentity.AEUnpackagerBlockEntity unpackager) {
                            unpackagers++;
                            var node = unpackager.getMainNode();
                            out.add("AE解包机#" + unpackagers + " @" + be.getBlockPos().toShortString()
                                    + " 节点=" + (node.isReady() ? "就绪" : "未就绪")
                                    + (node.getNode() != null && node.getNode().isActive()
                                            ? "在线" : "[离线]")
                                    + " 装载配方=" + unpackager.recipeList.size()
                                    + " 暴露样板=" + unpackager.getAvailablePatterns().size());
                            if (grid == null && node.getNode() != null) {
                                grid = node.getNode().getGrid();
                            }
                        } else if (be instanceof thelm.packagedauto.block.entity.EncoderBlockEntity) {
                            encoders++;
                        }
                    }
                }
            }
            out.add(0, "封包系机器: AE解包机×" + unpackagers + " 编码器×" + encoders);
            if (grid == null) {
                out.add("未找到可用的封包系网络节点");
                return out;
            }
            var craftables = grid.getCraftingService()
                    .getCraftables(k -> true);
            var targetKey = appeng.api.stacks.AEItemKey.of(new net.minecraft.world.item.ItemStack(target));
            boolean hit = craftables.contains(targetKey);
            out.add("网络craftables总数=" + craftables.size()
                    + " 目标[" + BuiltInRegistries.ITEM.getKey(target) + "]" + (hit ? "[在内]" : "[不在内]"));
            return out;
        }

        /** 一条封包配方 → 外部候选（输入按格数语义展开单件，与收割侧同口径） */
        private static void collect(thelm.packagedauto.api.IPackageRecipeInfo info,
                                    Map<Item, List<RecipeTreeResolver.ExternalRecipe>> out,
                                    Set<String> seen) {
            ItemStack primary = null;
            for (var candidate : info.getOutputs()) {
                if (!candidate.isEmpty()) {
                    primary = candidate;
                    break;
                }
            }
            if (primary == null || primary.isEmpty() || primary.getItem() == Items.AIR) {
                return;
            }
            Item outputItem = primary.getItem();
            var inputs = new ArrayList<ItemStack>();
            for (var in : info.getInputs()) {
                if (in.isEmpty()) {
                    continue;
                }
                for (int k = 0; k < Math.max(1, Math.min(64, in.getCount())); k++) {
                    inputs.add(new ItemStack(in.getItem()));
                }
            }
            // 内容键去重：同一配方装载在多台编码器只算一份
            var ids = new ArrayList<String>();
            for (var in : inputs) {
                ids.add(BuiltInRegistries.ITEM.getKey(in.getItem()).toString());
            }
            ids.sort(String::compareTo);
            String key = String.join("+", ids) + ">" + primary.getCount() + "x"
                    + BuiltInRegistries.ITEM.getKey(outputItem);
            if (!seen.add(key)) {
                return;
            }
            out.computeIfAbsent(outputItem, i -> new ArrayList<>())
                    .add(new RecipeTreeResolver.ExternalRecipe(
                            BuiltInRegistries.ITEM.getKey(outputItem).toString(),
                            Math.max(1, primary.getCount()), inputs,
                            "packagedauto:package_recipe", List.of(), List.of()));
        }
    }
}

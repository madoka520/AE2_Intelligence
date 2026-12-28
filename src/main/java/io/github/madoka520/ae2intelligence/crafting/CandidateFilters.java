package io.github.madoka520.ae2intelligence.crafting;

import java.util.HashSet;
import java.util.List;

import static io.github.madoka520.ae2intelligence.crafting.RecipeSource.EXTERNAL_NAMESPACE;
import static io.github.madoka520.ae2intelligence.crafting.RecipeSource.dedupeKey;

/**
 * 候选<b>剔除 / 去重</b>规则的唯一入口（顺序即规范）。{@link RecipeSource#candidates} 只管收集
 * （原版索引 + 收割条目 → 原始候选），收集完一律交给这里。两步顺序 MUST 不变：
 * <ol>
 *   <li>空候选过滤（整表，§8 hasReal 三类材料一起判）；</li>
 *   <li>外部配方同源去重（整表，§8 两条排除线）——必须最后：它拿幸存的原版候选的键去比对。</li>
 * </ol>
 * <b>加一条规则 = 在 {@link #apply} 里加一步</b>（各自一个小方法 + 规范条目），NEVER 回
 * candidates() 内联。本类由 candidates() 内联的两段规则原样抽出（行为零变更）——
 * 此前规则挤在一条近百行的方法里，先后顺序只靠注释交代。
 */


    private CandidateFilters() {
    }

    /** 收集完的原始候选 → 剔除/去重后的候选（原地修改并返回同一个列表） */
    static List<Candidate> apply(List<Candidate> raw) {
        dropEmptyCandidates(raw);              // 1. 空候选过滤
        dropExternalDuplicates(raw);           // 2. 外部同源去重
        return raw;
    }

    // ---------- 1. 空候选过滤（§8） ----------

    private static void dropEmptyCandidates(List<Candidate> candidates) {
        // 只要存在提得出材料的候选（物品/流体/化学品任一），就丢弃全空的条目
        // （不规范实现的模组配方 getIngredients 为空，留着只会成为树上的死分支）。
        // 注意"有材料"必须三类一起判：化学结晶器这类配方只有浆液（化学品）输入、
        // 一个物品都没有——只看物品会让原版空候选挤掉带浆液信息的外部候选
        // （铀晶体树丢失纯净铀浆液、样板填不进浆液的根因）
        boolean hasReal = candidates.stream().anyMatch(c -> !c.inputs().isEmpty()
                || c.fluid() != null || !c.materials().isEmpty());
        if (hasReal) {
            candidates.removeIf(c -> c.inputs().isEmpty() && c.materials().isEmpty());
        }
    }

    // ---------- 2. 外部配方同源去重（§8） ----------

    private static void dropExternalDuplicates(List<Candidate> candidates) {
        // 外部配方只补缺口，两条排除线：
        // ①同源副本：与原版候选同 dedupeKey 且分类 id == 原版配方类型 id（真配方的
        //   typeUid 装配方类型 id、收割条目装查看器分类 id，同一条配方两处登记的 id
        //   相同）的收割条目剔除——否则同一条配方会在机器行出现两个入口（真配方 id +
        //   收割合成 id，如 AE2 压印器配方被 EMI 收割后与原版索引并列）。
        //   **只比材料+产物的一刀切版本会误杀跨模组真机器**（2026-10-18 用户实锤
        //   "福鲁伊克斯石英磨粉只检测到 AE 系机器"）：磨粉场景全模组圈材料产物高度
        //   雷同，Mek 富集仓（mekanism:enriching）与 AE2 压印器（ae2:inscriber）撞键
        //   但分类对不上——那是另一台机器，必须保留并入同材料分组（methodNode 机器
        //   并列，熔炼+高炉同款机制）。
        // ②合成配方行恒唯一机器（S-45）：存在同键的真实**合成**候选时，该键的一切
        //   外部条目剔除——工作台人人都有，材料相同的机器版配方（扩展装配器等）并进
        //   合成行只会造成"工作台类型却多台机器"（2026-10-18 用户重申 S-45；
        //   同源判定收紧后这些条目从一刀切挡板里漏了进来，此线补上）。仅合成行如此：
        //   机器配方行的跨模组机器照常保留（①线的产出）
        var realKeyTypes = new HashSet<String>();
        var craftingKeys = new HashSet<String>();
        for (Candidate c : candidates) {
            if (!c.inputs().isEmpty() && !EXTERNAL_NAMESPACE.equals(c.recipeId().getNamespace())) {
                if (!c.typeUid().isEmpty()) {
                    realKeyTypes.add(dedupeKey(c) + "@" + c.typeUid());
                }
                if (c.crafting()) {
                    craftingKeys.add(dedupeKey(c));
                }
            }
        }
        if (!realKeyTypes.isEmpty() || !craftingKeys.isEmpty()) {
            candidates.removeIf(c -> {
                if (!EXTERNAL_NAMESPACE.equals(c.recipeId().getNamespace())) {
                    return false;
                }
                if (craftingKeys.contains(dedupeKey(c))) {
                    return true;   // 合成配方行：外部机器条目不进（S-45）
                }
                return !c.typeUid().isEmpty()
                        && realKeyTypes.contains(dedupeKey(c) + "@" + c.typeUid());
            });
        }
    }
}

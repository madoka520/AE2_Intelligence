package io.github.madoka520.ae2intelligence.crafting;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 智能合成树的全局缓存记忆（世界级存档数据）：
 * 玩家对某物品指定的配方、设置的截断，跨终端、跨会话共享——
 * 在一台终端上做过的决定，其它终端（包括新放置的）解析时自动沿用。
 * <p>
 * 存字符串 id 而不持有 Item/ResourceLocation 对象，注册表变动时安全降级。
 */
public class SmartTreeMemory extends SavedData {

    private static final String DATA_NAME = "ae2intelligence_smart_tree_memory";
    private static final String TAG_SELECTIONS = "selections";
    private static final String TAG_MACHINES = "machines";
    private static final String TAG_TRUNCATIONS = "truncations";
    private static final String TAG_PATTERN_EXPANDS = "pattern_expands";
    private static final String TAG_BRANCH_EXPANDS = "branch_expands";
    private static final String TAG_MACHINE_BLACKLIST = "machine_blacklist";
    private static final String TAG_ITEM = "item";
    private static final String TAG_RECIPE = "recipe";

    /** itemId -> recipeId（均为完整字符串） */
    private final Map<String, String> selections = new HashMap<>();
    /** itemId -> 机器选择 key（配方 id 或机器物品 id；同配方下"用哪台机器"的记忆） */
    private final Map<String, String> machines = new HashMap<>();
    private final Set<String> truncations = new HashSet<>();
    /** 网络已有样板的物品中，被用户手动展开的（其余折叠为绿色节点） */
    private final Set<String> patternExpands = new HashSet<>();
    /** 配方分支展开量（S-52 分页）：物品 id → 可见分支数（每击"展开节点"+5；跨终端共享） */
    private final Map<String, Integer> branchExpands = new HashMap<>();
    /** 机器黑名单（机器键 = 配方 id 或工作台位物品 id，见 TREE_SPEC S-20）：命中的机器不进树 */
    private final Set<String> machineBlacklist = new HashSet<>();

    /** 取本世界的全局缓存记忆（不存在则创建；随世界存档自动保存） */
    public static SmartTreeMemory get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(SmartTreeMemory::new, SmartTreeMemory::load), DATA_NAME);
    }

    // ---------- 配方选择 ----------

    /** 只读视图（解析树时读取） */
    public Map<String, String> selectionsView() {
        return Map.copyOf(this.selections);
    }

    /** 设定/清除选择（recipeId 为空串 = 清除） */
    public void setSelection(String itemId, String recipeId) {
        if (recipeId == null || recipeId.isEmpty()) {
            this.selections.remove(itemId);
        } else if (ResourceLocation.tryParse(recipeId) != null) {
            this.selections.put(itemId, recipeId);
        }
        this.setDirty();
    }

    /** 机器选择的只读视图（编码 #sel 第 4 列用） */
    public Map<String, String> machinesView() {
        return Map.copyOf(this.machines);
    }

    /** 设定/清除机器选择（machineId 为空串 = 清除；换配方时由调用方清除旧机器） */
    public void setMachine(String itemId, String machineId) {
        if (machineId == null || machineId.isEmpty()) {
            this.machines.remove(itemId);
        } else if (ResourceLocation.tryParse(machineId) != null) {
            this.machines.put(itemId, machineId);
        }
        this.setDirty();
    }

    // ---------- 截断 ----------

    /** 只读视图（解析树时读取） */
    public Set<String> truncationsView() {
        return Set.copyOf(this.truncations);
    }

    /** 切换截断（存在则移除，不存在则加入）并标记存档脏；返回切换后的状态（true = 已截断） */
    public boolean toggleTruncation(String itemId) {
        boolean truncated;
        if (!this.truncations.remove(itemId)) {
            this.truncations.add(itemId);
            truncated = true;
        } else {
            truncated = false;
        }
        this.setDirty();
        return truncated;
    }

    /** 移除截断（不存在时无操作） */
    public void removeTruncation(String itemId) {
        if (this.truncations.remove(itemId)) {
            this.setDirty();
        }
    }

    // ---------- 样板展开覆盖（网络已有样板的物品默认折叠为绿色节点） ----------

    public Set<String> patternExpandsView() {
        return Set.copyOf(this.patternExpands);
    }

    /** 切换某物品的"手动展开样板节点"覆盖 */
    public void togglePatternExpand(String itemId) {
        if (!this.patternExpands.remove(itemId)) {
            this.patternExpands.add(itemId);
        }
        this.setDirty();
    }

    // ---------- 配方分支展开量（S-52 分页：每击展开节点再放 5 条） ----------

    /** 分页首页/收回下限（解析器 allowance 的 max 基线与之共用——单一权威） */
    public static final int BRANCH_PAGE = 5;
    /** 每击展开/收回步进 */
    public static final int BRANCH_STEP = 5;
    /** 可见数防御上限（实际由分组数收敛） */
    public static final int BRANCH_LIMIT = 200;

    /** 只读视图（解析树放行分支数用） */
    public Map<String, Integer> branchExpandsView() {
        return Map.copyOf(this.branchExpands);
    }

    /** 展开某物品的更多配方分支：可见数 +5。<b>从首页基线起算</b>——无条目时基线 =
     *  BRANCH_PAGE；曾从 0 起算：首击 0+5=5 仍等于首页，第一击无任何可见变化，
     *  用户实锤"要点两次才能展开"（2026-09-18；阈值 8 时代首击同样是死动作） */
    public void expandBranches(String itemId) {
        int base = Math.max(BRANCH_PAGE, this.branchExpands.getOrDefault(itemId, 0));
        this.branchExpands.put(itemId, Math.min(base + BRANCH_STEP, BRANCH_LIMIT));
        this.setDirty();
    }

    /** 收敛展开量到实际分支总数（解析器回传）：总数 ≤ 首页删条目（无意义），
     *  记忆值 > 总数压回总数——超额来自"全显后继续点展开"（每击 +5 直到 200）或
     *  黑名单缩减分支，右键收起要逐次烧掉超额才见变化（2026-09-19 用户实锤） */
    public void clampBranchExpand(String itemId, int total) {
        Integer current = this.branchExpands.get(itemId);
        if (current == null) {
            return;
        }
        if (total <= BRANCH_PAGE) {
            this.branchExpands.remove(itemId);
        } else if (current > total) {
            this.branchExpands.put(itemId, total);
        } else {
            return;
        }
        this.setDirty();
    }

    /** 收起某物品的展开分支（S-52 右键）：可见数 -5，回到下限 5 时删除记忆条目
     *  （无条目 = 默认 5 条；收起到底不再留冗余记录） */
    public void collapseBranches(String itemId) {
        int current = this.branchExpands.getOrDefault(itemId, 0);
        if (current <= BRANCH_PAGE) {
            return;   // 已在首页（含无条目）：无可收
        }
        int next = current - BRANCH_STEP;
        if (next > BRANCH_PAGE) {
            this.branchExpands.put(itemId, next);
        } else {
            this.branchExpands.remove(itemId);
        }
        this.setDirty();
    }

    // ---------- 机器黑名单（TREE_SPEC S-20） ----------

    /** 只读视图（解析树过滤 + #mbl 头行编码用） */
    public Set<String> machineBlacklistView() {
        return Set.copyOf(this.machineBlacklist);
    }

    /** 切换机器黑名单（存在则移除，不存在则加入）；返回切换后的状态（true = 已拉黑） */
    public boolean toggleMachineBlacklist(String machineKey) {
        boolean blacklisted;
        if (!this.machineBlacklist.remove(machineKey)) {
            this.machineBlacklist.add(machineKey);
            blacklisted = true;
        } else {
            blacklisted = false;
        }
        this.setDirty();
        return blacklisted;
    }

    // ---------- 序列化 ----------

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag sel = new ListTag();
        for (var entry : this.selections.entrySet()) {
            var c = new CompoundTag();
            c.putString(TAG_ITEM, entry.getKey());
            c.putString(TAG_RECIPE, entry.getValue());
            sel.add(c);
        }
        tag.put(TAG_SELECTIONS, sel);

        ListTag tr = new ListTag();
        for (String id : this.truncations) {
            tr.add(StringTag.valueOf(id));
        }
        tag.put(TAG_TRUNCATIONS, tr);

        ListTag pe = new ListTag();
        for (String id : this.patternExpands) {
            pe.add(StringTag.valueOf(id));
        }
        tag.put(TAG_PATTERN_EXPANDS, pe);

        ListTag mach = new ListTag();
        for (var entry : this.machines.entrySet()) {
            var c = new CompoundTag();
            c.putString(TAG_ITEM, entry.getKey());
            c.putString("machine", entry.getValue());
            mach.add(c);
        }
        tag.put(TAG_MACHINES, mach);

        ListTag be = new ListTag();
        for (var entry : this.branchExpands.entrySet()) {
            var c = new CompoundTag();
            c.putString(TAG_ITEM, entry.getKey());
            c.putInt("count", entry.getValue());
            be.add(c);
        }
        tag.put(TAG_BRANCH_EXPANDS, be);

        ListTag mbl = new ListTag();
        for (String key : this.machineBlacklist) {
            mbl.add(StringTag.valueOf(key));
        }
        tag.put(TAG_MACHINE_BLACKLIST, mbl);
        return tag;
    }

    /** 从存档 NBT 恢复（空串/坏条目跳过，保证读到的是可用数据） */
    private static SmartTreeMemory load(CompoundTag tag, HolderLookup.Provider registries) {
        var memory = new SmartTreeMemory();
        ListTag sel = tag.getList(TAG_SELECTIONS, Tag.TAG_COMPOUND);
        for (int i = 0; i < sel.size(); i++) {
            var c = sel.getCompound(i);
            String item = c.getString(TAG_ITEM);
            String recipe = c.getString(TAG_RECIPE);
            if (!item.isEmpty() && !recipe.isEmpty()) {
                memory.selections.put(item, recipe);
            }
        }
        ListTag tr = tag.getList(TAG_TRUNCATIONS, Tag.TAG_STRING);
        for (int i = 0; i < tr.size(); i++) {
            String id = tr.getString(i);
            if (!id.isEmpty()) {
                memory.truncations.add(id);
            }
        }
        ListTag pe = tag.getList(TAG_PATTERN_EXPANDS, Tag.TAG_STRING);
        for (int i = 0; i < pe.size(); i++) {
            String id = pe.getString(i);
            if (!id.isEmpty()) {
                memory.patternExpands.add(id);
            }
        }
        ListTag mach = tag.getList(TAG_MACHINES, Tag.TAG_COMPOUND);
        for (int i = 0; i < mach.size(); i++) {
            var c = mach.getCompound(i);
            String item = c.getString(TAG_ITEM);
            String machine = c.getString("machine");
            if (!item.isEmpty() && !machine.isEmpty()) {
                memory.machines.put(item, machine);
            }
        }
        ListTag mbl = tag.getList(TAG_MACHINE_BLACKLIST, Tag.TAG_STRING);
        for (int i = 0; i < mbl.size(); i++) {
            String key = mbl.getString(i);
            if (!key.isEmpty()) {
                memory.machineBlacklist.add(key);
            }
        }
        ListTag be = tag.getList(TAG_BRANCH_EXPANDS, Tag.TAG_COMPOUND);
        for (int i = 0; i < be.size(); i++) {
            var c = be.getCompound(i);
            String item = c.getString(TAG_ITEM);
            int count = c.getInt("count");
            if (!item.isEmpty() && count > 0) {
                memory.branchExpands.put(item, count);
            }
        }
        return memory;
    }
}

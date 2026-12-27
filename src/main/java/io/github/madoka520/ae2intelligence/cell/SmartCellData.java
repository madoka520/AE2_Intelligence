package io.github.madoka520.ae2intelligence.cell;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/**
 * ME 智能存储元件在<b>物品 NBT</b>里的数据读写（键名只在这一个文件出现）。
 * <p>
 * 1.20.1 版本线没有数据组件（1.20.5 才有），元件的内容表与 Limit 直接存在物品堆的 NBT 里；
 * main 分支（1.21.1）对应的是数据组件。两边各用各版本的原生存法，读写都只经由元件物品侧的
 * 取值方法，引擎本身不碰 NBT。物品堆的 NBT 随堆同步到客户端，tooltip / 配置屏读到的
 * 与服务端一致。
 * <p>
 * 格式：根键 {@value #TAG_ROOT} 下两样——{@value #TAG_ITEMS}（列表，每项
 * {@code {key: <AE2 物品键的 NBT>, n: <数量 long>}}）与 {@value #TAG_LIMIT}（int）。
 * 全新的元件不带根键（与原版物品完全相同）；内容清空后根下只剩 Limit。
 */
public final class SmartCellData {

    /** 元件数据的根键 */
    public static final String TAG_ROOT = "ae2intelligence";

    /** 根下：内容表 */
    private static final String TAG_ITEMS = "items";

    /** 根下：Limit（数量上限；缺省 = 配置默认值） */
    private static final String TAG_LIMIT = "limit";

    /** 工具类只放静态成员，禁止实例化 */
    private SmartCellData() {
    }

    /** 读内容表（物品键 → 数量；空元件得到空表。认不出的键跳过） */
    public static Object2LongOpenHashMap<AEKey> load(ItemStack stack) {
        var amounts = new Object2LongOpenHashMap<AEKey>();
        CompoundTag root = stack.getTagElement(TAG_ROOT);
        if (root == null) {
            return amounts;
        }
        ListTag items = root.getList(TAG_ITEMS, Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            CompoundTag entry = items.getCompound(i);
            AEItemKey key = AEItemKey.fromTag(entry.getCompound("key"));
            long amount = entry.getLong("n");
            if (key != null && amount > 0) {
                amounts.addTo(key, amount);
            }
        }
        return amounts;
    }

    /** 写内容表（数量 ≤ 0 的条目丢弃） */
    public static void save(ItemStack stack, Object2LongOpenHashMap<AEKey> amounts) {
        ListTag items = new ListTag();
        for (var entry : amounts.object2LongEntrySet()) {
            if (entry.getLongValue() <= 0) {
                continue;
            }
            CompoundTag tag = new CompoundTag();
            tag.put("key", entry.getKey().toTagGeneric());
            tag.putLong("n", entry.getLongValue());
            items.add(tag);
        }
        stack.getOrCreateTagElement(TAG_ROOT).put(TAG_ITEMS, items);
    }

    /** 清掉内容表（Limit 保留——元件清空后玩家设的上限不变；根下空了就把根键整个摘掉） */
    public static void clear(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_ROOT, Tag.TAG_COMPOUND)) {
            return;
        }
        CompoundTag root = tag.getCompound(TAG_ROOT);
        root.remove(TAG_ITEMS);
        if (root.isEmpty()) {
            tag.remove(TAG_ROOT);
            if (tag.isEmpty()) {
                stack.setTag(null);
            }
        }
    }

    /** 元件是否带内容 */
    public static boolean hasItems(ItemStack stack) {
        CompoundTag root = stack.getTagElement(TAG_ROOT);
        return root != null && !root.getList(TAG_ITEMS, Tag.TAG_COMPOUND).isEmpty();
    }

    /** 已存物品总数（内容表求和） */
    public static long totalItems(ItemStack stack) {
        long total = 0;
        CompoundTag root = stack.getTagElement(TAG_ROOT);
        if (root == null) {
            return 0;
        }
        ListTag items = root.getList(TAG_ITEMS, Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            total += items.getCompound(i).getLong("n");
        }
        return total;
    }

    /** 已存类型数 */
    public static int typeCount(ItemStack stack) {
        CompoundTag root = stack.getTagElement(TAG_ROOT);
        return root == null ? 0 : root.getList(TAG_ITEMS, Tag.TAG_COMPOUND).size();
    }

    /** Limit（数量上限）；没设过 = -1，由调用方取配置默认值 */
    public static int limit(ItemStack stack) {
        CompoundTag root = stack.getTagElement(TAG_ROOT);
        return root != null && root.contains(TAG_LIMIT, Tag.TAG_ANY_NUMERIC) ? root.getInt(TAG_LIMIT) : -1;
    }

    /** 写 Limit */
    public static void setLimit(ItemStack stack, int value) {
        stack.getOrCreateTagElement(TAG_ROOT).putInt(TAG_LIMIT, value);
    }
}

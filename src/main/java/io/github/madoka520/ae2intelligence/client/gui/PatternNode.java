package io.github.madoka520.ae2intelligence.client.gui;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import io.github.madoka520.ae2intelligence.network.records.PatternDef;

/** 树节点：一条样板（图标 = 产物物品）+ 所属模组（组键）+ 完整清单定义
 *  （类型/产物×数量/输入，tooltip 与双击编辑载荷共用）。index = 清单全序列下标
 *  （服务端匹配用，增删会移位）；ordinal = 同内容样板的区分序号（nodeId 用，
 *  增删只影响同组后续，身份基本稳定——重建布局动画依赖它接续旧位置） */
record PatternNode(ItemStack icon, int index, String modId, PatternDef def, int ordinal, String fn) {

    static PatternNode of(PatternDef def, int index, int ordinal) {
        return of(def, index, ordinal, "");
    }

    /** fn = 函数折叠标记（S-42 同语义，2026-09-19 补）："" 普通节点 / "r" 引用
     *  （多位置出现之一的替身，左键跳转定义，品红）/ "d" 定义（独立定义框根） */
    static PatternNode of(PatternDef def, int index, int ordinal, String fn) {
        var id = ResourceLocation.tryParse(def.outputItemId());
        var item = id != null ? BuiltInRegistries.ITEM.get(id) : Items.AIR;
        return new PatternNode(new ItemStack(item), index,
                id != null ? id.getNamespace() : "unknown", def, ordinal, fn);
    }

    /** 引用/定义标记（树屏的 fn 列同语义；普通节点空串） */
    boolean isReference() {
        return "r".equals(this.fn);
    }
}

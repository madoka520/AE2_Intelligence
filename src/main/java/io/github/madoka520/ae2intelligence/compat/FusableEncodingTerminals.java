package io.github.madoka520.ae2intelligence.compat;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <b>可融合的样板编码终端</b>注册表（编码侧，镜像 {@link FusableTerminals} 的管理侧）：
 * 无线智能样板编码终端可以与这些终端在合成格里融合（{@code crafting/SmartTerminalFusionRecipe}
 * 按智能端类型分派到本表）——对方被吸收，其界面成为树屏"切换终端"按钮的轮换目标。
 * <p>
 * 与管理侧的两点差异：
 * <ul>
 * <li><b>内置目标</b>：AE2 原版<b>有线</b>样板编码终端——树屏的切换按钮本就直达
 * （智能编码部件继承原版编码部件，宿主契约天然满足），免费内置，不参与融合
 * （{@link #byItem} 对它返回 null）。</li>
 * <li><b>打开方式</b>：编码侧无线目标（如 ae2wtlib 无线样板编码终端）的菜单是
 * <b>物品宿主</b>（菜单类型自带宿主工厂），切换时以玩家背包里的无线智能编码终端
 * <b>堆为宿主</b>直接 {@code MenuOpener} 代开——ae2wtlib 的 {@code checkPreconditions}
 * 只校验 {@code tryOpen} 入口的物品同一性，不走它即可。</li>
 * </ul>
 * 全部经注册表字符串查表（物品 id → 菜单 id），零 ae2wtlib 类引用——缺库时条目自动缺席。
 */
public final class FusableEncodingTerminals {

    /** 工具类只放静态成员，禁止实例化 */
    private FusableEncodingTerminals() {
    }

    /** 内置切换目标：AE2 原版样板编码终端（树屏切换按钮直达，不参与融合） */
    public static final String BUILTIN_ENCODING = "ae2:pattern_encoding_terminal";

    /** 注册层（物品 id → 菜单 id，覆盖式）：ae2wtlib 的无线样板编码终端 */
    private static final Map<String, String> REGISTERED = new ConcurrentHashMap<>();

    static {
        register(ResourceLocation.parse("ae2wtlib:wireless_pattern_encoding_terminal"),
                ResourceLocation.parse("ae2wtlib:wireless_pattern_encoding_terminal"));
    }

    /** 已解析的可用条目（首次访问解析并缓存） */
    @Nullable
    private static List<Entry> cached;

    /** 一个可融合编码终端：物品（匹配/图标/名称）+ 菜单（切换时以无线智能编码终端堆为宿主打开） */
    public record Entry(String id, Item item, MenuType<?> menu) {

        public ItemStack icon() {
            return new ItemStack(this.item);
        }

        public Component title() {
            return this.icon().getHoverName();
        }
    }

    /** 注册（或覆盖）一个可融合编码终端（物品 id + 菜单 id） */
    public static void register(ResourceLocation itemId, ResourceLocation menuId) {
        REGISTERED.put(itemId.toString(), menuId.toString());
        cached = null;
    }

    /** 当前在场的可融合编码终端（物品与菜单都查得到才算在场） */
    public static synchronized List<Entry> available() {
        if (cached == null) {
            var out = new ArrayList<Entry>();
            for (var e : REGISTERED.entrySet()) {
                Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(e.getKey()));
                MenuType<?> menu = BuiltInRegistries.MENU.get(ResourceLocation.parse(e.getValue()));
                if (item == null || item == Items.AIR || menu == null) {
                    continue;   // 模组不在场：条目缺席
                }
                out.add(new Entry(e.getKey(), item, menu));
            }
            cached = out;
        }
        return cached;
    }

    /** 按物品堆匹配（合成匹配用；内置原版编码终端不算——免费可切，融合无意义） */
    @Nullable
    public static Entry byItem(ItemStack stack) {
        for (var entry : available()) {
            if (!entry.id().equals(BUILTIN_ENCODING) && stack.is(entry.item())) {
                return entry;
            }
        }
        return null;
    }

    /** 按融合 id 查条目（切换目标解析用；不在场返回 null） */
    @Nullable
    public static Entry byId(String id) {
        for (var entry : available()) {
            if (entry.id().equals(id)) {
                return entry;
            }
        }
        return null;
    }
}

package io.github.madoka520.ae2intelligence.compat;

import io.github.madoka520.ae2intelligence.core.ModLog;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * <b>可融合的样板管理终端</b>注册表：智能样板管理终端可以与这些终端在合成格里
 * 融合（{@code crafting/SmartTerminalFusionRecipe}）——对方被吸收，其界面成为
 * 智能终端的"切换目标"（部件 {@code switchTerminal} 以本部件为宿主直接代开对方菜单：
 * 本部件继承 AE2 的样板访问终端部件，天然满足 {@code IPatternAccessTermMenuHost}
 * 宿主接口，AE2 家族菜单都能挂）。
 * <p>
 * <b>清单两层构成，注册单一路径</b>：
 * <ol>
 * <li><b>注册层</b>（{@link #register}，公开入口 {@code api/AE2IntelligenceAPI.
 * registerFusableTerminal}）：物品 id → 菜单供给，覆盖式——外部模组为自动解析
 * 不到增强界面的终端补菜单，或把不走自动检测的终端整体入表；本模组自身的已知
 * 特例也经同一入口自注册。</li>
 * <li><b>自动检测层</b>：遍历物品注册表，凡 {@code IPartItem} 的部件类实现
 * {@code IPatternAccessTermMenuHost}（AE2 公开 API 的样板访问终端宿主契约——
 * 原版/ExtendedAE/未来模组都实现它）即入表；自家智能终端除外。菜单解析见
 * {@link #resolveMenu}——AE2 没有"部件类→菜单"注册表（惯例硬编码在
 * {@code onUseWithoutItem}），兜底开原版样板访问界面（宿主兼容、功能完整）。</li>
 * </ol>
 * 模组不在场时物品/菜单查不到，条目自动缺席。
 * <p>
 * 融合清单存在物品的 {@code CUSTOM_DATA} 组件里（键 {@link #TAG}），
 * 部件放置时经 {@code importSettings} 从物品读入、拆除时经 {@code exportSettings}
 * 写回物品（AE2 的放置/掉落链路自动调用）。
 */
public final class FusableTerminals {

    /** 工具类只放静态成员，禁止实例化 */
    private FusableTerminals() {
    }

    /** 融合清单在物品 CUSTOM_DATA 里的 NBT 键 */
    public static final String TAG = "ae2i_fused_terminals";

    /**
     * <b>内置切换目标</b>：AE2 原版样板访问终端——智能样板管理终端继承自它，
     * 切换到原版界面是免费内置能力（部件 {@code switchTerminal} 直接接受此 id），
     * <b>不参与融合</b>（已免费可切，融合它无意义，{@link #byItem} 对它返回 null）
     */
    public static final String BUILTIN = "ae2:pattern_access_terminal";

    /**
     * 注册层（物品 id → 菜单供给 + 物品宿主标记，覆盖式）。自家特例与外部 API 共用：
     * ExtendedAE 扩展样板终端的菜单硬编码在其部件 onUseWithoutItem 里，
     * 自动解析只能到原版界面——注册直达其增强界面。
     * <p>ae2wtlib 的<b>无线样板管理终端</b>（2026-10-20 用户实锤"没看到可以添加的
     * 同类型管理终端合成表"——物品形态不走部件契约，自动检测收不到）经注册层入表；
     * 其菜单是<b>物品宿主</b>（WATMenu 挂在终端物品堆上），标记 itemHosted——切换时
     * 以玩家背包里的无线智能管理终端堆为宿主 MenuOpener 代开（ae2wtlib 的
     * checkPreconditions 只挡它自家 tryOpen 入口，菜单类型自带宿主工厂不挑物品）。
     */
    private static final Map<String, Registered> REGISTERED = new ConcurrentHashMap<>();

    /** 注册层条目：菜单供给 + 物品宿主标记（true = 切换须经物品堆代开而非本部件） */
    private record Registered(Supplier<MenuType<?>> menu, boolean itemHosted) {
    }

    static {
        register(ResourceLocation.parse("extendedae:ex_pattern_access_part"),
                () -> BuiltInRegistries.MENU.get(
                        ResourceLocation.parse("extendedae:ex_pattern_access_terminal")), false);
        register(ResourceLocation.parse("ae2wtlib:wireless_pattern_access_terminal"),
                () -> BuiltInRegistries.MENU.get(
                        ResourceLocation.parse("ae2wtlib:wireless_pattern_access_terminal")), true);
    }

    /** 不参与自动检测的自家物品（智能终端不与自己融合；注册层不受此限） */
    private static final Set<String> EXCLUDED = Set.of(
            "ae2intelligence:smart_pattern_access_terminal");

    /** 已解析的可用条目（注册表冻结后首次访问解析并缓存；注册会失效重建） */
    @Nullable
    private static List<Entry> cached;

    /** 一个可融合终端：物品（匹配/图标/名称）+ 菜单（切换时打开）+ 物品宿主标记 */
    public record Entry(String id, Item item, MenuType<?> menu, boolean itemHosted) {

        public ItemStack icon() {
            return new ItemStack(this.item);
        }

        /** 显示名：随客户端语言（物品自身翻译键） */
        public Component title() {
            return this.icon().getHoverName();
        }
    }

    /**
     * 注册（或覆盖）一个可融合终端（物品 id → 菜单供给）。公开入口
     * {@code api/AE2IntelligenceAPI.registerFusableTerminal}；菜单必须能以本模组
     * 智能样板管理终端部件为宿主打开（按 {@code IPatternAccessTermMenuHost} 解析
     * 宿主的 AE2 家族菜单）。模组不在场时供给返回 null / 物品查不到，条目自动缺席。
     */
    public static void register(ResourceLocation itemId, Supplier<MenuType<?>> menu) {
        register(itemId, menu, false);
    }

    /** 注册（物品宿主标记版）：itemHosted = true 的终端切换时经物品堆代开（见 Entry） */
    public static void register(ResourceLocation itemId, Supplier<MenuType<?>> menu, boolean itemHosted) {
        REGISTERED.put(itemId.toString(), new Registered(menu, itemHosted));
        cached = null;   // 重建（注册通常远早于首次访问，保险起见失效缓存）
    }

    /** 当前在场的可融合终端：注册层优先，自动检测层补全（同 id 不重复） */
    public static synchronized List<Entry> available() {
        if (cached == null) {
            var out = new ArrayList<Entry>();
            var seen = new HashSet<String>();
            // ① 注册层（覆盖自动检测的菜单 / 强制入表的终端）
            for (var e : REGISTERED.entrySet()) {
                var loc = ResourceLocation.tryParse(e.getKey());
                if (loc == null) {
                    continue;
                }
                Item item = BuiltInRegistries.ITEM.get(loc);
                MenuType<?> menu = e.getValue().menu().get();
                if (item == null || item == Items.AIR || menu == null) {
                    continue;   // 模组不在场：条目缺席
                }
                out.add(new Entry(e.getKey(), item, menu, e.getValue().itemHosted()));
                seen.add(e.getKey());
            }
            // ② 自动检测层：部件类实现样板访问终端宿主契约
            for (Item item : BuiltInRegistries.ITEM) {
                String id = BuiltInRegistries.ITEM.getKey(item).toString();
                if (seen.contains(id) || EXCLUDED.contains(id)) {
                    continue;
                }
                if (!(item instanceof appeng.api.parts.IPartItem<?> partItem)
                        || !appeng.api.storage.IPatternAccessTermMenuHost.class
                        .isAssignableFrom(partItem.getPartClass())) {
                    continue;
                }
                out.add(new Entry(id, item, resolveMenu(partItem), false));
            }
            cached = out;
            // 诊断（单行，构建一次）：终端清单是否检测到/融合配方可用的最直接证据
            ModLog.LOGGER.debug(
                    "[终端融合] 可融合终端清单构建: 共 {} 个: {}",
                    out.size(), out.stream().map(Entry::id).toList());
        }
        return cached;
    }

    /**
     * 自动检测到的终端 → 切换菜单，两层解析：
     * ①临时部件实例反射问 {@code getMenuType(Player)}（自实现它的第三方部件；
     * 部件构造器不碰宿主，临时创建安全；{@code AbstractTerminalPart} 的默认返回
     * MEStorageMenu 是"通用终端"占位，视作未解析落入下层）；
     * ②兜底原版样板访问终端界面——对方至少是样板终端，宿主接口兼容，功能上可看
     * 可取全部样板（观感是原版而非对方增强版）。
     */
    private static MenuType<?> resolveMenu(appeng.api.parts.IPartItem<?> partItem) {
        try {
            var part = partItem.createPart();
            if (part != null) {
                var method = part.getClass().getMethod("getMenuType",
                        net.minecraft.world.entity.player.Player.class);
                var menu = (MenuType<?>) method.invoke(part, (Object) null);
                if (menu != null && menu != appeng.menu.me.common.MEStorageMenu.TYPE) {
                    return menu;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // 个别模组部件构造器依赖宿主等（含查看器注册期更早触发时的意外状态）：落入兜底
        }
        return appeng.menu.implementations.PatternAccessTermMenu.TYPE;
    }

    /** 按物品堆匹配可融合条目（合成匹配用；查无返回 null）。
     *  内置的原版样板访问终端不算——它免费可切换，融合无意义 */
    public static Entry byItem(ItemStack stack) {
        for (var entry : available()) {
            if (!entry.id().equals(BUILTIN) && stack.is(entry.item())) {
                return entry;
            }
        }
        return null;
    }

    /** 按融合 id 查条目（切换目标解析用；不在场返回 null） */
    public static Entry byId(String id) {
        for (var entry : available()) {
            if (entry.id().equals(id)) {
                return entry;
            }
        }
        return null;
    }

    /** 智能终端物品携带的融合清单（无组件 = 空表） */
    public static List<String> fusedIds(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return List.of();
        }
        var out = new ArrayList<String>();
        for (Tag t : data.copyTag().getList(TAG, Tag.TAG_STRING)) {
            out.add(t.getAsString());
        }
        return out;
    }

    /** 在保留原型全部组件（含既有 CUSTOM_DATA 其它键）的基础上追加一个融合 id */
    public static ItemStack withFusedIdAdded(ItemStack proto, String id) {
        ItemStack out = proto.copy();
        var tag = out.getOrDefault(DataComponents.CUSTOM_DATA,
                CustomData.of(new CompoundTag())).copyTag();
        ListTag list = tag.getList(TAG, Tag.TAG_STRING);
        list.add(StringTag.valueOf(id));
        tag.put(TAG, list);
        out.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return out;
    }
}

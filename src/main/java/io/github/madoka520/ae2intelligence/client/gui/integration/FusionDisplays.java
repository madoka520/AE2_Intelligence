package io.github.madoka520.ae2intelligence.client.gui.integration;

import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.compat.FusableTerminals;
import io.github.madoka520.ae2intelligence.core.ModIds;
import io.github.madoka520.ae2intelligence.item.WirelessSmartAccessTerminals;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 终端融合配方的查看器展示数据（EMI/JEI 共用，零查看器类型引用——两边插件各自渲染）：
 * 每个在场可融合终端一条「智能终端 + 对方终端 → 智能终端」。展示配方以<b>原版无序
 * 合成</b>的形态进「合成」类别（ae2wtlib 升级配方的同款做法，2026-09-12 用户定稿
 * "改一下吧"）——EMI 用 {@code EmiCraftingRecipe(shapeless=true)}，JEI 喂合成版
 * {@code ShapelessRecipe}；真实合成格匹配仍是 crafting/SmartTerminalFusionRecipe
 * 特殊配方（CustomRecipe 两查看器都不自动渲染，展示必须自带）。
 * <p>
 * 展示 id 与真实配方 JSON id（单个 {@code ae2intelligence:smart_terminal_fusion}）
 * 不同形，且路径按 EMI 的合成 id 惯例<b>以 {@code /} 开头</b>（{@code /smart_terminal_fusion/
 * <终端id>}）——EMI 开发模式会校验：既不在配方管理器、路径又不带前导斜杠的 id 判
 * "not synthetic"，配方页画红边框警告（2026-09-12 实锤，EmiRecipes$Manager 的
 * devMode 分支就是查 {@code path.startsWith("/") && recipeIds.containsValue(id)}）；
 * JEI 侧无此校验，沿用同一 id 保持两查看器一致。不会判重冲突。内置原版终端
 * 免费可切、不参与融合，跳过。ae2wtlib 在场时每个对方终端额外展示一条<b>无线
 * 智能端</b>变体（无线终端同样可融合，id 加 {@code wireless/} 段区分）。
 */
public final class FusionDisplays {

    /** 工具类只放静态成员，禁止实例化 */
    private FusionDisplays() {
    }

    /** 一条展示配方：唯一 id + 智能端物品（有线/无线变体）+ 对方终端 */
    public record Display(ResourceLocation id, ItemStack smart, ItemStack other) {
    }

    /** 有线智能样板管理终端物品（主输入与产物——融合吸收对方能力，物品本身不变） */
    public static ItemStack smartTerminal() {
        return new ItemStack(AE2Intelligence.SMART_PATTERN_ACCESS_TERMINAL.get());
    }

    /** 当前在场可融合终端 → 展示配方清单（空清单 = 无可融合模组，查看器侧自然无事可注册）；
     *  ae2wtlib 在场时每个对方终端产出有线+无线两条 */
    public static List<Display> all() {
        var entries = FusableTerminals.available().stream()
                .filter(entry -> !entry.id().equals(FusableTerminals.BUILTIN))
                .toList();
        var out = new ArrayList<Display>(entries.size() * 2);
        for (var entry : entries) {
            String suffix = entry.id().replace(':', '_');
            out.add(new Display(
                    ModIds.id("/smart_terminal_fusion/" + suffix),
                    smartTerminal(), entry.icon()));
            ItemStack wireless = WirelessSmartAccessTerminals.stack();
            if (!wireless.isEmpty()) {
                out.add(new Display(
                        ModIds.id("/smart_terminal_fusion/wireless/" + suffix),
                        wireless, entry.icon()));
            }
        }
        return out;
    }
}

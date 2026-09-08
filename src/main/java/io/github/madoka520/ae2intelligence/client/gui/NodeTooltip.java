package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.gui.TreeGraphComponent.Entry;
import io.github.madoka520.ae2intelligence.client.gui.TreeGraphComponent.MachineSlot;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 悬停提示组装（从 TreeGraphComponent 抽出）：纯文字组合，不碰绘制状态。
 * 结构：标题（具体机器/机器列表/文字标签/物品名）→ 状态行（按 {@link NodeKind}）→ 操作提示。
 */
final class NodeTooltip {

    /** 工具类只放静态成员，禁止实例化 */
    private NodeTooltip() {
    }

    /** 组装悬停节点的全部提示行（kind 由调用方按悬停节点算好传入） */
    static List<Component> build(Entry hovered, @Nullable MachineSlot hoveredMachine, NodeKind kind) {
        var lines = new ArrayList<Component>();
        appendTitle(lines, hovered, hoveredMachine);
        appendStatus(lines, hovered, kind);
        // 配方材料摘要：机器节点不显示（材料就是其子节点），仅物品配方节点兜底展示
        if (hovered.label().isEmpty() && hovered.recipeId() != null
                && !hovered.inputsSummary().isEmpty()) {
            lines.add(Component.literal("材料: " + hovered.inputsSummary()).withStyle(ChatFormatting.GRAY));
        }
        if (hovered.pickParentItemId() != null && hovered.machines().isEmpty()) {
            lines.add(Component.literal("[分支] 左键选用此配方").withStyle(ChatFormatting.YELLOW));
        }
        if (hovered.selectionLocked()) {
            lines.add(Component.literal("[已锁定] 左键恢复全部配方").withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        if (hovered.recipeId() != null && hovered.processingRecipe()) {
            lines.add(Component.literal("[双击] 编辑处理样板").withStyle(ChatFormatting.GRAY));
        }
        return lines;
    }

    /** 标题段：悬停机器图标 → 该机器名；机器节点 → 全部机器列表；伪材料 → 标签；物品 → 物品名 */
    private static void appendTitle(List<Component> lines, Entry hovered, @Nullable MachineSlot hoveredMachine) {
        boolean labelNode = !hovered.label().isEmpty();
        boolean machineNode = !hovered.machines().isEmpty();
        if (machineNode && hoveredMachine != null) {
            // 悬停在具体机器图标上：只显示这台机器（名字 + 选用状态/操作提示）
            lines.add(Component.literal(hoveredMachine.name())
                    .withStyle(hoveredMachine.selected()
                            ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.WHITE));
            // 唯一机器不提示（自动选用，无需操作）；多机器才给切换/选用提示
            if (hovered.machines().size() > 1 && hovered.pickParentItemId() != null) {
                lines.add(hoveredMachine.selected()
                        ? Component.literal("[已选用] 左键其它图标可更换机器").withStyle(ChatFormatting.LIGHT_PURPLE)
                        : Component.literal("[左键] 用这台机器处理此配方").withStyle(ChatFormatting.YELLOW));
            }
        } else if (machineNode) {
            // 机器节点（未悬停在图标上）：列出全部可用机器（✔ = 已选用，按配方选择记忆）
            for (MachineSlot slot : hovered.machines()) {
                lines.add(Component.literal((slot.selected() ? "✔ " : "· ") + slot.name())
                        .withStyle(slot.selected() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY));
            }
            if (hovered.machines().size() > 1 && hovered.pickParentItemId() != null) {
                lines.add(Component.literal("[左键] 点击机器图标选用").withStyle(ChatFormatting.YELLOW));
            }
        } else if (!hovered.material().isEmpty()) {
            // 非物品材料叶子（流体/化学品，MaterialSpec）：按键空间显示名字/数量/可编码性
            var spec = io.github.madoka520.ae2intelligence.crafting.MaterialSpec.parse(hovered.material());
            if (spec == null) {
                lines.add(Component.literal(hovered.label()));
            } else if (io.github.madoka520.ae2intelligence.crafting.MaterialSpec.FLUID.equals(spec.kind())) {
                var fluidId = net.minecraft.resources.ResourceLocation.tryParse(spec.id());
                var fluid = fluidId == null ? null
                        : net.minecraft.core.registries.BuiltInRegistries.FLUID.get(fluidId);
                if (fluid != null && fluid != net.minecraft.world.level.material.Fluids.EMPTY) {
                    lines.add(new net.neoforged.neoforge.fluids.FluidStack(
                            fluid, net.neoforged.neoforge.fluids.FluidType.BUCKET_VOLUME).getHoverName());
                    if (spec.amount() > 0) {
                        lines.add(Component.literal("需求 " + spec.amount() + "mB")
                                .withStyle(ChatFormatting.GRAY));
                    }
                } else {
                    lines.add(Component.literal(hovered.label()));
                }
            } else {
                // 化学品/未来键空间：查看器名字 + 数量 + 可编码性（AM 联动）
                var name = io.github.madoka520.ae2intelligence.client.gui.browser.RecipeBrowsers.get()
                        .chemicalName(spec.id());
                lines.add(Component.literal(name != null ? name : spec.id()).withStyle(ChatFormatting.WHITE));
                if (spec.amount() > 0) {
                    lines.add(Component.literal("需求 " + spec.amount() + "mB").withStyle(ChatFormatting.GRAY));
                }
                if (io.github.madoka520.ae2intelligence.compat.AmCompatibility.enabled()) {
                    lines.add(Component.literal("[可编码] Applied Mekanistics 联动，双击可自动填入样板")
                            .withStyle(ChatFormatting.GREEN));
                } else {
                    lines.add(Component.literal("[气体] AE2 样板无法编码（装 Applied Mekanistics 可解）")
                            .withStyle(ChatFormatting.DARK_GRAY));
                }
            }
        } else if (labelNode) {
            // 其它伪材料：只显示文字标签
            lines.add(Component.literal(hovered.label()));
        } else {
            lines.add(hovered.stack().getHoverName());
        }
    }

    /** 状态段：按节点种类给出状态说明与可用操作（机器/锁定/配方节点无状态行） */
    private static void appendStatus(List<Component> lines, Entry hovered, NodeKind kind) {
        boolean labelNode = !hovered.label().isEmpty();
        switch (kind) {
            case TRUNCATED -> lines.add(Component.literal("[截断] 子树不生成样板").withStyle(ChatFormatting.GOLD));
            case BLACKLISTED -> lines.add(Component.literal("[黑名单] 已排除").withStyle(ChatFormatting.DARK_RED));
            case PATTERN -> {
                lines.add(Component.literal("[样板] 网络已有配方样板").withStyle(ChatFormatting.GREEN));
                lines.add(hovered.patternCollapsed()
                        ? Component.literal("[右键] 展开此子树").withStyle(ChatFormatting.GREEN)
                        : Component.literal("[右键] 收起此子树").withStyle(ChatFormatting.GREEN));
            }
            case CYCLE -> lines.add(Component.literal("[环] 该材料在树上层已出现，此处不重复展开")
                    .withStyle(ChatFormatting.BLUE));
            case HUB -> {
                lines.add(Component.literal("[多配方] 已展开全部材料组").withStyle(ChatFormatting.YELLOW));
                lines.add(Component.literal("点击配方节点/机器图标选用后收拢").withStyle(ChatFormatting.GRAY));
            }
            case RAW -> {
                if (!labelNode) {
                    lines.add(Component.literal("(原料) 无配方").withStyle(ChatFormatting.GRAY));
                }
            }
            default -> {   // MACHINE / LOCKED / RECIPE：无状态行
            }
        }
    }
}

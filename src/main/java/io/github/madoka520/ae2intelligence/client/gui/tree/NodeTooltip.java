package io.github.madoka520.ae2intelligence.client.gui.tree;

import io.github.madoka520.ae2intelligence.client.gui.browser.MaterialKinds;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.NodeKind;
import io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.SmartNodeData;
import io.github.madoka520.ae2intelligence.client.gui.tree.records.MachineSlot;

/**
 * 悬停提示组装（业务侧）：纯文字组合，不碰绘制状态。
 * 结构：标题（具体机器/机器列表/材料/物品名）→ 状态行（按 {@link NodeKind}）→ 操作提示。
 */
final class NodeTooltip {

    /** 分支分页的首页条数（与服务端 MAX_BRANCHES 同值；S-52 下限——到 5 后右键收起无效） */
    private static final int BRANCH_PAGE = 5;

    /** 工具类只放静态成员，禁止实例化 */
    private NodeTooltip() {
    }

    /** 组装悬停节点的全部提示行（种类随 {@link SmartNodeData#kind()} 组装时判定） */
    static List<Component> build(SmartNodeData hovered, @Nullable MachineSlot hoveredMachine) {
        var lines = new ArrayList<Component>();
        appendTitle(lines, hovered, hoveredMachine);
        appendStatus(lines, hovered, hovered.kind());
        // 配方材料摘要：机器节点不显示（材料就是其子节点），仅物品配方节点兜底展示
        if (hovered.label().isEmpty() && hovered.recipeId() != null
                && !hovered.inputsSummary().isEmpty()) {
            lines.add(Component.translatable("tooltip.ae2intelligence.tree.materials", hovered.inputsSummary())
                    .withStyle(ChatFormatting.GRAY));
        }
        // 多配方计数行（取景刻线的悬停注解）；豁免——hub 有自己的 [多配方] 状态行、
        // 样板覆盖（绿）/手动截断（金）配方已定、选择已落地（紫 LOCKED 与品红函数
        // 引用，2026-10-19/20 定稿；2026-12-11 补漏：引用节点 kind 恒 FUNCTION 按 kind
        // 豁免漏掉，改看 selectionLocked 与刻线同口径）
        if (hovered.branchGroups() > 1 && hovered.kind() != NodeKind.HUB
                && hovered.kind() != NodeKind.PATTERN && hovered.kind() != NodeKind.TRUNCATED
                && !hovered.selectionLocked()) {
            lines.add(Component.translatable("tooltip.ae2intelligence.tree.multi_recipe",
                            hovered.branchGroups())
                    .withStyle(ChatFormatting.GOLD));
        }
        if (NodeGestures.branchSelectable(hovered)) {
            lines.add(Component.translatable("tooltip.ae2intelligence.tree.select_recipe")
                    .withStyle(ChatFormatting.YELLOW));
        }
        // 未加载节点的左键是"加载"（S-58）——它带着旧的配方选择记忆时也不给"恢复全展开"
        //（提示 NEVER 承诺无效动作；加载之后选择照常生效）
        if (hovered.selectionLocked() && hovered.kind() != NodeKind.UNLOADED) {
            lines.add(Component.translatable("tooltip.ae2intelligence.tree.restore_recipes")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        if (NodeGestures.doubleClickCapable(hovered)) {
            lines.add(Component.translatable("tooltip.ae2intelligence.tree.edit_pattern")
                    .withStyle(ChatFormatting.GRAY));
        }
        // 右键截断（资格随真实手势出现/隐藏，已截断的节点提示反向动作——同展开/收起子树的适配式先例）
        if (NodeGestures.truncatable(hovered)) {
            lines.add(hovered.kind() == NodeKind.TRUNCATED
                    ? Component.translatable("tooltip.ae2intelligence.tree.untruncate")
                            .withStyle(ChatFormatting.GRAY)
                    : Component.translatable("tooltip.ae2intelligence.tree.truncate")
                            .withStyle(ChatFormatting.GRAY));
        }
        // 单配方组物品节点：中键 = 拉黑该配方（机器黑名单，与机器行同提示同观感；
        // 资格与 NodeClicks 中键路径共用 NodeGestures，NEVER 漂移）。与下方物品提示
        // 互斥——单配方节点的中键已改道机器黑名单，再给"拉黑此物品"是错误提示
        //（物品黑名单通道 = hub/叶子中键或 Shift+左键）
        if (NodeGestures.singleRecipeMachineBlacklist(hovered)) {
            lines.add(Component.translatable("tooltip.ae2intelligence.tree.blacklist_machine")
                    .withStyle(ChatFormatting.DARK_GRAY));
        } else if (NodeGestures.blacklistable(hovered)) {
            // 中键拉黑物品（已在黑名单的节点提示反向动作——中键是 toggle，写死"拉黑"是错误提示）
            lines.add(hovered.kind() == NodeKind.BLACKLISTED
                    ? Component.translatable("tooltip.ae2intelligence.tree.unblacklist_item")
                            .withStyle(ChatFormatting.DARK_GRAY)
                    : Component.translatable("tooltip.ae2intelligence.tree.blacklist_item")
                            .withStyle(ChatFormatting.DARK_GRAY));
        }
        return lines;
    }

    /** 标题段：按节点内容形态分派（与树组件 contentOf 同序：机器行 → 材料叶子 → 文字回退 → 物品名） */
    private static void appendTitle(List<Component> lines, SmartNodeData hovered, @Nullable MachineSlot hoveredMachine) {
        if (!hovered.machines().isEmpty()) {
            appendMachineTitle(lines, hovered, hoveredMachine);
        } else if (!hovered.material().isEmpty()) {
            appendMaterialTitle(lines, hovered);
        } else if (!hovered.label().isEmpty()) {
            // 其它伪材料：只显示文字标签
            lines.add(Component.literal(hovered.label()));
        } else {
            lines.add(hovered.stack().getHoverName());
        }
    }

    /** 机器行标题：展开态悬停具体图标 → 该机器名 + 选用提示；否则 → 全部机器名
     *  （✔ = 已选用）+ 选用配方/机器提示。未选定的分支整行盖着<b>无色透明</b>的遮罩
     *  （图标不可点选），两种悬停都照常报出机器——玩家据此判断这个分支合不合适
     *  （2026-12-13 用户定稿"鼠标悬浮在机器上应该可以看到机器的名字"） */
    private static void appendMachineTitle(List<Component> lines, SmartNodeData hovered,
                                           @Nullable MachineSlot hoveredMachine) {
        // 机器级交互资格（S-43 单一权威）：未选定的分支盖着遮罩，图标不可点选
        boolean interactive = NodeGestures.machineSelectable(hovered);
        // 多机器且可交互才给选机器提示（唯一机器自动选用，无需提示；提示 NEVER 承诺无效动作）
        boolean hintSwitch = hovered.machines().size() > 1 && interactive;
        if (hoveredMachine != null) {
            lines.add(Component.literal(hoveredMachine.name())
                    .withStyle(hoveredMachine.selected()
                            ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.WHITE));
            if (hintSwitch) {
                lines.add(hoveredMachine.selected()
                        ? Component.translatable("tooltip.ae2intelligence.tree.switch_machine")
                                .withStyle(ChatFormatting.LIGHT_PURPLE)
                        : Component.translatable("tooltip.ae2intelligence.tree.select_machine")
                                .withStyle(ChatFormatting.YELLOW));
            }
            if (NodeGestures.machineBlacklistable(hovered) && interactive) {
                lines.add(Component.translatable("tooltip.ae2intelligence.tree.blacklist_machine")
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
        } else {
            for (MachineSlot slot : hovered.machines()) {
                lines.add(Component.literal((slot.selected() ? "✔ " : "· ") + slot.name())
                        .withStyle(slot.selected() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY));
            }
            if (hintSwitch) {
                lines.add(Component.translatable("tooltip.ae2intelligence.tree.select_machine_hint")
                        .withStyle(ChatFormatting.YELLOW));
            }
        }
        // 未选定的分支：行内图标盖着遮罩（点击落到行）= 选用此配方——悬停具体机器与
        // 悬停行框都给这条提示
        if (NodeGestures.recipeSelectable(hovered) && hovered.branchRecipe() != null) {
            lines.add(Component.translatable("tooltip.ae2intelligence.tree.select_recipe")
                    .withStyle(ChatFormatting.YELLOW));
        }
    }

    /** 材料叶子标题：键空间描述符出标题与附加行（流体/化学品/未来键空间）；规格解析失败回退文字标签 */
    private static void appendMaterialTitle(List<Component> lines, SmartNodeData hovered) {
        var spec = MaterialSpec.parse(hovered.material());
        if (spec == null) {
            lines.add(Component.literal(hovered.label()));
            return;
        }
        var descriptor = MaterialKinds.of(spec.kind());
        lines.add(descriptor.title(spec, hovered.label()));
        // 双击资格同一权威（NodeGestures）：材料附加行里的操作提示随真实资格出现/隐藏
        lines.addAll(descriptor.tooltipExtras(spec, NodeGestures.doubleClickCapable(hovered)));
    }

    /** 状态段：按节点种类给出状态说明与可用操作（机器/锁定/配方节点无状态行） */
    private static void appendStatus(List<Component> lines, SmartNodeData hovered, NodeKind kind) {
        boolean labelNode = !hovered.label().isEmpty();
        switch (kind) {
            case TRUNCATED -> lines.add(Component.translatable("tooltip.ae2intelligence.tree.truncated")
                    .withStyle(ChatFormatting.GOLD));
            case BLACKLISTED -> lines.add(Component.translatable("tooltip.ae2intelligence.tree.blacklisted")
                    .withStyle(ChatFormatting.DARK_RED));
            case PATTERN -> {
                lines.add(Component.translatable("tooltip.ae2intelligence.tree.pattern_encoded")
                        .withStyle(ChatFormatting.GREEN));
                lines.add(hovered.patternCollapsed()
                        ? Component.translatable("tooltip.ae2intelligence.tree.expand_subtree")
                                .withStyle(ChatFormatting.GREEN)
                        : Component.translatable("tooltip.ae2intelligence.tree.collapse_subtree")
                                .withStyle(ChatFormatting.GREEN));
            }
            case CYCLE -> lines.add(Component.translatable("tooltip.ae2intelligence.tree.cycle")
                    .withStyle(ChatFormatting.BLUE));
            case EXPAND -> {
                if (hovered.amount() > 0) {
                    lines.add(Component.translatable("tooltip.ae2intelligence.tree.remaining_branches",
                                    hovered.amount())
                            .withStyle(ChatFormatting.GRAY));
                    lines.add(Component.translatable("tooltip.ae2intelligence.tree.expand_five", BRANCH_PAGE)
                            .withStyle(ChatFormatting.YELLOW));
                    // 收起提示只在真可收时出现：可见分支已到首页下限 5 时右键无效，
                    // 承诺了做不到的动作是错误提示（2026-09-18 用户实锤）
                    if (hovered.expandShown() > BRANCH_PAGE) {
                        lines.add(Component.translatable("tooltip.ae2intelligence.tree.collapse_five", BRANCH_PAGE)
                                .withStyle(ChatFormatting.GRAY));
                    }
                } else {
                    // 全部已显示的收起态（按钮常驻，右键收回）
                    lines.add(Component.translatable("tooltip.ae2intelligence.tree.all_branches_shown")
                            .withStyle(ChatFormatting.GRAY));
                    lines.add(Component.translatable("tooltip.ae2intelligence.tree.collapse_to_five", BRANCH_PAGE)
                            .withStyle(ChatFormatting.GRAY));
                }
            }
            case FUNCTION -> {
                lines.add(Component.translatable("tooltip.ae2intelligence.tree.function")
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
                lines.add(Component.translatable("tooltip.ae2intelligence.tree.jump_definition")
                        .withStyle(ChatFormatting.GRAY));
            }
            case UNLOADED -> {
                // 未加载（S-58）：状态与"无配方"严格分开——这是"有配方只是还没算"
                lines.add(Component.translatable("tooltip.ae2intelligence.tree.unloaded")
                        .withStyle(ChatFormatting.GOLD));
                lines.add(Component.translatable("tooltip.ae2intelligence.tree.load")
                        .withStyle(ChatFormatting.YELLOW));
            }
            case HUB -> {
                lines.add(Component.translatable("tooltip.ae2intelligence.tree.hub_expanded")
                        .withStyle(ChatFormatting.YELLOW));
            }
            case RAW -> {
                if (!labelNode) {
                    lines.add(Component.translatable("tooltip.ae2intelligence.tree.raw_no_recipe")
                            .withStyle(ChatFormatting.GRAY));
                }
            }
            default -> {   // MACHINE / LOCKED / RECIPE：无状态行
            }
        }
    }
}

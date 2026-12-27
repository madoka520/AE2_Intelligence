package io.github.madoka520.ae2intelligence.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.RegisterCommandsEvent;

import java.util.Map;
import java.util.Set;
import io.github.madoka520.ae2intelligence.crafting.RecipeNode;
/**
 * 模组指令入口，模仿 AE2 的 /ae2 <子命令> 架构：
 * 根指令为模组全名 ae2intelligence，另注册短别名 ae2int；
 * 每个功能是一个子命令，便于后续扩展。
 * tree 子命令：/ae2intelligence tree <物品id> 在聊天栏打印合成树（阶段 A 验证工具）。
 */
@EventBusSubscriber(modid = AE2Intelligence.MOD_ID)
public final class ModCommands {

    /** 工具类只放静态成员，禁止实例化 */
    private ModCommands() {
    }

    /** 注册 /ae2intelligence 与短别名 /ae2int，两者都挂同一个 tree 子命令 */
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        var tree = treeCommand(event.getBuildContext());
        event.getDispatcher().register(Commands.literal("ae2intelligence").then(tree).then(probeCommand(event.getBuildContext())));
        event.getDispatcher().register(Commands.literal("ae2int").then(treeCommand(event.getBuildContext()))
                .then(probeCommand(event.getBuildContext())));
    }

    /** probe 子命令：封包系虚拟样板链路逐环诊断（探针，见 PackagedAutoCompat.probe） */
    private static LiteralArgumentBuilder<CommandSourceStack> probeCommand(CommandBuildContext buildContext) {
        return Commands.literal("probe")
                .requires(source -> source.hasPermission(0))
                .then(Commands.argument("item", ItemArgument.item(buildContext))
                        .executes(ModCommands::runProbe));
    }

    private static int runProbe(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var source = context.getSource();
        var item = ItemArgument.getItem(context, "item").getItem();
        var lines = io.github.madoka520.ae2intelligence.compat.PackagedAutoCompat
                .probe(source.getLevel(), BlockPos.containing(source.getPosition()), item);
        if (lines == null) {
            source.sendSuccess(() -> Component.literal("[探针] packagedauto 不在场"), false);
            return 0;
        }
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            sb.append(line).append(System.lineSeparator());
        }
        final var report = Component.literal(sb.toString()).withStyle(ChatFormatting.AQUA);
        source.sendSuccess(() -> report, false);
        return 1;
    }

    /** tree 子命令：/ae2intelligence tree <物品id> 在聊天栏打印合成树（阶段 A 验证工具） */
    private static LiteralArgumentBuilder<CommandSourceStack> treeCommand(CommandBuildContext buildContext) {
        return Commands.literal("tree")
                .requires(source -> source.hasPermission(0))
                .then(Commands.argument("item", ItemArgument.item(buildContext))
                        .executes(ModCommands::printTree));
    }

    /** 执行 tree：用空过滤状态解析目标物品的合成树，拼成多行文本发到聊天栏 */
    private static int printTree(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var source = context.getSource();
        var item = ItemArgument.getItem(context, "item").getItem();

        if (!(source.getLevel() instanceof ServerLevel level)) {
            return 0;
        }
        var resolved = RecipeTreeResolver.resolve(
                level.getRecipeManager(), level.registryAccess(), item, Set.of(), Set.of(), Set.of(),
                Map.of(), Map.of());

        MutableComponent report = Component.literal("");
        appendNode(report, resolved.root(), 0);
        // 独立函数定义组（S-42）：同类型物品的子树不在主树上展开，单独列出
        for (RecipeNode definition : resolved.definitions()) {
            appendNode(report, definition, 0);
        }
        source.sendSuccess(() -> report, false);
        return 1;
    }

    /** 递归拼接节点行：深度缩进 + 物品名（根节点青色）+ 状态标记（截断/环/原料）或配方 id */
    private static void appendNode(MutableComponent out, RecipeNode node, int depth) {
        out.append(Component.literal("  ".repeat(depth)));
        out.append(node.output.getHoverName().copy().withStyle(depth == 0 ? ChatFormatting.AQUA : ChatFormatting.WHITE));
        if (node.truncated) {
            out.append(Component.translatable("message.ae2intelligence.tree_cmd.truncated").withStyle(ChatFormatting.GOLD));
        } else if (node.cycle) {
            out.append(Component.translatable("message.ae2intelligence.tree_cmd.cycle").withStyle(ChatFormatting.RED));
        } else if (node.recipeId == null) {
            out.append(Component.translatable("message.ae2intelligence.tree_cmd.raw").withStyle(ChatFormatting.GRAY));
        } else {
            ResourceLocation recipe = node.recipeId;
            out.append(Component.literal("  ← " + recipe.getNamespace() + ":" + recipe.getPath())
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        out.append(Component.literal("\n"));
        for (RecipeNode child : node.children) {
            appendNode(out, child, depth + 1);
        }
    }
}

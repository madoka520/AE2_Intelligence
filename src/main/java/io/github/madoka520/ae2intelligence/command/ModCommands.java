package io.github.madoka520.ae2intelligence.command;

import com.mojang.brigadier.context.CommandContext;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Set;

/**
 * 模组指令入口，模仿 AE2 的 /ae2 <子命令> 架构：
 * 根指令为模组全名 ae2intelligence，另注册短别名 ae2int；
 * 每个功能是一个子命令，便于后续扩展。
 * tree 子命令：/ae2intelligence tree <物品id> 在聊天栏打印合成树（阶段 A 验证工具）。
 */
@EventBusSubscriber(modid = AE2Intelligence.MOD_ID)
public final class ModCommands {

    private ModCommands() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        var tree = Commands.literal("tree")
                .requires(source -> source.hasPermission(0))
                .then(Commands.argument("item", ItemArgument.item(event.getBuildContext()))
                        .executes(ModCommands::printTree));
        event.getDispatcher().register(Commands.literal("ae2intelligence").then(tree));
        event.getDispatcher().register(Commands.literal("ae2int")
                .then(Commands.literal("tree")
                        .requires(source -> source.hasPermission(0))
                        .then(Commands.argument("item", ItemArgument.item(event.getBuildContext()))
                                .executes(ModCommands::printTree))));
    }

    private static int printTree(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var source = context.getSource();
        var item = ItemArgument.getItem(context, "item").getItem();

        if (!(source.getLevel() instanceof ServerLevel level)) {
            return 0;
        }
        var node = RecipeTreeResolver.resolve(
                level.getRecipeManager(), level.registryAccess(), item, Set.of(), Set.of(), Set.of(),
                java.util.Map.of(), new java.util.LinkedHashMap<>(), java.util.Map.of());

        MutableComponent report = Component.literal("");
        appendNode(report, node, 0);
        source.sendSuccess(() -> report, false);
        return 1;
    }

    private static void appendNode(MutableComponent out, RecipeTreeResolver.Node node, int depth) {
        out.append(Component.literal("  ".repeat(depth)));
        out.append(node.output.getHoverName().copy().withStyle(depth == 0 ? net.minecraft.ChatFormatting.AQUA : net.minecraft.ChatFormatting.WHITE));
        if (node.truncated) {
            out.append(Component.literal(" [截断]").withStyle(net.minecraft.ChatFormatting.GOLD));
        } else if (node.cycle) {
            out.append(Component.literal(" [环，已停]").withStyle(net.minecraft.ChatFormatting.RED));
        } else if (node.recipeId == null) {
            out.append(Component.literal(" （原材料）").withStyle(net.minecraft.ChatFormatting.GRAY));
        } else {
            ResourceLocation recipe = node.recipeId;
            out.append(Component.literal("  ← " + recipe.getNamespace() + ":" + recipe.getPath())
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }
        out.append(Component.literal("\n"));
        for (RecipeTreeResolver.Node child : node.children) {
            appendNode(out, child, depth + 1);
        }
    }
}

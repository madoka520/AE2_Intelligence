package io.github.madoka520.ae2intelligence.container;

import appeng.helpers.IPatternTerminalMenuHost;
import appeng.menu.guisync.GuiSync;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.me.items.PatternEncodingTermMenu;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.HashSet;
import java.util.Set;

/**
 * 智能样板编码终端菜单（阶段 B v2）。
 * <p>
 * 继承 AE2 的样板编码终端菜单：顶部 ME 存储网格（浏览/拿取/搜索网络物品）、
 * 编码相关槽位与逻辑全部保留。新增：合成树数据同步与截断切换。
 * 传输格式：每节点一行 {@code depth;物品id;配方id或-;0|1}。
 */
public class SmartTreeMenu extends PatternEncodingTermMenu {

    public static final MenuType<SmartTreeMenu> TYPE = MenuTypeBuilder
            .create(SmartTreeMenu::new, IPatternTerminalMenuHost.class)
            .buildUnregistered(AE2Intelligence.id("smart_tree"));

    // GuiSync 编号用高位段，避开父类菜单已占用的低位编号
    @GuiSync(90)
    public String treeData = "";
    @GuiSync(91)
    public String targetData = "";

    private Item target = null;
    private final Set<Item> truncations = new HashSet<>();

    public SmartTreeMenu(int id, Inventory playerInventory, IPatternTerminalMenuHost host) {
        super(TYPE, id, playerInventory, host, true);
        this.registerClientAction("smart_set_target", String.class, this::setTarget);
        this.registerClientAction("smart_toggle_truncation", String.class, this::toggleTruncation);
    }

    /** 客户端调用：设置树目标（物品在光标上时点击目标框触发） */
    public void setTargetClient(ItemStack stack) {
        this.sendClientAction("smart_set_target",
                BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    }

    /** 客户端调用：切换某物品的截断状态 */
    public void toggleTruncationClient(ItemStack stack) {
        this.sendClientAction("smart_toggle_truncation",
                BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    }

    public ItemStack getTargetStack() {
        return this.target == null ? ItemStack.EMPTY : new ItemStack(this.target);
    }

    private void setTarget(String itemId) {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(itemId));
        this.target = item;
        this.truncations.clear();
        this.rebuild();
    }

    private void toggleTruncation(String itemId) {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(itemId));
        if (this.truncations.contains(item)) {
            this.truncations.remove(item);
        } else {
            this.truncations.add(item);
        }
        this.rebuild();
    }

    public Set<Item> getTruncations() {
        return this.truncations;
    }

    /** 服务端：按当前目标与截断集合重新解析树并序列化同步 */
    public void rebuild() {
        Player player = this.getPlayer();
        if (player == null || player.level().isClientSide()) {
            return;
        }
        this.targetData = this.target == null ? "" : BuiltInRegistries.ITEM.getKey(this.target).toString();
        if (this.target == null || !(player.level() instanceof ServerLevel level)) {
            this.treeData = "";
            return;
        }
        RecipeTreeResolver.Node root = RecipeTreeResolver.resolve(
                level.getRecipeManager(), level.registryAccess(), this.target, this.truncations);
        this.treeData = serialize(root);
    }

    private static String serialize(RecipeTreeResolver.Node node) {
        StringBuilder sb = new StringBuilder();
        append(sb, node, 0);
        return sb.toString();
    }

    private static void append(StringBuilder sb, RecipeTreeResolver.Node node, int depth) {
        sb.append(depth)
                .append(';')
                .append(BuiltInRegistries.ITEM.getKey(node.output.getItem()))
                .append(';')
                .append(node.recipeId == null ? "-" : node.recipeId)
                .append(';')
                .append(node.truncated ? 1 : 0)
                .append('\n');
        for (RecipeTreeResolver.Node child : node.children) {
            append(sb, child, depth + 1);
        }
    }
}

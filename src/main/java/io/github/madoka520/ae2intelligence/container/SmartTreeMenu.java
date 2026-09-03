package io.github.madoka520.ae2intelligence.container;

import appeng.helpers.IPatternTerminalMenuHost;
import appeng.menu.AEBaseMenu;
import appeng.menu.guisync.GuiSync;
import appeng.menu.implementations.MenuTypeBuilder;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * 智能合成树浏览菜单（阶段 B）。
 * <p>
 * 服务端持有目标物品与截断集合，配方树解析结果通过 {@code @GuiSync} 自动同步到客户端；
 * 客户端的截断切换通过 AEBaseMenu 的 client action 通道发回服务端，全程零自定义网络包。
 * 传输格式：每节点一行 {@code depth;物品id;配方id或-;0|1}。
 */
public class SmartTreeMenu extends AEBaseMenu {

    public static final MenuType<SmartTreeMenu> TYPE = MenuTypeBuilder
            .create(SmartTreeMenu::new, IPatternTerminalMenuHost.class)
            .buildUnregistered(AE2Intelligence.id("smart_tree"));

    @GuiSync(1)
    public String treeData = "";

    private final Set<Item> truncations = new HashSet<>();

    public SmartTreeMenu(int id, Inventory playerInventory, IPatternTerminalMenuHost host) {
        super(TYPE, id, playerInventory, host);
        this.addSlot(new Slot(new SimpleContainer(1), 0, 8, 8) {
            @Override
            public void setChanged() {
                super.setChanged();
                SmartTreeMenu.this.rebuild();
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        this.registerClientAction("toggle_truncation", String.class, this::toggleTruncation);
    }

    /** 客户端调用：切换某物品的截断状态 */
    public void toggleTruncationClient(ItemStack stack) {
        this.sendClientAction("toggle_truncation", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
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

    /** 服务端：按当前目标物品与截断集合重新解析树并序列化同步 */
    public void rebuild() {
        Player player = this.getPlayer();
        if (player == null || player.level().isClientSide()) {
            return;
        }
        ItemStack target = this.getSlot(0).getItem();
        if (target.isEmpty() || !(player.level() instanceof ServerLevel level)) {
            this.treeData = "";
            return;
        }
        RecipeManager recipes = level.getRecipeManager();
        RecipeTreeResolver.Node root = RecipeTreeResolver.resolve(
                recipes, level.registryAccess(), target.getItem(), this.truncations);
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

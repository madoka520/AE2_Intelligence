package io.github.madoka520.ae2intelligence.client.gui;

import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 图形化合成树组件（族谱式布局）：根在顶部、分支向下展开、肘形连线。
 * <p>
 * 节点为物品图标，右上角角标表示状态（金=截断，深红=黑名单，蓝=环，灰=原料）。
 * 悬停显示详情提示；拖拽平移（横向超宽时）；点击触发操作
 * （右键=截断，Shift+左键=拉黑，由 Handler 决定）。
 * 叶子节点横向均匀排布，父节点居中于子节点之上（经典 tidy 树布局）。
 */
public class TreeGraphComponent extends BaseComponent {

    public record Entry(int depth, ItemStack stack, @Nullable ResourceLocation recipeId, boolean truncated,
                        boolean cycle, boolean blacklisted, int bytes, String inputsSummary) {
    }

    public interface ClickHandler {
        void onClick(Entry entry, int button, boolean shift);
    }

    private static final int NODE = 16;
    private static final int LEVEL_H = 26;
    private static final int LEAF_W = 24;
    private static final int LINE = 0xFF6B6A77;

    private static final class Node {
        final Entry entry;
        final List<Node> children = new ArrayList<>();
        double x;
        int y;

        Node(Entry entry) {
            this.entry = entry;
        }
    }

    private final List<Node> roots = new ArrayList<>();
    private final List<Node> flat = new ArrayList<>();
    private final ClickHandler handler;
    private final int viewWidth;

    private int graphWidth = 60;
    private int graphHeight = 20;
    private int panX = 0;
    @Nullable
    private Entry hovered;

    public TreeGraphComponent(List<Entry> entries, int viewWidth, ClickHandler handler) {
        this.handler = handler;
        this.viewWidth = viewWidth;

        // 由扁平深度表构建树（栈法，depth 即层级）
        List<Node> stack = new ArrayList<>();
        for (Entry e : entries) {
            Node node = new Node(e);
            int d = e.depth();
            while (stack.size() > d) {
                stack.remove(stack.size() - 1);
            }
            Node parent = d > 0 && !stack.isEmpty() ? stack.get(d - 1) : null;
            if (parent == null) {
                this.roots.add(node);
            } else {
                parent.children.add(node);
            }
            for (int i = stack.size(); i < d; i++) {
                stack.add(null);
            }
            if (stack.size() == d) {
                stack.add(node);
            } else {
                stack.set(d, node);
            }
            this.flat.add(node);
        }

        this.layout();
        this.sizing(Sizing.fixed(viewWidth), Sizing.fixed(graphHeight));

        this.mouseDown().subscribe((x, y, button) -> {
            Entry hit = this.hit(x, y);
            if (hit != null) {
                this.handler.onClick(hit, button, Screen.hasShiftDown());
                return true;
            }
            return false;
        });
        this.mouseDrag().subscribe((x, y, deltaX, deltaY, button) -> {
            // 横向拖拽平移（树比视口宽时）
            if (this.graphWidth > this.viewWidth) {
                this.panX += deltaX;
                this.panX = Math.min(0, Math.max(this.viewWidth - this.graphWidth, this.panX));
                return true;
            }
            return false;
        });
    }

    private double cursor = 8;
    private int maxDepth = 0;

    private void layout() {
        this.cursor = 8;
        this.maxDepth = 0;
        for (Node root : this.roots) {
            this.place(root, 0);
        }
        this.graphWidth = (int) Math.max(this.cursor + 10, viewWidth);
        this.graphHeight = (this.maxDepth + 1) * LEVEL_H + 6;
    }

    private double place(Node node, int depth) {
        node.y = depth * LEVEL_H + 4;
        this.maxDepth = Math.max(this.maxDepth, depth);
        if (node.children.isEmpty()) {
            node.x = this.cursor;
            this.cursor += LEAF_W;
            return node.x;
        }
        double first = 0;
        double last = 0;
        for (int i = 0; i < node.children.size(); i++) {
            double cx = this.place(node.children.get(i), depth + 1);
            if (i == 0) {
                first = cx;
            }
            last = cx;
        }
        node.x = (first + last) / 2;
        return node.x;
    }

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        this.hovered = null;
        for (Node root : this.roots) {
            this.drawNode(context, root, mouseX, mouseY);
        }
        if (this.hovered != null) {
            var lines = new ArrayList<Component>();
            lines.add(this.hovered.stack().getHoverName());
            if (this.hovered.truncated()) {
                lines.add(Component.literal("[截断] 子树不生成样板").withStyle(ChatFormatting.GOLD));
            } else if (this.hovered.blacklisted()) {
                lines.add(Component.literal("[黑名单] 已排除").withStyle(ChatFormatting.DARK_RED));
            } else if (this.hovered.cycle()) {
                lines.add(Component.literal("[环] 配方循环").withStyle(ChatFormatting.BLUE));
            } else if (this.hovered.recipeId() == null) {
                lines.add(Component.literal("(原料) 无配方").withStyle(ChatFormatting.GRAY));
            }
            if (!this.hovered.inputsSummary().isEmpty()) {
                lines.add(Component.literal(this.hovered.inputsSummary()).withStyle(ChatFormatting.GREEN));
            }
            if (this.hovered.bytes() > 0) {
                lines.add(Component.literal("约 " + this.hovered.bytes() + " 字节").withStyle(ChatFormatting.DARK_GRAY));
            }
            this.tooltip(lines);
        } else {
            this.tooltip(java.util.Collections.<Component>emptyList());
        }
    }

    private void drawNode(OwoUIDrawContext context, Node node, int mouseX, int mouseY) {
        int px = this.x + (int) node.x + this.panX;
        int py = this.y + node.y;

        // 肘形连线：父底中心 → 中线水平 → 子顶中心
        for (Node child : node.children) {
            int cx = this.x + (int) child.x + this.panX;
            int cy = this.y + child.y;
            int midY = cy - LEVEL_H / 2;
            context.fill(px + NODE / 2, py + NODE, px + NODE / 2 + 1, midY, LINE);
            int left = Math.min(px + NODE / 2, cx + NODE / 2);
            int right = Math.max(px + NODE / 2, cx + NODE / 2);
            context.fill(left, midY, right + 1, midY + 1, LINE);
            context.fill(cx + NODE / 2, midY, cx + NODE / 2 + 1, cy, LINE);
            this.drawNode(context, child, mouseX, mouseY);
        }

        // 节点图标与角标
        context.renderItem(node.entry.stack(), px, py);
        int badge = 0;
        if (node.entry.truncated()) {
            badge = 0xFFE5B54B;
        } else if (node.entry.blacklisted()) {
            badge = 0xFFAA0000;
        } else if (node.entry.cycle()) {
            badge = 0xFF5555FF;
        } else if (node.entry.recipeId() == null) {
            badge = 0xFF8B8B8B;
        }
        if (badge != 0) {
            context.fill(px + NODE - 4, py, px + NODE, py + 4, badge);
        }

        // 悬停高亮
        if (mouseX >= px && mouseX < px + NODE && mouseY >= py && mouseY < py + NODE) {
            context.fill(px - 1, py - 1, px + NODE + 1, py + NODE + 1, 0x405A479E);
            this.hovered = node.entry;
        }
    }

    @Nullable
    private Entry hit(double mouseX, double mouseY) {
        for (Node node : this.flat) {
            int px = this.x + (int) node.x + this.panX;
            int py = this.y + node.y;
            if (mouseX >= px && mouseX < px + NODE && mouseY >= py && mouseY < py + NODE) {
                return node.entry;
            }
        }
        return null;
    }

}

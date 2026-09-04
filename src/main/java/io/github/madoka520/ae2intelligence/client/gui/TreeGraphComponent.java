package io.github.madoka520.ae2intelligence.client.gui;

import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 图形化合成树组件（族谱式布局 + 多配方分支）。
 * <p>
 * 多配方物品的每条配方是一条独立分支，同时展开；同一分支的子节点在
 * 横向上聚成一簇，簇间留空隙区分。输入（点击/滚轮/拖拽）由所属屏幕
 * 以全屏坐标直接路由到本组件的公共方法，不依赖框架事件派发。
 */
public class TreeGraphComponent extends BaseComponent {

    public record Entry(int depth, ItemStack stack,
                        @Nullable ResourceLocation branchRecipe, @Nullable ResourceLocation recipeId,
                        boolean truncated, boolean cycle, boolean blacklisted, int bytes, String inputsSummary,
                        int amount) {
    }

    private static final int NODE = 16;
    private static final int LEVEL_H = 26;
    private static final int LEAF_W = 24;
    private static final int BRANCH_GAP = 14;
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
    private final int viewWidth;
    private final int viewHeight;

    private int graphWidth = 60;
    private int graphHeight = 20;
    private int panX = 0;
    private int panY = 0;
    private double zoom = 1.0;
    @Nullable
    private Entry hovered;

    public TreeGraphComponent(List<Entry> entries, int viewWidth, int viewHeight) {
        this.viewWidth = viewWidth;
        this.viewHeight = viewHeight;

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
        this.sizing(Sizing.fixed(viewWidth), Sizing.fixed(viewHeight));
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

        if (!this.roots.isEmpty()) {
            double rootCenter = 0;
            for (Node root : this.roots) {
                rootCenter += root.x;
            }
            rootCenter /= this.roots.size();
            double shift = this.graphWidth / 2.0 - rootCenter;
            for (Node node : this.flat) {
                node.x += shift;
            }
        }
        this.panX = clampPan(0, this.viewWidth, contentWidth());
        this.panY = clampPan(0, this.viewHeight, contentHeight());
    }

    /** 子节点按分支聚簇排布：同分支连续，分支之间加额外间隙 */
    private double place(Node node, int depth) {
        node.y = depth * LEVEL_H + 4;
        this.maxDepth = Math.max(this.maxDepth, depth);
        if (node.children.isEmpty()) {
            node.x = this.cursor;
            this.cursor += LEAF_W;
            return node.x;
        }
        ResourceLocation lastBranch = null;
        for (Node child : node.children) {
            if (lastBranch != null && child.entry.branchRecipe() != lastBranch
                    && (child.entry.branchRecipe() != null || lastBranch != null)) {
                if (!equalsBranch(child.entry.branchRecipe(), lastBranch)) {
                    this.cursor += BRANCH_GAP;
                }
            }
            lastBranch = child.entry.branchRecipe();
            this.place(child, depth + 1);
        }
        Node first = node.children.get(0);
        Node last = node.children.get(node.children.size() - 1);
        node.x = (first.x + last.x) / 2;
        return node.x;
    }

    private static boolean equalsBranch(ResourceLocation a, ResourceLocation b) {
        return a == b || (a != null && a.equals(b));
    }

    private int contentWidth() {
        return (int) (this.graphWidth * this.zoom);
    }

    private int contentHeight() {
        return (int) (this.graphHeight * this.zoom);
    }

    private static int clampPan(int value, int view, int content) {
        if (content <= view) {
            return (view - content) / 2;
        }
        return Math.min(0, Math.max(view - content, value));
    }

    // ---------- 公共输入 API（屏幕以全屏坐标调用） ----------

    /** 全屏坐标是否落在本组件视口内 */
    public boolean isInsideView(double globalX, double globalY) {
        return globalX >= this.x && globalX < this.x + this.viewWidth
                && globalY >= this.y && globalY < this.y + this.viewHeight;
    }

    /** 全屏坐标命中节点（未命中返回 null） */
    @Nullable
    public Entry hitGlobal(double globalX, double globalY) {
        if (!this.isInsideView(globalX, globalY)) {
            return null;
        }
        return this.hit(globalX, globalY);
    }

    /** 平移（增量） */
    public void panBy(double deltaX, double deltaY) {
        this.panX = clampPan(this.panX + (int) deltaX, this.viewWidth, contentWidth());
        this.panY = clampPan(this.panY + (int) deltaY, this.viewHeight, contentHeight());
    }

    /** 缩放（滚轮增量），仅本区域生效 */
    public void zoomBy(double scrollDelta) {
        double next = this.zoom * (scrollDelta > 0 ? 1.1 : 0.9);
        this.zoom = Math.max(0.5, Math.min(2.5, next));
        this.panX = clampPan(this.panX, this.viewWidth, contentWidth());
        this.panY = clampPan(this.panY, this.viewHeight, contentHeight());
    }

    @Nullable
    private Entry hit(double gx, double gy) {
        int size = frameSize();
        for (Node node : this.flat) {
            int sx = screenX(node);
            int sy = screenY(node);
            // 命中区域 = 方框外沿（与绘制完全一致）
            if (gx >= sx - 1 && gx < sx + size - 1 && gy >= sy - 1 && gy < sy + size - 1) {
                return node.entry;
            }
        }
        return null;
    }

    // ---------- 绘制 ----------

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        this.hovered = null;
        for (Node root : this.roots) {
            this.drawNode(context, root, mouseX, mouseY);
        }
        if (this.hovered != null) {
            var lines = new ArrayList<Component>();
            lines.add(this.hovered.stack().getHoverName());
            if (this.hovered.branchRecipe() != null) {
                lines.add(Component.literal("分支配方: " + shortId(this.hovered.branchRecipe()))
                        .withStyle(ChatFormatting.AQUA));
            }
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
            this.tooltip((java.util.Collection<Component>) lines);
        } else {
            this.tooltip(java.util.Collections.<Component>emptyList());
        }
    }

    private static String shortId(ResourceLocation id) {
        return id.getPath().length() > 24 ? id.getPath().substring(0, 24) + "…" : id.getPath();
    }

    /** 节点方框外沿的屏幕尺寸（方框比图标四周各大 1px） */
    private int frameSize() {
        return (int) (NODE * this.zoom) + 2;
    }

    private int screenX(Node node) {
        return this.x + (int) Math.round(node.x * this.zoom) + this.panX;
    }

    private int screenY(Node node) {
        return this.y + (int) Math.round(node.y * this.zoom) + this.panY;
    }

    private void drawNode(OwoUIDrawContext context, Node node, int mouseX, int mouseY) {
        int size = frameSize();          // 方框外沿尺寸
        int half = size / 2;             // 方框中心（x 方向）
        int sx = screenX(node);          // 方框左上（图标在 sx..sx+size-2）
        int sy = screenY(node);

        // 肘形连线：严格锚定在方框外沿——父底边中点 → 子顶边中点
        for (Node child : node.children) {
            int csx = screenX(child);
            int csy = screenY(child);
            int parentBottomX = sx + half;
            int parentBottomY = sy + size;          // 父方框底边（外沿下一行）
            int childTopX = csx + half;
            int childTopY = csy - 1;                // 子方框顶边（外沿行）
            int midY = (parentBottomY + childTopY) / 2;
            context.fill(parentBottomX, parentBottomY, parentBottomX + 1, midY, LINE);
            int left = Math.min(parentBottomX, childTopX);
            int right = Math.max(parentBottomX, childTopX);
            context.fill(left, midY, right + 1, midY + 1, LINE);
            context.fill(childTopX, midY, childTopX + 1, childTopY + 1, LINE);
            this.drawNode(context, child, mouseX, mouseY);
        }

        // 物品图标（缩放渲染，位于方框内 1px 内缩处）
        var pose = context.pose();
        pose.pushPose();
        pose.translate(sx + 1, sy + 1, 0);
        pose.scale((float) this.zoom, (float) this.zoom, 1);
        context.renderItem(node.entry.stack(), 0, 0);
        pose.popPose();

        // 状态色
        int status = 0xFF8B8B8B; // 原料：灰
        if (node.entry.truncated()) {
            status = 0xFFE5B54B;   // 截断：金
        } else if (node.entry.blacklisted()) {
            status = 0xFFAA0000;   // 黑名单：深红
        } else if (node.entry.cycle()) {
            status = 0xFF5555FF;   // 环：蓝
        } else if (node.entry.recipeId() != null) {
            status = 0xFF45D6E0;   // 正常配方节点：青
        }
        // 状态色方框（半透明底 + 四边描边，外沿 = sx-1 .. sx+size）
        context.fill(sx, sy, sx + size - 1, sy + size - 1, (status & 0x00FFFFFF) | 0x30000000);
        context.fill(sx - 1, sy - 1, sx + size, sy, status);
        context.fill(sx - 1, sy + size - 1, sx + size, sy + size, status);
        context.fill(sx - 1, sy, sx, sy + size - 1, status);
        context.fill(sx + size - 1, sy, sx + size, sy + size - 1, status);

        var font = net.minecraft.client.Minecraft.getInstance().font;

        // 右下角产物数量（方框内）
        if (node.entry.amount() > 1) {
            String text = String.valueOf(node.entry.amount());
            float scale = (float) (0.85 * this.zoom);
            int tw = font.width(text);
            int tx = sx + size - 1 - (int) (tw * scale);
            int ty = sy + size - 1 - (int) (9 * scale);
            pose.pushPose();
            pose.translate(tx, ty, 0);
            pose.scale(scale, scale, 1);
            context.drawString(font, text, 0, 0, 0xFFFFFF, true);
            pose.popPose();
        }

        // 材料数量（绿色，方框右侧）：圆石*8 → "圆石×8"
        if (!node.entry.inputsSummary().isEmpty()) {
            var summary = new StringBuilder();
            for (String pair : node.entry.inputsSummary().split(",")) {
                if (pair.isBlank()) {
                    continue;
                }
                String[] kv = pair.split(java.util.regex.Pattern.quote("*"));
                if (kv.length < 2) {
                    continue;
                }
                try {
                    var inItem = net.minecraft.core.registries.BuiltInRegistries.ITEM
                            .get(ResourceLocation.parse(kv[0]));
                    summary.append(new ItemStack(inItem).getHoverName().getString())
                            .append('×').append(kv[1]).append(' ');
                } catch (Exception ignored) {
                }
            }
            if (!summary.isEmpty()) {
                String text = summary.toString().trim();
                float scale = (float) (0.85 * this.zoom);
                int maxW = (int) (150 * this.zoom);
                text = font.plainSubstrByWidth(text, (int) (maxW / scale));
                int tx = sx + size + 3;
                int ty = sy + half - (int) (4 * scale);
                pose.pushPose();
                pose.translate(tx, ty, 0);
                pose.scale(scale, scale, 1);
                context.drawString(font, text, 0, 0, 0x7FE0A0, true);
                pose.popPose();
            }
        }

        if (mouseX >= sx - 1 && mouseX < sx + size && mouseY >= sy - 1 && mouseY < sy + size) {
            context.fill(sx - 2, sy - 2, sx + size + 1, sy + size + 1, 0x405A479E);
            this.hovered = node.entry;
        }
    }
}

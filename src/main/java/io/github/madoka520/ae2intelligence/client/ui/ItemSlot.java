package io.github.madoka520.ae2intelligence.client.ui;

import io.github.madoka520.ae2intelligence.client.ui.widget.StackSizeRenderer;
import io.wispforest.owo.ui.component.ItemComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.function.BooleanSupplier;

/**
 * 通用物品格子：继承 owo 原生 {@link ItemComponent}（官方测试代码验证过的
 * 渲染路径——自带独立 BufferSource + 光照管理，不走 vanilla GuiGraphics#renderItem，
 * 网格物品曾因走 vanilla 路径呈阶梯状错位），叠加格子底色/状态色描边与 AE2 风格数量角标。
 * <p>
 * 拖拽期间（鼠标左键按住时）物品图标暂时不渲染，
 * 让 EMI 拖放的悬浮物品可见，不被格子内容遮盖。
 */
public class ItemSlot extends ItemComponent {

    /** 警告角标底色（红） */
    private static final int WARNING_RED = 0xFFFF3B30;
    /** 悬停高亮（白 25% 透明覆盖整格） */
    private static final int HOVER_TINT_WHITE = 0x40FFFFFF;

    public static final int SIZE = 18;

    private int frameColor = UiStyle.RAW;
    @Nullable
    private Runnable onLeftClick;
    /** 树画布拖拽进行中的判定（注入；非空且为 true = 画布平移而非查看器拖放） */
    @Nullable
    private BooleanSupplier treePanning;
    /** 右上角警告角标（红底白叹号）：样板存量归零等需要即时注意的状态 */
    private boolean warningBadge;
    /** 悬停高亮（鼠标覆盖半透明白，AE2 槽位观感）；无子件遮挡，enter/leave 天然可靠 */
    private boolean hovering;

    /** 建格子：固定 18px、悬停显示物品 tooltip、左键触发回调 */
    public ItemSlot(@Nullable ItemStack stack, int frameColor) {
        super(stack == null ? ItemStack.EMPTY : stack);
        this.frameColor = frameColor;
        this.sizing(Sizing.fixed(SIZE), Sizing.fixed(SIZE));
        this.setTooltipFromStack(true);
        this.mouseEnter().subscribe(() -> this.hovering = true);
        this.mouseLeave().subscribe(() -> this.hovering = false);
        this.mouseDown().subscribe((x, y, button) -> {
            if (button == 0 && this.onLeftClick != null) {
                this.onLeftClick.run();
                return true;
            }
            return false;
        });
    }

    /** 设置状态色描边（流式设值） */
    public ItemSlot frameColor(int frameColor) {
        this.frameColor = frameColor;
        return this;
    }

    /** 物品 tooltip 组装（覆写 owo 默认通道）：走完整物品 tooltip，但<b>过滤掉
     *  按键提示行</b>——AE2 指南"按住 [G] 打开物品介绍"、AE2"按住 [Shift] 完整列表"、
     *  Mekanism"按住 %s 查看描述"等都是跟随各自界面的功能提示，在本模组界面里
     *  按键全部无效（用户实锤"按 G 没有反应"），显示出来只会误导（2026-09-13） */
    @Override
    protected void updateTooltipForStack() {
        if (!this.setTooltipFromStack) {
            return;
        }
        var minecraft = Minecraft.getInstance();
        if (this.stack.isEmpty()) {
            this.tooltip(java.util.List.<net.minecraft.network.chat.Component>of());
            return;
        }
        var lines = this.stack.getTooltipLines(
                net.minecraft.world.item.Item.TooltipContext.of(minecraft.level),
                minecraft.player,
                minecraft.options.advancedItemTooltips
                        ? net.minecraft.world.item.TooltipFlag.ADVANCED
                        : net.minecraft.world.item.TooltipFlag.NORMAL);
        var shown = lines.stream().filter(c -> !isDeadKeyHint(c)).collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
        // 数量被缩写（≥1 万，角标显示 12.3K 之类）时补一行精确数量——AE2 终端同款
        //（缩写只进角标，精确数在悬停里永远可读）
        if (this.stack.getCount() >= 10_000) {
            shown.add(net.minecraft.network.chat.Component.translatable(
                            "tooltip.ae2intelligence.stack_amount",
                            java.text.NumberFormat.getIntegerInstance().format(this.stack.getCount()))
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        if (this.warningBadge) {
            shown.add(net.minecraft.network.chat.Component.translatable("tooltip.ae2intelligence.blank_missing")
                    .withStyle(net.minecraft.ChatFormatting.RED));
        }
        this.tooltip(shown);
    }

    /** 是否为"按键提示"行：按住 [键]/Hold [key] 类文案——这些按键在本模组界面无效 */
    private static boolean isDeadKeyHint(net.minecraft.network.chat.Component line) {
        String text = line.getString();
        return (text.contains("按住") && text.contains("["))
                || text.startsWith("Hold ") || text.startsWith("hold ")
                || text.startsWith("按住");
    }

    /** 设置警告角标（流式设值；tooltip 同时追加一行红字说明） */
    public ItemSlot warningBadge(boolean on) {
        this.warningBadge = on;
        return this;
    }

    /** 设置左键回调（流式设值） */
    public ItemSlot onLeftClick(Runnable action) {
        this.onLeftClick = action;
        return this;
    }

    /** 设置"树画布拖拽中"判定（流式设值；屏幕注入画布的 isDragging） */
    public ItemSlot treePanning(BooleanSupplier state) {
        this.treePanning = state;
        return this;
    }

    /** 画格子：底色 + 状态色描边 →（非 EMI 拖拽期间）居中物品图标 → 右下角数量角标 */
    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        int x = this.x;
        int y = this.y;

        // 格子底色 + 描边
        int bgColor = (this.frameColor & 0x00FFFFFF) | UiStyle.STATUS_ALPHA;
        context.fill(x, y, x + SIZE, y + SIZE, bgColor);
        PixelShapes.outline(context, x, y, SIZE, SIZE, this.frameColor);

        if (this.stack.isEmpty()) {
            return;
        }

        // EMI 拖拽期间（左键按住且不是树画布平移）不渲染物品图标，让 EMI 悬浮物可见；
        // 树画布平移时物品正常显示，不受影响
        boolean panning = this.treePanning != null && this.treePanning.getAsBoolean();
        boolean viewerDragging = Minecraft.getInstance().mouseHandler.isLeftPressed()
                && !panning;
        if (!viewerDragging) {
            // AE2 槽位观感：16px 图标内缩 1px。ItemComponent.draw 会按
            // width/height 等比缩放并把图标画满，这里临时借用字段实现内缩。
            int oldW = this.width;
            int oldH = this.height;
            this.width = SIZE - 2;
            this.height = SIZE - 2;
            this.x += 1;
            this.y += 1;
            super.draw(context, mouseX, mouseY, partialTick, delta);
            this.x -= 1;
            this.y -= 1;
            this.width = oldW;
            this.height = oldH;
        }

        // 数量（右下角）
        var font = Minecraft.getInstance().font;
        StackSizeRenderer.render(context, font, x, y, this.stack.getCount());

        // 警告角标（右上角，略出血盖住描边）：红底 8×8 + 白色叹号居中
        //（叹号宽 1px，与 GlyphSlotButton 同款墨迹补偿思路：字格居中 +1）
        if (this.warningBadge) {
            int bx = x + SIZE - 7;
            int by = y - 1;
            context.fill(bx, by, bx + 8, by + 8, WARNING_RED);
            String mark = "!";
            context.drawString(font, mark, bx + (8 - font.width(mark)) / 2 + 1, by + 1,
                    0xFFFFFFFF, true);
        }

        // 悬停高亮：半透明白覆盖整格（AE2 槽位观感，画在图标之后不遮数量角标可读性）
        if (this.hovering) {
            context.fill(x, y, x + SIZE, y + SIZE, HOVER_TINT_WHITE);
        }
    }
}

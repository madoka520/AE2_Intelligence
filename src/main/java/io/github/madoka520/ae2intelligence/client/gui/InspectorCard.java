package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.ui.Argb;
import io.github.madoka520.ae2intelligence.client.ui.ItemSlot;
import io.github.madoka520.ae2intelligence.client.ui.PixelShapes;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.math.Axis;
import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import javax.annotation.Nullable;

import java.util.ArrayList;

/**
 * 目标检查格（2026-09-13 定稿拆分：检查卡与小框<b>不是</b>同一个组件——
 * 双态大组件是此前连续翻车的结构性根源：168px 宽的身体里画 26px 小框，
 * 不可见区域压着画布、命中区要覆写、小框画在组件哪个角决定它离右边多远，
 * "怎么改都不动"的教训见 AGENTS.md）。
 * <p>
 * 本组件本体<b>就是小方框</b>（{@link #COLLAPSED} = 18px，与工具行按钮同尺寸；
 * 真实边界 = 可见边界，与普通按钮无异）：
 * 显示当前目标物品缩略图，兼 EMI/JEI 拖放投放区（targetDropBounds = 自身边界），
 * 悬停展开的检查卡是<b>纯绘制层</b>——悬停时向左下画出来（168×112，只画不收输入），
 * 不存在第二个组件、不存在命中区/挂载定位问题。
 * 卡片内容：目标物品旋转 3D 模型（转台自转；扁平物品静置）+ 取景环/刻度/扫描线
 * + leader line 参数标注列 + 页眉页脚数据条——参数全为真实数据
 * （SmartTreeScreen.refreshInspectorData）。
 * <p>
 * 3D 渲染走 owo ItemComponent 同款管线（{@code renderBuffers().bufferSource()} +
 * 立即 {@code endBatch()}）。平移点语义 = 物品 16px 空间的<b>左上角</b>（居中于
 * 传入中心须减 sizePx/2——首版当中心传过，模型整体偏移压住参数行，实锤）；
 * 旋转矩阵插在 translate(8,8) 之后恰好绕物品中心自转。
 */
public class InspectorCard extends BaseComponent {

    /** 展开检查卡的绘制尺寸（宽×高：页眉14 + 左侧取景环模型区 + 右侧参数标注列 + 页脚状态条） */
    public static final int WIDTH = 168;
    public static final int HEIGHT = 112;
    /** 小方框边长 = 与工具行按钮同尺寸（ItemSlot.SIZE 18px——用户实锤"框比按钮大一圈
     *  还放同样位置肯定出去了"：26px 独大是越界观感的根源，2026-09-13 定稿改成同尺寸） */
    public static final int COLLAPSED = ItemSlot.SIZE;
    /** 模型视口边长（卡内左侧取景环中心） */
    private static final int MODEL_PX = 56;
    /** 模型/取景环中心（卡片绘制坐标系内） */
    private static final int MODEL_CX = 40;
    private static final int MODEL_CY = 56;
    /** 取景环半径（Bresenham 圆）与引线锚点半径（环外 2px） */
    private static final int RING_R = 34;
    private static final int ANCHOR_R = 36;
    /** 引线弯点 X / 端子刻线 X / 文字左缘（卡片绘制坐标系内） */
    private static final int BEND_X = 80;
    private static final int TICK_X = 85;
    private static final int TEXT_X = 88;
    /** 页眉分隔线 Y / 页脚分隔线 Y（卡片绘制坐标系内） */
    private static final int HEADER_DIV_Y = 13;
    private static final int FOOTER_DIV_Y = 96;
    /** 自转角速度（度/毫秒；25°/s，14.4s 一圈） */
    private static final float SPIN_DEG_PER_MS = 0.025f;
    // ---------- 取色（随配色主题实时求值：全息档 = 原常量值原样，仿 AE 档取 AE2 调色板） ----------

    /** 引线（主题色 ~72% 透明度）；锚点 = 实心主题色 + 白心 */
    private static int leaderColor() {
        return Argb.alpha(UiStyle.flux(), 184 / 255f);
    }

    /** 取景环（主题色 ~31% 透明） */
    private static int ringColor() {
        return Argb.alpha(UiStyle.flux(), 80 / 255f);
    }

    /** 页眉/页脚分隔线（面板描边色 ~40% 透明） */
    private static int dividerColor() {
        return Argb.alpha(UiStyle.panelBorder(), 102 / 255f);
    }

    /** 暗标签（参数两段式的标签段；仿 AE = 深一档，浅底上才读得出） */
    private static int labelColor() {
        return UiStyle.aeStyle() ? 0xFF6F7792 : 0xFF5F7480;
    }

    /** 取景环扫描线底纹（主题色 5% 透明） */
    private static int scanlineColor() {
        return Argb.alpha(UiStyle.flux(), 14 / 255f);
    }

    /** 取景环四向刻度（主题色 50% 透明） */
    private static int tickColor() {
        return Argb.alpha(UiStyle.flux(), 128 / 255f);
    }

    /** 参数值亮色（全息 = 近白；仿 AE = 正文色） */
    private static int valueBright() {
        return UiStyle.aeStyle() ? UiStyle.text() : 0xFFF2F8FA;
    }

    /** 参数值次级色（灰蓝；仿 AE = 深灰蓝） */
    private static int valueMuted() {
        return UiStyle.aeStyle() ? 0xFF5F6A85 : 0xFF9FB4BE;
    }

    /** 页脚 ::SCAN 文字（主题色 ~69% 透明） */
    private static int footerScanColor() {
        return Argb.alpha(UiStyle.flux(), 176 / 255f);
    }

    private final SmartTreeScreen screen;
    /** 展开锁存：进入小框触发展开；展开后鼠标在 小框∪卡 内保持；离开两者才收起——
     *  卡收起时其区域不可见，若"路过卡区域也触发"会在树画布上凭空弹卡 */
    private boolean cardShown;

    /** @param screen 数据源（inspectorStack/Stored/RowCount/RecipeLocked 四字段） */
    InspectorCard(SmartTreeScreen screen) {
        this.screen = screen;
        this.sizing(Sizing.fixed(COLLAPSED), Sizing.fixed(COLLAPSED));
    }

    /** 目标投放区边界（EMI/JEI 拖放）：组件自身边界（拖放期间不画卡，投放区稳定） */
    net.minecraft.client.renderer.Rect2i targetDropBounds() {
        return new net.minecraft.client.renderer.Rect2i(this.x, this.y, COLLAPSED, COLLAPSED);
    }

    /** 卡是否处于展开态（屏幕层悬停阻断区判定用） */
    public boolean isCardShown() {
        return this.cardShown;
    }

    /** 当前交互占据区（屏幕层点击/滚轮让位守卫 + 树悬停阻断共用）：展开 = 卡矩形，
     *  收起 = 小框（= 组件自身边界）。纯绘制层的卡没有组件边界，实际占位由本方法
     *  对外声明——展开期间底下的画布不可点/不可滚/不可悬停（2026-09-18 用户实锤
     *  "展开卡底下的组件还能交互"；此前 AGENTS 评审遗留的已知穿透项，此番补上） */
    public net.minecraft.client.renderer.Rect2i interactBounds() {
        return this.cardShown
                ? new net.minecraft.client.renderer.Rect2i(this.x - (WIDTH - COLLAPSED), this.y, WIDTH, HEIGHT)
                : new net.minecraft.client.renderer.Rect2i(this.x, this.y, COLLAPSED, COLLAPSED);
    }

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        ItemStack stack = this.screen.inspectorStack;
        // 流体/化学品顶级目标（2026-10-23）：树根为材料行时按键空间描述符渲染，
        // 与物品目标共用同一张卡（图标 paint / 名称 title 都来自 MaterialKinds）
        var material = this.screen.inspectorMaterial;
        boolean hasTarget = !stack.isEmpty() || material != null;
        // 绘制层整体抬升（z=300）：树画布的物品 3D 模型<b>写深度</b>（前向面 z>0）、
        // 数量角标固定画在 z=200（StackSizeRenderer，沿袭原版/AE2"装饰文字在物品
        // 上方 200"惯例）——本组件的 2D 填充/文字若留在 z≈0 会被底下重叠的节点图标
        // 压住，抬 200 又与角标撞层（同深下文字后落盘，角标浮在卡上，2026-09-18
        // 用户实锤"材料数量显示在展开卡上面"）。GuiGraphics.fill/drawText 都吃 pose
        // 矩阵（含 z 平移），抬 300 全组件生效且严格高于角标；自带模型 +100 → 400
        // 与原版 tooltip 同层但先画（后画者胜，提示仍盖模型——正确语义）。
        // 层表：0=2D 树内容 / ±30=物品模型 / 200=数量角标 / 300=树区悬浮件 / 400=tooltip
        var pose = context.pose();
        pose.pushPose();
        pose.translate(0, 0, 300);
        // 小方框（本体）：展开时隐藏（卡接管该区域，2026-09-13 用户定稿）
        if (!this.cardShown) {
            this.drawFrame(context, this.x, this.y, COLLAPSED, COLLAPSED);
            if (material != null) {
                io.github.madoka520.ae2intelligence.client.gui.browser.MaterialKinds
                        .of(material.kind()).paint(context, material, this.x, this.y, COLLAPSED, 1);
            } else if (!stack.isEmpty()) {
                this.renderModel(context, stack, this.x, this.y, COLLAPSED / 2, COLLAPSED / 2, 16, 0);
            } else {
                this.drawCenteredGlyph(context, "?", this.x, this.y, COLLAPSED, UiStyle.dimText());
            }
        }
        // 展开判定（锁存）：只有鼠标进入小框才触发；展开后 小框∪卡 区域内保持，
        // 离开两者才收起；查看器拖放中/空目标强制收起
        boolean viewerDrag = Minecraft.getInstance().mouseHandler.isLeftPressed()
                && (this.screen.canvas == null || !this.screen.canvas.isDragging());
        int cardX = this.x - (WIDTH - COLLAPSED);
        boolean inBox = mouseX >= this.x && mouseX < this.x + COLLAPSED
                && mouseY >= this.y && mouseY < this.y + COLLAPSED;
        boolean inCard = mouseX >= cardX && mouseX < cardX + WIDTH
                && mouseY >= this.y && mouseY < this.y + HEIGHT;
        // 有弹窗开着（终端选择小窗 / 界面设置 / 黑名单）不展开：卡的绘制层与模态遮罩同在
        // z=300、3D 模型还高一层，弹开会在弹窗上/下冒出来
        boolean popupOpen = this.screen.wutSelectPanel.isOpen() || this.screen.uiSettingsPanel.isOpen()
                || this.screen.blacklistPanel.isOpen();
        if (viewerDrag || !hasTarget || popupOpen) {
            this.cardShown = false;
        } else if (inBox || (this.cardShown && inCard)) {
            this.cardShown = true;
        } else {
            this.cardShown = false;
        }
        boolean hoverCard = this.cardShown;
        if (hoverCard) {
            this.drawCard(context, stack, material);
            this.tooltip(java.util.Collections.<Component>emptyList());
        } else {
            // tooltip 每帧按当前目标刷新（目标变了跟着变）；空列表的显式类型见证：
            // List.of() 会与 BaseComponent 的 tooltip(List<ClientTooltipComponent>) 歧义
            var hint = new ArrayList<Component>();
            hint.add(material != null
                    ? io.github.madoka520.ae2intelligence.client.gui.browser.MaterialKinds
                            .of(material.kind()).title(material, material.id())
                    : stack.getHoverName());
            hint.add(Component.translatable("tooltip.ae2intelligence.inspector.expand").withStyle(ChatFormatting.GRAY));
            hint.add(Component.translatable("tooltip.ae2intelligence.inspector.drop").withStyle(ChatFormatting.GRAY));
            this.tooltip(hint);
        }
        pose.popPose();
    }

    /** 展开检查卡（纯绘制层，向左下铺开：卡片右上角 = 小方框右上角） */
    private void drawCard(OwoUIDrawContext context, ItemStack stack,
                          @Nullable io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec material) {
        int cardX = this.x - (WIDTH - COLLAPSED);
        int cardY = this.y;
        boolean block = material == null && stack.getItem() instanceof BlockItem;
        float angle = block ? (System.currentTimeMillis() % 14400L) * SPIN_DEG_PER_MS : 0;
        this.drawFrame(context, cardX, cardY, WIDTH, HEIGHT);
        context.drawText(Component.translatable("gui.ae2intelligence.inspector.title").withStyle(ChatFormatting.BOLD),
                cardX + 6, cardY + 3, 1.0f, UiStyle.flux());
        this.drawHeader(context, stack, material, cardX, cardY);
        this.drawReticleZone(context, stack, material, cardX, cardY, angle);
        this.drawCallouts(context, stack, material, cardX, cardY);
        this.drawFooter(context, cardX, cardY, angle, block);
    }

    /** 页眉右缘：[脉冲灯][TGT-xxx 序列号] + 下缘分隔线（::标题在 drawCard 已画） */
    private void drawHeader(OwoUIDrawContext context, ItemStack stack,
                            @Nullable io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec material,
                            int cardX, int cardY) {
        var font = Minecraft.getInstance().font;
        // 序列号哈希基：材料目标用自描述键（流体/化学品），物品目标用物品 id
        String key = material != null ? material.truncationKey()
                : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        String serial = String.format("TGT-%03d", Math.floorMod(key.hashCode(), 999));
        int sx = cardX + WIDTH - 6 - font.width(serial);
        context.drawText(Component.literal(serial), sx, cardY + 3, 1.0f, labelColor());
        // 脉冲指示灯：正弦呼吸（260ms 周期渐明渐暗）
        float pulse = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 260.0);
        context.fill(sx - 7, cardY + 5, sx - 4, cardY + 8,
                Argb.alpha(UiStyle.flux(), (0x50 + 0xA0 * pulse) / 255f));
        context.fill(cardX + 1, cardY + HEADER_DIV_Y, cardX + WIDTH - 1,
                cardY + HEADER_DIV_Y + 1, dividerColor());
    }

    /**
     * 取景环模型区：扫描线底纹（横纹 3px 节距）→ Bresenham 圆环 + 四向刻度 →
     * 旋转模型（方块 3D 光照自转 / 扁平物品平面光照静置）
     */
    private void drawReticleZone(OwoUIDrawContext context, ItemStack stack,
                                 @Nullable io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec material,
                                 int cardX, int cardY, float angle) {
        int mx = cardX + MODEL_CX;
        int my = cardY + MODEL_CY;
        for (int sy = my - 31; sy < my + 32; sy += 3) {
            context.fill(mx - 32, sy, mx + 32, sy + 1, scanlineColor());
        }
        PixelShapes.circle(context, mx, my, RING_R, ringColor());
        context.fill(mx, my - RING_R - 5, mx + 1, my - RING_R - 1, tickColor());
        context.fill(mx, my + RING_R + 1, mx + 1, my + RING_R + 5, tickColor());
        context.fill(mx - RING_R - 5, my, mx - RING_R - 1, my + 1, tickColor());
        context.fill(mx + RING_R + 1, my, mx + RING_R + 5, my + 1, tickColor());
        if (material != null) {
            // 流体/化学品目标：2D 键空间图标铺满取景区（16×3.5=56px，无 3D 自转）
            io.github.madoka520.ae2intelligence.client.gui.browser.MaterialKinds
                    .of(material.kind()).paint(context, material, mx - MODEL_PX / 2, my - MODEL_PX / 2,
                    MODEL_PX, MODEL_PX / 16f);
        } else {
            this.renderModel(context, stack, cardX, cardY, MODEL_CX, MODEL_CY, MODEL_PX, angle);
        }
    }

    /** 参数标注列：五行引线标注（两段式文字 = 暗标签 + 亮值）。标签/锁定值走翻译键，
     *  以解析后的实际文案量宽（值列 maxW 随之自适应，en 更长的标签自动压缩值列） */
    private void drawCallouts(OwoUIDrawContext context, ItemStack stack,
                              @Nullable io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec material,
                              int cardX, int cardY) {
        String name;
        String id;
        if (material != null) {
            name = io.github.madoka520.ae2intelligence.client.gui.browser.MaterialKinds
                    .of(material.kind()).title(material, material.id()).getString();
            id = material.id();
        } else {
            id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            name = stack.getHoverName().getString();
        }
        String shortId = id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
        String[][] rows = {
                {null, name},
                {null, shortId},
                {tr("gui.ae2intelligence.inspector.stored"), String.valueOf(this.screen.inspectorStored)},
                {tr("gui.ae2intelligence.inspector.nodes"), String.valueOf(this.screen.inspectorRowCount)},
                {tr("gui.ae2intelligence.inspector.recipe"), this.screen.inspectorRecipeLocked
                        ? tr("gui.ae2intelligence.inspector.locked")
                        : tr("gui.ae2intelligence.inspector.auto")},
        };
        int[] valueColors = {
                valueBright(),
                valueMuted(),
                this.screen.inspectorStored > 0 ? UiStyle.pattern() : valueBright(),
                valueBright(),
                this.screen.inspectorRecipeLocked ? UiStyle.flux() : valueMuted(),
        };
        var font = Minecraft.getInstance().font;
        for (int i = 0; i < rows.length; i++) {
            int rowY = cardY + 18 + i * 14;          // 文字行顶
            int ty = rowY + 4;                        // 引线/端子对齐文字中线
            // 引线：锚点（环外接圆上，45° 斜段求交）→ 弯点 → 水平段 → 端子竖刻线 → 文字
            int[] anchor = this.anchorOnCircle(cardX, cardY, ty);
            PixelShapes.line(context, anchor[0], anchor[1], cardX + BEND_X, ty, leaderColor());
            context.fill(cardX + BEND_X, ty, cardX + TICK_X, ty + 1, leaderColor());
            context.fill(cardX + TICK_X, ty - 2, cardX + TICK_X + 1, ty + 3, leaderColor());
            // 锚点圆点：3px 实心青 + 白心（发光点观感）
            context.fill(anchor[0] - 1, anchor[1] - 1, anchor[0] + 2, anchor[1] + 2, UiStyle.flux());
            context.fill(anchor[0], anchor[1], anchor[0] + 1, anchor[1] + 1, 0xFFFFFFFF);
            // 两段式文字：暗标签（可空）+ 亮值（值列定宽截断加省略号）
            String label = rows[i][0];
            int vx = cardX + TEXT_X;
            if (label != null) {
                context.drawText(Component.literal(label), vx, rowY, 1.0f, labelColor());
                vx += font.width(label);
            }
            String value = rows[i][1];
            int maxW = cardX + WIDTH - 6 - vx;
            String v = font.plainSubstrByWidth(value, maxW);
            if (!v.equals(value)) {
                v = font.plainSubstrByWidth(value, maxW - 6) + "…";
            }
            context.drawText(Component.literal(v), vx, rowY, 1.0f, valueColors[i]);
        }
    }

    /** 页脚：分隔线 + 左缘 ::SCAN 状态 + 右缘 ROT 自转角读数（方块才有自转） */
    private void drawFooter(OwoUIDrawContext context, int cardX, int cardY, float angle, boolean block) {
        context.fill(cardX + 1, cardY + FOOTER_DIV_Y, cardX + WIDTH - 1,
                cardY + FOOTER_DIV_Y + 1, dividerColor());
        context.drawText(Component.literal("::SCAN OK"),
                cardX + 6, cardY + FOOTER_DIV_Y + 3, 1.0f, footerScanColor());
        var font = Minecraft.getInstance().font;
        String rot = block ? String.format("ROT %03d°", (int) angle % 360) : "ROT --";
        context.drawText(Component.literal(rot),
                cardX + WIDTH - 6 - font.width(rot), cardY + FOOTER_DIV_Y + 3, 1.0f, labelColor());
    }

    /**
     * 引线锚点：从弯点 (BEND_X, ty) 沿 45°（向模型中心方向）步进，与锚点圆
     * （半径 ANCHOR_R）的首个交点——所有斜段恒为 45°（程序生成的规整感）；
     * 行与中心同高时水平直连环右缘。
     */
    private int[] anchorOnCircle(int cardX, int cardY, int tyAbs) {
        int cx = cardX + MODEL_CX;
        int cy = cardY + MODEL_CY;
        int step = Integer.compare(cy, tyAbs);   // +1 = 向下、-1 = 向上、0 = 同高
        if (step == 0) {
            return new int[]{cx + ANCHOR_R, tyAbs};
        }
        int px = cardX + BEND_X;
        int py = tyAbs;
        for (int i = 0; i < 120; i++) {
            px -= 1;
            py += step;
            int dx = px - cx;
            int dy = py - cy;
            if (dx * dx + dy * dy <= ANCHOR_R * ANCHOR_R) {
                return new int[]{px, py};
            }
        }
        return new int[]{cx + ANCHOR_R * 7 / 10, tyAbs};   // 兜底（几何上不可达）
    }

    /** 卡框：面板底 + 青暗四边 + 主题青四角括号（全息取景框观感；小框用短括号防挤满） */
    private void drawFrame(OwoUIDrawContext context, int x, int y, int w, int h) {
        context.fill(x, y, x + w, y + h, UiStyle.panelBg());
        context.fill(x, y, x + w, y + 1, UiStyle.panelBorder());
        context.fill(x, y + h - 1, x + w, y + h, UiStyle.panelBorder());
        context.fill(x, y, x + 1, y + h, UiStyle.panelBorder());
        context.fill(x + w - 1, y, x + w, y + h, UiStyle.panelBorder());
        int b = UiStyle.flux();
        int l = w >= 100 ? 8 : 5;   // 大卡 8px 括号；18px 小框 5px 短括号
        context.fill(x, y, x + l, y + 1, b);
        context.fill(x, y, x + 1, y + l, b);
        context.fill(x + w - l, y, x + w, y + 1, b);
        context.fill(x + w - 1, y, x + w, y + l, b);
        context.fill(x, y + h - 1, x + l, y + h, b);
        context.fill(x, y + h - l, x + 1, y + h, b);
        context.fill(x + w - l, y + h - 1, x + w, y + h, b);
        context.fill(x + w - 1, y + h - l, x + w, y + h, b);
    }

    /**
     * 渲染物品模型（owo ItemComponent 同款管线）。baseX/baseY 为绘制基点（小方框
     * 或卡片左上角），cx/cy 为基点坐标系内的模型视口中心——平移链的平移点语义是
     * 左上角，这里换算成 cx-sizePx/2（见类注释的偏移实锤）。
     */
    private void renderModel(OwoUIDrawContext context, ItemStack stack,
                             int baseX, int baseY, int cx, int cy, int sizePx, float yRot) {
        var mc = Minecraft.getInstance();
        if (stack.getItem() instanceof BlockItem) {
            Lighting.setupFor3DItems();
        } else {
            Lighting.setupForFlatItems();
        }
        var pose = context.pose();
        pose.pushPose();
        pose.translate(baseX + cx - sizePx / 2.0, baseY + cy - sizePx / 2.0, 100);
        float s = sizePx / 16f;
        pose.scale(s, s, 1);
        pose.translate(8, 8, 0);
        if (yRot != 0) {
            pose.mulPose(Axis.YP.rotationDegrees(yRot));
        }
        pose.scale(16, -16, 16);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.GUI, 0xF000F0,
                OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, 0);
        buffers.endBatch();
        pose.popPose();
        Lighting.setupFor3DItems();
    }

    /** 方框内居中单字（空目标占位 "?"；墨迹补偿 +1 同 GlyphSlotButton） */
    private void drawCenteredGlyph(OwoUIDrawContext context, String text, int x, int y, int box, int color) {
        var font = Minecraft.getInstance().font;
        context.drawText(Component.literal(text),
                x + (box - font.width(text) + 1) / 2,
                y + (box - font.lineHeight + 1) / 2, 1.0f, color);
    }

    /** 翻译键 → 当前语言文案（卡内参数标签；组件管线收 String，构建期解析一次） */
    private static String tr(String key) {
        return Component.translatable(key).getString();
    }
}

package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.ui.HoloPanelDecor;
import io.github.madoka520.ae2intelligence.client.ui.ItemSlot;
import io.github.madoka520.ae2intelligence.menu.PatternCacheMenu;
import io.github.madoka520.ae2intelligence.network.records.ReturnToManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 样板缓存空间的容器屏幕（真实物品栏操作：光标拿放/Shift 快移/拖拽分组都是原版行为）。
 * <p>
 * 缓存<b>无固定上限</b>（满页 54 格自动扩页）。界面是固定 6 行的可视窗口 +
 * <b>右侧滚动条</b>（拖拽滑块或滚轮滚动整行）；滚动状态在菜单层
 * （{@link PatternCacheMenu} 的 CacheView 视图按滚动行映射底层库存，
 * 偏移双端一致——点击索引才对得上），屏幕只画滚动条并把滚轮/拖拽转成滚动请求。
 * 样板物品的输入/输出 tooltip 由 AE2 样板物品自带（悬停即见）。
 */
public class PatternCacheScreen extends AbstractContainerScreen<PatternCacheMenu> {

    /** 滚动条轨道 X（面板内右侧）与宽 */
    private static final int BAR_X = 170;
    private static final int BAR_W = 5;
    /** 材料图标兜底色块（主题紫 19% 透明——查看器不可用/未索引时保底可见） */
    private static final int FALLBACK_TINT = 0x309F6BFF;
    /** 滚动条轨道（白 31% 透明） */
    private static final int SCROLL_TRACK = 0x50FFFFFF;
    /** 滚动条滑块常态色（悬停走面板描边色） */
    private static final int SCROLL_THUMB = 0xFF8A8FA3;

    /** 正在拖拽滚动条滑块 */
    private boolean draggingBar;
    /** 本屏专属的全息装饰实例（vanilla 屏无 owo Surface 通道，renderBg 直调实例 paint；
     *  点亮状态按实例隔离，勿改静态共享——弹窗共绘会互相清空，见 HoloPanelDecor 类注释） */
    private final HoloPanelDecor holoDecor = HoloPanelDecor.holo();

    /** 构造：原版 6 行箱子同规格窗口（176×222），标签位对齐缓存区/玩家背包区 */
    public PatternCacheScreen(PatternCacheMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = 176;
        this.imageHeight = 222;   // 缓存 6 行 + 玩家背包，与原版 6 行箱子同规格
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelX = 8;
        this.inventoryLabelY = this.imageHeight - 94;   // 128：玩家背包首行(139)上方
    }

    /** 界面初始化：注入右上返回按钮（回管理总览，与终端注入按钮同工厂同观感） */
    @Override
    protected void init() {
        super.init();
        // 返回按钮（AE2 图标风格 Icon.BACK，与切换终端界面的注入按钮同观感）：
        // 右上角半格压进面板上缘（骑在边线上，与 TerminalBackButtonHook 同款定位，
        // 2026-09-12 用户定稿"太上面了"——原先整个悬在面板外；窗口极小时夹到 2 防出屏）
        var button = TerminalBackButtonHook.backButton(() -> PacketDistributor.sendToServer(
                new ReturnToManager(this.menu.pos(), this.menu.side())));
        button.setX(this.leftPos + this.imageWidth - 19);
        button.setY(Math.max(2, this.topPos - 9));
        this.addRenderableWidget(button);
    }

    // ---------- 滚动条几何与交互 ----------

    private int barTrackY() {
        return this.topPos + 18;
    }

    /** 滚动轨道高 = 可视行数 × 行高（6 行窗口） */
    private int barTrackH() {
        return (PatternCacheMenu.VISIBLE_SLOTS / 9) * 18;
    }

    /** 滑块高按"可视行/总行"比例缩放轨道，下限 12px 保可抓 */
    private int thumbH() {
        int totalRows = (this.menu.totalSlots() + 8) / 9;
        return Math.max(12, (int) Math.round(this.barTrackH() * Math.min(1.0,
                (double) (PatternCacheMenu.VISIBLE_SLOTS / 9) / Math.max(1, totalRows))));
    }

    /** 滑块纵坐标：当前滚动行在最大滚动中的占比映射到轨道行程 */
    private int thumbY() {
        int travel = this.barTrackH() - this.thumbH();
        return this.barTrackY() + (this.menu.maxScroll() == 0 ? 0
                : (int) Math.round(travel * (this.menu.scrollRows() / (double) this.menu.maxScroll())));
    }

    /** 命中测试：鼠标是否在滚动条热区（轨道两侧各放宽 2px 便于抓取） */
    private boolean insideBar(double mouseX, double mouseY) {
        int x = this.leftPos + BAR_X;
        return mouseX >= x - 2 && mouseX < x + BAR_W + 2
                && mouseY >= this.barTrackY() && mouseY < this.barTrackY() + this.barTrackH();
    }

    /** 左键点中滚动条 → 进入拖拽并立即跳到点击处；其余交超类（槽位点击） */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && this.insideBar(mouseX, mouseY)) {
            this.draggingBar = true;
            this.dragScrollTo(mouseY);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** 拖拽中滑块跟随鼠标纵向位置滚动 */
    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.draggingBar) {
            this.dragScrollTo(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    /** 释放：结束拖拽 */
    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        this.draggingBar = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /** 滑块中心跟随鼠标 → 滚动行（整行吸附；菜单层同步服务端） */
    private void dragScrollTo(double mouseY) {
        int travel = this.barTrackH() - this.thumbH();
        if (travel <= 0) {
            return;
        }
        double t = (mouseY - this.barTrackY() - this.thumbH() / 2.0) / travel;
        int rows = (int) Math.round(Math.max(0.0, Math.min(1.0, t)) * this.menu.maxScroll());
        this.menu.clientScrollTo(rows);
    }

    /** 滚轮整行滚动（一行 9 格；菜单层负责同步服务端偏移） */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) {
            this.menu.clientScrollTo(this.menu.scrollRows() + (scrollY > 0 ? -1 : 1));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // ---------- 渲染 ----------

    /** 全屏暗化渐变打底（不用原版 panorama），其余交超类并补 tooltip */
    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        // 与样板管理界面同款的全屏暗化背景（不用原版 panorama/blur）
        guiGraphics.fillGradient(0, 0, this.width, this.height, UiStyle.SCREEN_BG_TOP, UiStyle.SCREEN_BG_BOTTOM);
        // 面板棋盘格鼠标点亮特效：坐标每帧喂入装饰层（树屏同款）
        HoloPanelDecor.mouse(mouseX, mouseY);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        this.renderTooltip(guiGraphics, mouseX, mouseY);
    }

    /** 缓存槽上的样板显示为<b>产物</b>图标（样板纸千篇一律看不出是什么配方）——
     *  消费槽位自己的显示替身（{@link PatternCacheMenu.CacheSlot#getDisplayStack()}，
     *  AE2 PatternSlot 同款语义）；材料产物（化学品/流体）走查看器渲染器 + 色块兜底；
     *  悬停 tooltip 仍是样板本体（输入/输出清单） */
    @Override
    protected void renderSlot(GuiGraphics guiGraphics, Slot slot) {
        if (slot instanceof PatternCacheMenu.CacheSlot cache) {
            ItemStack display = cache.getDisplayStack();
            if (display != null) {
                guiGraphics.pose().pushPose();
                guiGraphics.pose().translate(0.0F, 0.0F, 100.0F);
                guiGraphics.renderItem(display, slot.x, slot.y);
                guiGraphics.renderItemDecorations(this.font, display, slot.x, slot.y, "");
                guiGraphics.pose().popPose();
                return;
            }
            var material = cache.getDisplayMaterial();
            if (material != null) {
                // 查看器渲染器画在 pose 原点（JEI 的 render 无坐标参数）——先 translate 到
                // 槽位再传 (0,0)（与 MaterialKinds.paint 同款定位；z=100 与物品替身同层）
                guiGraphics.pose().pushPose();
                guiGraphics.pose().translate(slot.x, slot.y, 100.0F);
                boolean rendered;
                if (io.github.madoka520.ae2intelligence.crafting.records.MaterialSpec.FLUID.equals(material.kind())) {
                    var fluid = net.minecraft.core.registries.BuiltInRegistries.FLUID.get(
                            net.minecraft.resources.ResourceLocation.tryParse(material.id()));
                    rendered = fluid != net.minecraft.world.level.material.Fluids.EMPTY
                            && io.github.madoka520.ae2intelligence.client.gui.browser.RecipeBrowsers.get()
                                    .renderFluid(guiGraphics, 0, 0, fluid, (int) Math.max(1, material.amount()));
                } else {
                    rendered = io.github.madoka520.ae2intelligence.client.gui.browser.RecipeBrowsers.get()
                            .renderChemical(guiGraphics, 0, 0, material.id(), material.amount());
                }
                if (!rendered) {
                    // 兜底色块：查看器不可用/未索引时的保底可见（半透明铺满 16×16）
                    guiGraphics.fill(0, 0, 16, 16, FALLBACK_TINT);
                }
                guiGraphics.pose().popPose();
                return;
            }
        }
        super.renderSlot(guiGraphics, slot);
    }

    /** 自绘面板：底色+主题紫描边、槽位 18×18 状态色框（缓存绿/背包灰）、溢出时滚动条 */
    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        // 深色面板底 + 主题紫描边
        guiGraphics.fill(x, y, x + this.imageWidth, y + this.imageHeight, UiStyle.PANEL_BG);
        guiGraphics.fill(x, y, x + this.imageWidth, y + 1, UiStyle.PANEL_BORDER);
        guiGraphics.fill(x, y + this.imageHeight - 1, x + this.imageWidth, y + this.imageHeight, UiStyle.PANEL_BORDER);
        guiGraphics.fill(x, y, x + 1, y + this.imageHeight, UiStyle.PANEL_BORDER);
        guiGraphics.fill(x + this.imageWidth - 1, y, x + this.imageWidth, y + this.imageHeight, UiStyle.PANEL_BORDER);
        // 全息棋盘装饰（实例 paint 直调——vanilla 容器屏没有 owo Surface 通道；
        // 画在槽位框之下，网格不盖物品图标）
        this.holoDecor.paint(guiGraphics, x, y, this.imageWidth, this.imageHeight);
        // 槽位底色 + 状态色描边（缓存格 = 样板绿 / 玩家格 = 原料灰）——坐标固定（滚动在菜单视图层）。
        // 框从 slot 坐标左上 -1 起画 18×18：物品 16×16 由原版画在 slot 坐标上，
        // 这样物品在框内居中留 1px 边（原版纹理格子同几何；曾画在同坐标导致物品贴左上角，用户实锤）
        for (Slot slot : this.menu.slots) {
            drawSlotFrame(guiGraphics, x + slot.x - 1, y + slot.y - 1,
                    slot.index < PatternCacheMenu.VISIBLE_SLOTS ? UiStyle.PATTERN : UiStyle.RAW);
        }
        // 滚动条：轨道 + 滑块（有溢出行才画）
        if (this.menu.maxScroll() > 0) {
            int tx = x + BAR_X;
            guiGraphics.fill(tx, this.barTrackY(), tx + BAR_W, this.barTrackY() + this.barTrackH(), SCROLL_TRACK);
            boolean hover = this.insideBar(mouseX, mouseY) || this.draggingBar;
            guiGraphics.fill(tx, this.thumbY(), tx + BAR_W, this.thumbY() + this.thumbH(),
                    hover ? UiStyle.PANEL_BORDER : SCROLL_THUMB);
        }
    }

    /** 槽位 18×18：半透明底 + 四边 1px 状态色描边（与树界面 ItemSlot 同款观感） */
    private static void drawSlotFrame(GuiGraphics guiGraphics, int x, int y, int frameColor) {
        guiGraphics.fill(x, y, x + 18, y + 18, (frameColor & 0x00FFFFFF) | UiStyle.STATUS_ALPHA);
        guiGraphics.fill(x, y, x + 18, y + 1, frameColor);
        guiGraphics.fill(x, y + 17, x + 18, y + 18, frameColor);
        guiGraphics.fill(x, y, x + 1, y + 18, frameColor);
        guiGraphics.fill(x + 17, y, x + 18, y + 18, frameColor);
    }

    /** 标题与玩家背包标签（主题紫/暗灰） */
    @Override
    protected void renderLabels(GuiGraphics guiGraphics, int x, int y) {
        guiGraphics.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, UiStyle.FLUIX, false);
        guiGraphics.drawString(this.font, this.playerInventoryTitle,
                this.inventoryLabelX, this.inventoryLabelY, UiStyle.DIM_TEXT, false);
    }
}

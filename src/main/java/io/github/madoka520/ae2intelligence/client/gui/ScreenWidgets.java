package io.github.madoka520.ae2intelligence.client.gui;

import appeng.client.gui.Icon;
import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.ui.GlyphSlotButton;
import io.github.madoka520.ae2intelligence.client.ui.ItemSlot;
import io.github.madoka520.ae2intelligence.client.ui.ScaledLabel;
import io.github.madoka520.ae2intelligence.client.ui.owo.component.Components;
import io.github.madoka520.ae2intelligence.client.ui.owo.component.TextBoxComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.container.Containers;
import io.github.madoka520.ae2intelligence.client.ui.owo.container.FlowLayout;
import io.github.madoka520.ae2intelligence.client.ui.owo.container.ScrollContainer;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Color;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.HorizontalAlignment;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Positioning;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Surface;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.VerticalAlignment;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;


/**
 * 界面固定控件的构建（从 SmartTreeScreen 抽出）：搜索行（搜索框/目标格/样板格/黑名单按钮）、
 * 树视口左上角的"依次截断"悬浮按钮、常驻图例行。屏幕的 build() 只保留编排顺序，
 * 控件细节在这里；对屏幕字段的赋值（搜索框、目标格等）沿用同包直写的既有惯例。
 */
final class ScreenWidgets {

    /** 禁示红（黑名单按钮底态图标色/描边；悬停提亮） */
    private static final int PROHIBIT_RED = 0xFFCC5555;
    private static final int PROHIBIT_RED_HOVER = 0xFFFFB3B3;
    /** 禁示按钮悬停底色（红 19% 透明） */
    private static final int PROHIBIT_HOVER_BG = 0x30CC5555;
    /** 收起按钮悬停底色（HUD 同款深空灰蓝） */
    private static final int HOVER_BG = 0xFF3D4759;
    /** 收起角标悬停亮色（近白） */
    private static final int CHEVRON_HOVER = 0xFFE6E6F0;

    /** 工具类只放静态成员，禁止实例化 */
    private ScreenWidgets() {
    }

    /**
     * 查看器底部预留（两个终端界面共用，2026-09-12 响应式定稿）：EMI 的搜索条贴
     * 屏幕底部渲染，面板做满窗口高会把底部内容（背包/图例）顶进它的区域（实锤
     * "底部UI错乱"）——EMI 在场时面板给底部让出 24px；JEI 的搜索在自家右侧栏、
     * 不占共享空间，无查看器同理，两者不预留（UI 与此前完全一致）。树视口/画布
     * 高度从面板高推导，预留自动由树区吸收
     */
    static int viewerBottomReserve() {
        return net.minecraftforge.fml.ModList.get().isLoaded("emi") ? 24 : 0;
    }

    /**
     * 工具行（2026-09-13 布局重排，取代旧"搜索行"）：搜索框占满左侧余量 +
     * 操作按钮组贴右缘，全宽一行——旧版是 162px 窄列居中（搜索框仅 65px 宽，
     * 宽面板两侧大片留白）。构建时赋值到 screen 字段。
     */
    static FlowLayout searchRow(SmartTreeScreen screen, int innerW) {
        var toolbar = Containers.horizontalFlow(Sizing.fixed(innerW), Sizing.fixed(18)).gap(4);
        toolbar.verticalAlignment(VerticalAlignment.CENTER);
        // 搜索框：3 枚按钮（各 18px + 前置间隙 4px）让位后的全部余量，65px 保底。
        // 目标格已并入检查卡（2026-09-13 用户定稿"合并掉"——两者都展示当前目标，
        // 重复；检查卡收起态接管目标格职能：显示目标缩略图 + EMI/JEI 拖放投放区）
        int searchW = Math.max(65, innerW - 3 * (ItemSlot.SIZE + 4));
        screen.searchBox = searchBox(searchW - 2, screen::onSearchChanged);
        toolbar.child(clipSearch(screen.searchBox, searchW));
        screen.blankPatternSlot = screen.slotItem(net.minecraft.world.item.ItemStack.EMPTY, null);
        screen.blankPatternSlot.frameColor(UiStyle.flux());
        toolbar.child(screen.blankPatternSlot);
        // 黑名单按钮：槽位图标按钮（2026-09-13 文字"禁"换矢量禁示图标 🚫——用户定稿）；
        // 悬停保持红色系身份（红图标+红描边提亮）
        var blButton = new GlyphSlotButton(GlyphSlotButton.PROHIBIT,
                PROHIBIT_RED, PROHIBIT_RED_HOVER,
                (UiStyle.hub() & 0x00FFFFFF) | UiStyle.statusAlpha(), UiStyle.hub(),
                PROHIBIT_HOVER_BG, PROHIBIT_RED);
        blButton.tooltip(Component.translatable("gui.ae2intelligence.blacklist.title"));
        blButton.mouseDown().subscribe((mx, my, btn) -> {
            if (btn == 0) {
                if (screen.blacklistPanel.isOpen()) {
                    screen.blacklistPanel.close();
                } else {
                    screen.blacklistPanel.open();
                }
                return true;
            }
            return false;
        });
        toolbar.child(blButton);
        // 批量编码按钮（阶段 C）：为树上还没有样板的物品节点批量生成样板
        //（合成样板 → 分子装配室；处理样板 → 贴着对应机器的供应器）。
        // ItemSlot 与标题行其它按钮同款样式（18px 槽位+描边+图标内缩）——无子件遮挡，
        // 悬停天然工作（旧"容器装图案"结构的双侧订阅换肤已随之删除）
        var batchButton = new ItemSlot(new ItemStack(
                BuiltInRegistries.ITEM.get(ResourceLocation.tryParse("ae2:processing_pattern"))), UiStyle.pattern());
        batchButton.tooltip(java.util.List.of(
                Component.translatable("tooltip.ae2intelligence.batch.title").withStyle(net.minecraft.ChatFormatting.YELLOW),
                Component.translatable("tooltip.ae2intelligence.batch.desc").withStyle(net.minecraft.ChatFormatting.GRAY),
                Component.translatable("tooltip.ae2intelligence.batch.dest").withStyle(net.minecraft.ChatFormatting.GRAY),
                Component.translatable("tooltip.ae2intelligence.batch.gate").withStyle(net.minecraft.ChatFormatting.GRAY),
                Component.literal("::encode_all(batch)").withStyle(net.minecraft.ChatFormatting.DARK_AQUA)));
        batchButton.onLeftClick(screen::onBatchEncode);
        toolbar.child(batchButton);
        return toolbar;
    }

    /** 全息分隔线（1px 青线）：header 与页脚的分区线共用同一观感 */
    static FlowLayout holoDivider(int width) {
        // 与 client/ui/UI.Divider 同一实现——分隔线组件的唯一权威在 UI 门面，这里只留转发
        return io.github.madoka520.ae2intelligence.client.ui.UI.Divider(width);
    }

    /** 搜索框本体（三屏共用：树屏/管理总览/黑名单弹窗）：定宽 + "gui.ae2intelligence.search"
     *  占位文案 + 16px 高（vanilla EditBox 的边框向四周各溢出 1px，视觉高度由
     *  {@link #clipSearch} 的裁剪容器治）。文本变化回调即时重筛（纯客户端视图层） */
    static TextBoxComponent searchBox(int width, java.util.function.Consumer<String> onChanged) {
        var box = Components.textBox(Sizing.fixed(width));
        box.setHint(Component.translatable("gui.ae2intelligence.search"));
        ((io.github.madoka520.ae2intelligence.client.ui.owo.core.Component) (Object) box).verticalSizing(Sizing.fixed(16));
        box.onChanged().subscribe(onChanged::accept);
        return box;
    }

    /** 搜索框外包的 18px 高裁剪容器（双向居中）：EditBox 边框溢出 1px → 部件 16px
     *  视觉 18px，与槽位/按钮严格同高 */
    static FlowLayout clipSearch(TextBoxComponent box, int clipWidth) {
        var clip = Containers.horizontalFlow(Sizing.fixed(clipWidth), Sizing.fixed(18));
        clip.horizontalAlignment(HorizontalAlignment.CENTER);
        clip.verticalAlignment(VerticalAlignment.CENTER);
        clip.child((io.github.madoka520.ae2intelligence.client.ui.owo.core.Component) (Object) box);
        return clip;
    }

    /** 界面面板边界（EMI 面板避让/侧栏定位用，树屏/管理总览同款）：panel = owo 根的第一个子组件 */
    static net.minecraft.client.renderer.Rect2i guiBounds(
            io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIAdapter<?> adapter) {
        if (adapter == null) {
            return null;
        }
        var root = adapter.rootComponent;
        if (root == null || root.children().isEmpty()) {
            return null;
        }
        var panel = root.children().get(0);
        return new net.minecraft.client.renderer.Rect2i(
                panel.x(), panel.y(), panel.width(), panel.height());
    }

    /** E 键关屏守卫（树屏/管理总览共用）：搜索框输入中 E 不关界面——E 走原版
     *  物品栏键会直接关屏。返回 true = 应关屏（调用方 onClose + 消费按键） */
    static boolean eKeyClose(net.minecraft.client.gui.screens.Screen screen, int keyCode) {
        return keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_E
                && !(screen.getFocused() instanceof net.minecraft.client.gui.components.EditBox);
    }

    /**
     * 底部作业坞（2026-09-13 布局重排）：网络存储网格 + 玩家背包网格从顶部窄列
     * 移到底部并排成对——宽度放得下两列 162px 就水平并排（树画布换来约 50px
     * 高度，顶部只剩工具行），窄窗回退上下堆叠（与旧布局同序）。构建时赋值
     * screen 的 storageFlow / playerInvFlow。并排判定 = SmartTreeScreen.wideBottom
     * （与 build 的 fixedBudget 同一权威，勿在此重复写谓词）。
     */
    static io.github.madoka520.ae2intelligence.client.ui.owo.core.Component bottomDock(SmartTreeScreen screen, int innerW) {
        // 网络存储列：:: 区块标签 + 3 行可视滚动网格（9 列 162px）
        var storageCol = Containers.verticalFlow(Sizing.fixed(SmartTreeScreen.GRID_W), Sizing.content());
        storageCol.gap(2);
        storageCol.child(sectionLabel(Component.translatable("gui.ae2intelligence.section.storage")));
        screen.storageFlow = Containers.verticalFlow(Sizing.content(), Sizing.content());
        // 滚动容器用可存取偏移的子类（防 2s 轮询重建子件时 owo 把偏移钳回顶部），
        // 与 Containers.verticalScroll 同构造零默认值差异；resize 重建 UI 时以
        // 存档偏移种子新容器（build 随后的 rebuildGrid 捕获/恢复才不会被 0 覆盖）
        screen.storageScroll = new OffsetScrollContainer(
                Sizing.fixed(SmartTreeScreen.GRID_W + 2), Sizing.fixed(54), screen.storageFlow);
        screen.storageScroll.restore(screen.storageScrollKeep);
        storageCol.child(screen.storageScroll);

        // 玩家背包列：:: 区块标签 + 36 格四行网格
        var invCol = Containers.verticalFlow(Sizing.fixed(SmartTreeScreen.GRID_W), Sizing.content());
        invCol.gap(2);
        invCol.child(sectionLabel(Component.translatable("gui.ae2intelligence.section.inventory")));
        screen.playerInvFlow = Containers.verticalFlow(Sizing.content(), Sizing.content());
        invCol.child(screen.playerInvFlow);

        var zone = Containers.verticalFlow(Sizing.fixed(innerW), Sizing.content());
        zone.horizontalAlignment(HorizontalAlignment.CENTER);
        if (SmartTreeScreen.wideBottom(innerW)) {
            // 并排：两列组成居中对（存储列三行比背包矮一行，顶对齐属正常——
            // 网络物资本来就比背包少一行可视高度）
            var pair = Containers.horizontalFlow(Sizing.content(), Sizing.content());
            pair.gap(8);
            pair.child(storageCol);
            pair.child(invCol);
            zone.child(pair);
        } else {
            var stack = Containers.verticalFlow(Sizing.fixed(SmartTreeScreen.GRID_W), Sizing.content());
            stack.gap(4);
            stack.child(storageCol);
            stack.child(invCol);
            zone.child(stack);
        }
        return zone;
    }

    /** 底部坞的区块标签（:: 终端风小字，青灰弱化，与状态行同款观感；:: 前缀随语言值保留） */
    private static io.github.madoka520.ae2intelligence.client.ui.owo.component.LabelComponent sectionLabel(Component text) {
        var label = Components.label(text);
        label.color(Color.ofRgb(UiStyle.dimText()));
        return label;
    }

    /**
     * "收起"悬浮按钮（绝对定位在树视口左上角，不占流式空间；输入路由的让位守卫见
     * NodeClicks.insideCollapseButton）。左键 = 收起一层配方层（机器行连同材料收进父物品），
     * 右键 = 展开一层；纯客户端视图折叠（foldTree），不影响数据与截断标记。
     */
    static io.github.madoka520.ae2intelligence.client.ui.owo.core.Component collapseButton(SmartTreeScreen screen) {
        // 18×18 槽位图标按钮（2026-09-13 文字"收"换矢量折叠三角 ▲——用户定稿）：
        // 悬停换肤亮底+青描边+图标提亮白，移开还原 HUB 槽位底
        var collapseBtn = new GlyphSlotButton(GlyphSlotButton.CHEVRON_UP,
                UiStyle.flux(), CHEVRON_HOVER,
                (UiStyle.hub() & 0x00FFFFFF) | UiStyle.statusAlpha(), UiStyle.hub(),
                HOVER_BG, UiStyle.flux());
        collapseBtn.positioning(Positioning.absolute(2, 2));
        collapseBtn.tooltip(java.util.List.of(
                Component.translatable("tooltip.ae2intelligence.collapse.left"),
                Component.translatable("tooltip.ae2intelligence.collapse.right")));
        collapseBtn.mouseDown().subscribe((mx, my, btn) -> {
            if (btn == 0 || btn == 1) {
                screen.foldTree(btn == 0 ? -1 : 1);   // 纯本地视图折叠：即时生效，不发包
                return true;
            }
            return false;
        });
        screen.collapseBtnRef = collapseBtn;
        return collapseBtn;
    }

    /**
     * 常驻图例（一排小色块+说明）：只列需要解释的特殊状态——
     * 青(普通配方)/蓝灰(配方节点)一眼可辨，深红(黑名单)在树上根本不会出现，均不列。
     * 行宽定死 = innerW：原 content 自适应在状态文本从占位 {@code ::BOOT} 换成真实
     * 数据（{@code ::NODES:n BLANK:n} 长约 3 倍）后横向溢出面板右缘（2026-09-18
     * 用户实锤）——状态标签吃掉余量并按 maxWidth 截断带省略号，行恒不溢出
     */
    static FlowLayout legendRow(SmartTreeScreen screen, int innerW) {
        var legendRow = Containers.horizontalFlow(Sizing.fixed(innerW), Sizing.content()).gap(7);
        legendRow.verticalAlignment(VerticalAlignment.CENTER);
        // 色块标签走翻译键（宽度按解析后的实际文案动态测量——en 文字更宽时余量自动收紧，
        // 状态标签吃剩的余量，行恒不溢出）
        int legendW = legendPair(legendRow, UiStyle.hub(), Component.translatable("gui.ae2intelligence.legend.multi"));
        legendW += 7 + legendPair(legendRow, UiStyle.truncated(), Component.translatable("gui.ae2intelligence.legend.truncated"));
        legendW += 7 + legendPair(legendRow, UiStyle.pattern(), Component.translatable("gui.ae2intelligence.legend.pattern"));
        legendW += 7 + legendPair(legendRow, UiStyle.flux(), Component.translatable("gui.ae2intelligence.legend.locked"));
        legendW += 7 + legendPair(legendRow, UiStyle.cycle(), Component.translatable("gui.ae2intelligence.legend.cycle"));
        legendW += 7 + legendPair(legendRow, UiStyle.function(), Component.translatable("gui.ae2intelligence.legend.function"));
        legendW += 7 + legendPair(legendRow, UiStyle.raw(), Component.translatable("gui.ae2intelligence.legend.raw"));
        // 系统状态行（图例尾端，:: 终端风）：真实数据（树行数/空白样板）——叙事内一致，
        // cosmicbroth 式监控数据流；屏幕在树数据到达时刷新。宽度 = 行内余量（全定宽
        // 模式，同标题行"定宽占满左侧余量"，NEVER fill 弹簧——实锤翻车在案）；
        // ScaledLabel 溢出时等比缩小字号完整显示一行（NEVER 截断省略号——数据不能丢，
        // 2026-09-18 用户定稿"必须在一行内"）
        int statusW = Math.max(40, innerW - legendW - 7);
        screen.statusLabel = new ScaledLabel()
                .text(Component.literal("::BOOT"))
                .color(UiStyle.dimText());
        screen.statusLabel.horizontalSizing(Sizing.fixed(statusW));
        legendRow.child(screen.statusLabel);
        return legendRow;
    }

    /** 图例单元：6×6 色块 + 说明文字；返回单元宽（色块 6 + 对内 gap 3 + 字宽），供状态标签算余量。
     *  宽度按<b>翻译后</b>的实际文案测量（font.width(解析串)），NEVER 按键名或中文常量估算 */
    private static int legendPair(FlowLayout parent, int color, Component text) {
        var pair = Containers.horizontalFlow(Sizing.content(), Sizing.content()).gap(3);
        pair.verticalAlignment(VerticalAlignment.CENTER);
        var swatch = Containers.horizontalFlow(Sizing.fixed(6), Sizing.fixed(6));
        swatch.surface(Surface.flat(color));
        pair.child(swatch);
        pair.child(io.github.madoka520.ae2intelligence.client.ui.UI.Label(text));
        parent.child(pair);
        return 6 + 3 + net.minecraft.client.Minecraft.getInstance().font.width(text.getString());
    }

    /**
     * "界面设置"按钮（两个终端标题行右缘的设置槽位按钮，2026-12-19）：开/关弹窗由
     *  调用方决定。图标 = AE2 自带的扳手（{@link Icon#WRENCH}——1.20.1 的 AE2
     *  没有齿轮图，扳手 = 设置；见 {@link #paintAe2Cog}）。槽位底/描边/悬停换肤与"收起"按钮同一套
     *  （HUB 槽位底 + 主题色描边）
     */
    static GlyphSlotButton settingsButton(Runnable onClick) {
        var button = new GlyphSlotButton(ScreenWidgets::paintAe2Cog,
                UiStyle.flux(), CHEVRON_HOVER,
                (UiStyle.hub() & 0x00FFFFFF) | UiStyle.statusAlpha(), UiStyle.hub(),
                HOVER_BG, UiStyle.flux());
        button.tooltip(Component.translatable("gui.ae2intelligence.ui_settings"));
        button.mouseDown().subscribe((mx, my, btn) -> {
            if (btn == 0) {
                onClick.run();
                return true;
            }
            return false;
        });
        return button;
    }

    /**
     * AE2 自带的设置图标直接取自 AE2 的 states 图集、现画现染色，
     * 不复制资产：原图 11×11 居中在 16×16 格里，画在以按钮中心为格中心的 16×16
     * 目标区 = 槽位内缩 1px（与物品图标同位）。颜色经 AE2 的 Blitter 写进顶点色
     * （乘到贴图上，原图的明暗保留），不动全局着色状态——深色/浅色两套面板都读得出。
     */
    private static void paintAe2Cog(io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIDrawContext context,
                                    int cx, int cy, int color) {
        Icon.WRENCH.getBlitter().dest(cx - 8, cy - 8).colorArgb(color).blit(context);
    }

    /**
     * 网络存储网格的滚动容器：暴露偏移读写——存储清单 2s 轮询/搜索过滤都会整体
     * 重建 storageFlow 子件，重建瞬间内容高度塌 0，owo 的钳位
     * （{@code scrollOffset = clamp(scrollOffset, 0, maxScroll)}）会把偏移拽回 0
     * 表现为"滚不动，总自己跳回顶部"（2026-10-23 用户实锤）。修法 = 重建前捕获、
     * 重建后恢复（{@code SmartTreeScreen#rebuildGrid}），恢复时把动画位置一并钉住
     * 防回弹。owo 未提供公开偏移访问器，子类化透出 protected 字段。
     */
    static final class OffsetScrollContainer extends ScrollContainer<FlowLayout> {

        OffsetScrollContainer(Sizing horizontalSizing, Sizing verticalSizing, FlowLayout child) {
            super(ScrollContainer.ScrollDirection.VERTICAL, horizontalSizing, verticalSizing, child);
        }

        /** 当前滚动偏移（重建子件前捕获） */
        double offset() {
            return this.scrollOffset;
        }

        /** 恢复滚动偏移：目标位与动画位一起钉住（scrollOffset 是钳位目标，
         *  currentScrollPosition 是渲染用的动画位，只钉目标会看到一段回弹飞行动画） */
        void restore(double value) {
            this.scrollOffset = value;
            this.currentScrollPosition = value;
        }
    }
}

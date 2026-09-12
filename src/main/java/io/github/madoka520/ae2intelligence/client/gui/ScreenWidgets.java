package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.network.SmartTreeNetwork;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.Positioning;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * 界面固定控件的构建（从 SmartTreeScreen 抽出）：搜索行（搜索框/目标格/样板格/黑名单按钮）、
 * 树视口左上角的"依次截断"悬浮按钮、常驻图例行。屏幕的 build() 只保留编排顺序，
 * 控件细节在这里；对屏幕字段的赋值（搜索框、目标格等）沿用同包直写的既有惯例。
 */
final class ScreenWidgets {

    /** 工具类只放静态成员，禁止实例化 */
    private ScreenWidgets() {
    }

    /**
     * 弹性占位（flex spacer）：水平流里吸收剩余宽度——"标题居左 + 按钮组靠右"的
     * space-between 惯用法（owo 的 FlowLayout 本就是 flexbox，缺的只是占位件）。
     * 行内对齐<b>NEVER</b>再手工 {@code Positioning.absolute} 算坐标
     * （"右缘 = 宽度-按钮宽"的心算两次实锤：PatternManage 两按钮重叠、BlacklistPanel
     * 的 208-14 硬编码）；绝对定位仅限画布角落悬浮这类单元素覆盖（见 collapseButton）
     */
    /** 弹性占位（{@code Sizing.fill()} 弹簧，等价 CSS flex 弹性中间件）。<b>⚠️ 暂勿使用</b>：
     *  2026-09-12 实锤，本模组运行环境（owo 0.12.15.5-beta.1+1.21）里把 fill 子件放进
     *  横向流后，同排后续按钮被推出面板外消失（MountingHelper.inflateWithExpand 的
     *  字节码已逐条核验、算法无缺陷，真实成因未定）——右侧贴边布局一律改用
     *  "标题定宽占满左侧"的全定宽方案（PatternManageScreen 标题行），当前无使用方 */
    static io.wispforest.owo.ui.core.Component spacer() {
        return Containers.verticalFlow(Sizing.fill(), Sizing.fixed(1));
    }

    /** 搜索行：搜索框 + 目标格 + 空白样板格 + 黑名单按钮（收窄搜索框给按钮腾位），构建时赋值到 screen 字段 */
    static FlowLayout searchRow(SmartTreeScreen screen) {
        var searchRow = Containers.horizontalFlow(Sizing.content(), Sizing.content()).gap(3);
        screen.searchBox = Components.textBox(Sizing.fixed(65));
        // 占位文案（复活 gui.ae2intelligence.search 语言键；owo TextBox 是 vanilla EditBox 子类）
        screen.searchBox.setHint(Component.translatable("gui.ae2intelligence.search"));
        // vanilla EditBox 的边框向四周各溢出 1px（部件 16px → 视觉 18px），
        // 再包一个 18px 高的裁剪容器居中放置，保证视觉高度与格子严格一致
        ((io.wispforest.owo.ui.core.Component) (Object) screen.searchBox).verticalSizing(Sizing.fixed(16));
        screen.searchBox.onChanged().subscribe(screen::onSearchChanged);
        var searchClip = Containers.horizontalFlow(Sizing.fixed(67), Sizing.fixed(18));
        searchClip.horizontalAlignment(HorizontalAlignment.CENTER);
        searchClip.verticalAlignment(VerticalAlignment.CENTER);
        searchClip.child((io.wispforest.owo.ui.core.Component) (Object) screen.searchBox);
        searchRow.child(searchClip);
        screen.targetItem = screen.slotItem(net.minecraft.world.item.ItemStack.EMPTY, null);
        searchRow.child(screen.targetItem);
        screen.blankPatternSlot = screen.slotItem(net.minecraft.world.item.ItemStack.EMPTY, null);
        screen.blankPatternSlot.frameColor(UiStyle.FLUIX);
        searchRow.child(screen.blankPatternSlot);
        // 黑名单按钮：与"收"/WUT 切换按钮同款 18×18 槽位观感（2026-09-12 用户定稿
        //"样式改成一样的"）；悬停保持红色系身份（红底+红描边+文字提亮）
        var blButton = Containers.horizontalFlow(Sizing.fixed(18), Sizing.fixed(18));
        blButton.surface(Surface.flat((UiStyle.HUB & 0x00FFFFFF) | UiStyle.STATUS_ALPHA)
                .and(Surface.outline(UiStyle.HUB)));
        blButton.horizontalAlignment(HorizontalAlignment.CENTER);
        blButton.verticalAlignment(VerticalAlignment.CENTER);
        var blLabel = Components.label(Component.literal("禁")).color(Color.ofRgb(0xFFCC5555));
        blButton.child(blLabel);
        blButton.tooltip(Component.literal("黑名单管理"));
        // 悬停特效：红调底+红描边+文字提亮（与"禁"字同色系），移开恢复槽位底色
        blButton.mouseEnter().subscribe(() -> {
            blButton.surface(Surface.flat(0x30CC5555).and(Surface.outline(0xFFCC5555)));
            blLabel.color(Color.ofRgb(0xFFFFB3B3));
        });
        blButton.mouseLeave().subscribe(() -> {
            blButton.surface(Surface.flat((UiStyle.HUB & 0x00FFFFFF) | UiStyle.STATUS_ALPHA)
                    .and(Surface.outline(UiStyle.HUB)));
            blLabel.color(Color.ofRgb(0xFFCC5555));
        });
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
        searchRow.child(blButton);
        // 批量编码按钮（阶段 C）：为树上还没有样板的物品节点批量生成样板
        //（合成样板 → 分子装配室；处理样板 → 贴着对应机器的供应器）
        var batchButton = Containers.horizontalFlow(Sizing.fixed(18), Sizing.fixed(18));
        batchButton.horizontalAlignment(HorizontalAlignment.CENTER);
        batchButton.verticalAlignment(VerticalAlignment.CENTER);
        batchButton.child(Components.item(new ItemStack(
                        BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:processing_pattern"))))
                .sizing(Sizing.fixed(16), Sizing.fixed(16)));
        batchButton.mouseEnter().subscribe(() -> batchButton.surface(Surface.flat(0x3066C489)));
        batchButton.mouseLeave().subscribe(() -> batchButton.surface(Surface.flat(0x00000000)));
        batchButton.mouseDown().subscribe((mx, my, btn) -> {
            if (btn == 0) {
                screen.onBatchEncode();
                return true;
            }
            return false;
        });
        searchRow.child(batchButton);
        return searchRow;
    }

    /**
     * "收起"悬浮按钮（绝对定位在树视口左上角，不占流式空间；输入路由的让位守卫见
     * NodeClicks.insideCollapseButton）。左键 = 收起一层配方层（机器行连同材料收进父物品），
     * 右键 = 展开一层；纯客户端视图折叠（foldTree），不影响数据与截断标记。
     */
    static io.wispforest.owo.ui.core.Component collapseButton(SmartTreeScreen screen) {
        screen.collapseLabel = Components.label(Component.literal("收"))
                .color(Color.ofRgb(UiStyle.PANEL_BORDER));
        // 与 WUT 切换按钮（ItemSlot）同款槽位观感：18×18、HUB 状态色底+描边
        //（2026-09-12 用户定稿"样式改成和切换按钮的一样"；保留"收"字与悬停高亮）
        var collapseBtn = Containers.horizontalFlow(Sizing.fixed(18), Sizing.fixed(18));
        collapseBtn.surface(Surface.flat((UiStyle.HUB & 0x00FFFFFF) | UiStyle.STATUS_ALPHA)
                .and(Surface.outline(UiStyle.HUB)));
        collapseBtn.horizontalAlignment(HorizontalAlignment.CENTER);
        collapseBtn.verticalAlignment(VerticalAlignment.CENTER);
        collapseBtn.child(screen.collapseLabel);
        collapseBtn.positioning(Positioning.absolute(2, 2));
        collapseBtn.tooltip(Component.literal("左键：收起一层（机器行连同材料） / 右键：展开一层（仅视图折叠，不影响右键节点的截断标记）"));
        // 悬停特效：亮底 + 主题紫描边 + 文字提亮（与选中机器的高亮色呼应），移开还原
        collapseBtn.mouseEnter().subscribe(() -> {
            collapseBtn.surface(Surface.flat(0xFF3D4759).and(Surface.outline(UiStyle.FLUIX)));
            screen.collapseLabel.color(Color.ofRgb(0xFFE6E6F0));
        });
        collapseBtn.mouseLeave().subscribe(() -> {
            collapseBtn.surface(Surface.flat((UiStyle.HUB & 0x00FFFFFF) | UiStyle.STATUS_ALPHA)
                    .and(Surface.outline(UiStyle.HUB)));
            screen.collapseLabel.color(Color.ofRgb(UiStyle.PANEL_BORDER));
        });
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
     * 无线通用终端切换悬浮按钮（仅经 WUT 打开的会话显示——普通终端不应有，2026-09-12
     * 用户定稿）：绝对定位在树视口<b>右上角</b>——与 ae2wtlib 自家无线终端的切换按钮
     * 位置对齐（同日用户指图定稿"别的无线终端的按钮是在这里的"；更早曾放"收"按钮下方、
     * 更早塞搜索行溢出，均已否决）。外包 18×18 tooltip 容器（ItemSlot 自带 tooltip 在
     * 画布悬浮位不显示，容器层 tooltip 已验证可用）。
     */
    @Nullable
    static io.wispforest.owo.ui.core.Component wutCycleButton(SmartTreeScreen screen) {
        if (!screen.viaWut) {
            return null;
        }
        var button = WutCycleUi.button();
        if (button == null) {
            return null;
        }
        var holder = Containers.horizontalFlow(Sizing.fixed(18), Sizing.fixed(18));
        holder.child(button);
        // 右上角：树视口宽 = contentW + 2（treeArea 同宽），按钮贴右缘留 4px、顶留 2px
        holder.positioning(Positioning.absolute(screen.contentW + 2 - 22, 2));
        holder.tooltip(WutCycleUi.tooltipLines(WutCycleUi.wutIcon()));
        screen.wutBtnRef = holder;
        return holder;
    }

    /**
     * 常驻图例（一排小色块+说明）：只列需要解释的特殊状态——
     * 青(普通配方)/蓝灰(配方节点)一眼可辨，深红(黑名单)在树上根本不会出现，均不列
     */
    static FlowLayout legendRow() {
        var legendRow = Containers.horizontalFlow(Sizing.content(), Sizing.content()).gap(7);
        legendRow.verticalAlignment(VerticalAlignment.CENTER);
        legendPair(legendRow, UiStyle.HUB, "多配方");
        legendPair(legendRow, UiStyle.TRUNCATED, "截断");
        legendPair(legendRow, UiStyle.PATTERN, "已有样板");
        legendPair(legendRow, UiStyle.FLUIX, "已锁定");
        legendPair(legendRow, UiStyle.CYCLE, "环");
        legendPair(legendRow, UiStyle.FUNCTION, "函数");
        legendPair(legendRow, UiStyle.RAW, "原料");
        return legendRow;
    }

    /** 图例单元：6×6 色块 + 说明文字 */
    private static void legendPair(FlowLayout parent, int color, String text) {
        var pair = Containers.horizontalFlow(Sizing.content(), Sizing.content()).gap(3);
        pair.verticalAlignment(VerticalAlignment.CENTER);
        var swatch = Containers.horizontalFlow(Sizing.fixed(6), Sizing.fixed(6));
        swatch.surface(Surface.flat(color));
        pair.child(swatch);
        pair.child(Components.label(Component.literal(text)));
        parent.child(pair);
    }
}

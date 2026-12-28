package io.github.madoka520.ae2intelligence.client.gui;

import io.github.madoka520.ae2intelligence.client.ui.UiStyle;
import io.github.madoka520.ae2intelligence.client.ui.widget.TreeGraph;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** 极简呈现器：样板 = 绿色图标节点（网络已有样板的语义色）；类型分组框顶题 = 机器图标 + 类型名 */
final class PatternGraphPresenter implements TreeGraph.Presenter<PatternNode> {

    /** 所属的样板管理总览屏（读各模组分组框的显示信息、配方类型的本地化名） */
    private final PatternManageScreen screen;

    PatternGraphPresenter(PatternManageScreen screen) {
        this.screen = screen;
    }

    @Override
    public ItemStack icon(PatternNode data) {
        return data.icon();
    }

    @Override
    public String text(PatternNode data) {
        return "";
    }

    @Override
    public boolean customPaint(PatternNode data) {
        return false;
    }

    @Override
    public void paint(OwoUIDrawContext context, PatternNode data, int sx, int sy, int size, float zoom) {
    }

    @Override
    public int badge(PatternNode data) {
        return 0;
    }

    @Override
    public int color(PatternNode data) {
        return data.isReference() ? UiStyle.function() : UiStyle.pattern();
    }

    @Override
    public List<TreeGraph.NodeOption> options(PatternNode data) {
        return List.of();
    }

    @Nullable
    @Override
    public Object branchGroup(PatternNode data) {
        return null;
    }

    @Override
    public String groupTitle(PatternNode data) {
        return data.modId();
    }

    /** 函数折叠（S-42 同语义）：fn="d" 的节点子树画进独立定义框 */
    @Override
    public boolean boxed(PatternNode data) {
        return "d".equals(data.fn());
    }

    /** 组块框顶题自绘：物品图标（模组创造物品栏图标，原版=草方块）→ logo → 名字文字 三级回退 */
    @Override
    public boolean paintGroupHeader(OwoUIDrawContext context, String group, int x, int y,
                                    int height, float zoom) {
        PatternManageScreen.GroupDisplay display = this.screen.modDisplays.get(group);
        if (display == null) {
            return false;
        }
        if (!display.icon().isEmpty()) {
            int ih = Math.min(height, Math.max(8, Math.round(16 * zoom)));
            var pose = context.pose();
            pose.pushPose();
            pose.translate(x, y + (height - ih) / 2.0f, 0);
            float s = ih / 16.0f;
            pose.scale(s, s, 1);
            context.renderItem(display.icon(), 0, 0);
            pose.popPose();
            return true;
        }
        ModLogos.Logo logo = display.logo();
        if (logo != null) {
            int h = Math.max(1, height);
            int w = Math.max(1, (int) Math.round(h * (logo.width() / (double) logo.height())));
            context.blit(logo.texture(), x, y + Math.max(0, (height - h) / 2), w, h,
                    0, 0, logo.width(), logo.height(), logo.width(), logo.height());
            return true;
        }
        float scale = Math.max(0.6f, zoom);
        context.drawText(display.title(),
                x + 2, y + (height - 9 * scale) / 2.0f, scale, UiStyle.hub());
        return true;
    }

    /** 框顶悬停：显示模组名（物品栏显示名，随客户端语言；logo 无文字说明时的补充） */
    @Override
    public List<Component> groupTooltip(String group) {
        PatternManageScreen.GroupDisplay display = this.screen.modDisplays.get(group);
        return display == null
                ? List.of()
                : List.of(display.title().copy().withStyle(ChatFormatting.YELLOW));
    }

    @Override
    public List<Component> tooltip(PatternNode data, @Nullable TreeGraph.NodeOption hoveredOption) {
        var lines = new ArrayList<Component>();
        if (data.isReference()) {
            // 引用节点：名称 + 跳转提示（树屏 FUNCTION 同款文案键）
            lines.add(data.icon().getHoverName());
            lines.add(Component.translatable("tooltip.ae2intelligence.tree.function")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
            lines.add(Component.translatable("tooltip.ae2intelligence.tree.jump_definition")
                    .withStyle(ChatFormatting.GRAY));
            return lines;
        }
        lines.add(data.icon().getHoverName());
        lines.add(Component.translatable("tooltip.ae2intelligence.pattern.type",
                        this.screen.typeTitle(data.def().typeId()))
                .withStyle(ChatFormatting.GRAY));
        if (!data.def().inputs().isEmpty()) {
            lines.add(Component.translatable("tooltip.ae2intelligence.pattern.inputs",
                            itemNames(data.def().inputs()))
                    .withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("tooltip.ae2intelligence.pattern.output", data.def().outputAmount())
                .withStyle(ChatFormatting.GRAY));
        // 手势提示与实际行为同源（树界面 NodeTooltip 同款风格）：右键立即取出 / 双击就地编辑
        lines.add(Component.translatable("tooltip.ae2intelligence.pattern.take").withStyle(ChatFormatting.YELLOW));
        lines.add(Component.translatable("tooltip.ae2intelligence.pattern.edit").withStyle(ChatFormatting.GRAY));
        return lines;
    }

    @Override
    public boolean doubleClickCapable(PatternNode data) {
        // 引用节点不参与编辑（树屏 fn="r" 同语义）——要编辑跳到定义框再双击
        return !data.isReference();   // 节点 = 网络里真实存在的样板，条条可编辑
    }

    @Override
    public String nodeId(PatternNode data) {
        // 身份 = 产物+类型+同内容序号：清单增删只重排 index，内容身份不动——
        // 重建布局动画（TreeGraph 按 nodeId 接续旧位置）与双击身份都靠它稳定
        return "pattern:" + data.def().outputItemId() + "/" + data.def().typeId()
                + "#" + data.ordinal() + data.fn();
    }

    /** 物品 id 清单 → 本地化名（逗号分隔；查不到注册表就显示原始 id） */
    private static String itemNames(List<String> ids) {
        var names = new ArrayList<String>();
        for (String id : ids) {
            var loc = ResourceLocation.tryParse(id);
            var item = loc != null ? BuiltInRegistries.ITEM.get(loc) : Items.AIR;
            names.add(item != Items.AIR ? new ItemStack(item).getHoverName().getString() : id);
        }
        return String.join(", ", names);
    }

}

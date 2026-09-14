package io.github.madoka520.ae2intelligence.client.ui;

import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.OwoUIDrawContext;

/**
 * 加载动画组件（骨架，2026-09-15 建——具体动画形态待用户定稿后填充）：
 * 首次进入面板期间的过渡指示器。首开是全链路冷缓存叠加（服务端建全局配方索引
 * + 全树递归、客户端逐条查 EMI/JEI 分类、收割闭包扫产出配方、大量物品图标首次
 * 烘焙），有一段可感知的空窗/卡顿——本组件负责掩盖等待感。
 * <p>
 * <b>能力边界（诚实声明）</b>：渲染线程上的重活（图标烘焙/分类查询/收割扫描）
 * 会冻结整个渲染循环，动画同样会冻住——它能覆盖的是"网络往返 + 服务端解析"
 * 的空窗；主线程帧卡顿的根治需要后续把重活分帧/预取。
 * <p>
 * 范式同 {@link GlyphSlotButton}：自绘无子件组件（悬停/绘制全归自己，与 owo
 * 布局解耦），动画驱动用系统时间戳（draw 每帧调用，System.currentTimeMillis
 * 计算 phase，与 HoloPanelDecor 的呼吸/衰减同一套做法）。
 */
public class LoadingIndicator extends BaseComponent {

    // TODO(用户定稿): 动画形态（旋转环/扫描线/进度点…）、尺寸、配色、
    //  状态文本 API（如 setLoading(boolean)/setStatus(String)）、挂载位置
    //  （树区覆盖层 or 面板全局遮罩）——内容待定后填充

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTick, float delta) {
        // TODO(用户定稿): 每帧自绘加载动画（System.currentTimeMillis 驱动 phase）
    }
}

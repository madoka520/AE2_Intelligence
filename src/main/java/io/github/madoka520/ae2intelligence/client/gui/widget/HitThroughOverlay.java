package io.github.madoka520.ae2intelligence.client.gui.widget;

import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.core.Component;
import io.wispforest.owo.ui.core.Sizing;

/**
 * 树区悬浮控件覆盖层：与树区同尺寸、承载"收"/WUT/检查卡等绝对定位悬浮件——
 * <b>空白区域不吞命中</b>（{@link #childAt} 只在真正命中子件时返回，否则 null），
 * 悬停/tooltip 穿透到下面的树画布（2026-09-14 实锤：全尺寸普通容器会让 owo 的
 * tooltip 派发命中覆盖层自身，树节点的 tooltip 全部消失——树视口的点击/拖拽输入
 * 不受影响，那部分本就走屏幕级直路由不经 childAt）。
 */
public class HitThroughOverlay extends FlowLayout {

    public HitThroughOverlay(Sizing horizontal, Sizing vertical) {
        super(horizontal, vertical, Algorithm.VERTICAL);
    }

    /** 命中只认子件：子件未覆盖的区域返回 null（悬停让给下层组件），不给"自己" */
    @Override
    public Component childAt(int x, int y) {
        for (Component child : this.children()) {
            if (child instanceof io.wispforest.owo.ui.core.ParentComponent parent) {
                Component hit = parent.childAt(x, y);
                if (hit != null) {
                    return hit;
                }
            } else if (child.isInBoundingBox(x, y)) {
                return child;
            }
        }
        return null;
    }
}

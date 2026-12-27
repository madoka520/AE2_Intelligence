package io.github.madoka520.ae2intelligence.client.ui.owo.core;

import java.util.List;

/** 带子件的容器（与 owo 同名）：在 {@link Component} 之上加内边距 / 表面 / 对齐 / 子件管理 */
public interface ParentComponent extends Component {

    ParentComponent verticalAlignment(VerticalAlignment alignment);

    VerticalAlignment verticalAlignment();

    ParentComponent horizontalAlignment(HorizontalAlignment alignment);

    HorizontalAlignment horizontalAlignment();

    ParentComponent padding(Insets padding);

    Insets padding();

    ParentComponent surface(Surface surface);

    Surface surface();

    /** 子件（加入顺序） */
    List<Component> children();

    /** 摘掉子件 */
    ParentComponent removeChild(Component child);
}

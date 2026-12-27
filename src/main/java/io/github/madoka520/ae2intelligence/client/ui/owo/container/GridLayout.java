package io.github.madoka520.ae2intelligence.client.ui.owo.container;

import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.base.BaseParentComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Component;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.HorizontalAlignment;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Insets;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Size;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.VerticalAlignment;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Sizing;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Surface;

import javax.annotation.Nullable;

/** 网格布局（与 owo 同名）：行列数构造时定死，每格一个子件；列宽 = 该列最宽的子件，行高 = 该行最高的子件 */
public class GridLayout extends BaseParentComponent {

    /** 行数 */
    protected final int rows;

    /** 列数 */
    protected final int columns;

    /** 各格的子件（按行列下标） */
    @Nullable
    protected final Component[][] cells;

    public GridLayout(Sizing horizontalSizing, Sizing verticalSizing, int rows, int columns) {
        this.horizontalSizing = horizontalSizing;
        this.verticalSizing = verticalSizing;
        this.rows = rows;
        this.columns = columns;
        this.cells = new Component[rows][columns];
    }

    /** 放子件到 (row, column)；该格已有子件则先换掉 */
    public GridLayout child(Component child, int row, int column) {
        Component previous = this.cells[row][column];
        if (previous != null) {
            this.forget(previous);
        }
        this.cells[row][column] = child;
        this.adopt(child);
        return this;
    }

    /** 取走 (row, column) 的子件 */
    public GridLayout removeChild(int row, int column) {
        Component previous = this.cells[row][column];
        if (previous != null) {
            this.cells[row][column] = null;
            this.forget(previous);
        }
        return this;
    }

    @Override
    public GridLayout removeChild(Component child) {
        for (int row = 0; row < this.rows; row++) {
            for (int column = 0; column < this.columns; column++) {
                if (this.cells[row][column] == child) {
                    this.cells[row][column] = null;
                }
            }
        }
        super.removeChild(child);
        return this;
    }

    @Override
    public GridLayout gap(int gap) {
        super.gap(gap);
        return this;
    }

    @Override
    public GridLayout padding(Insets padding) {
        super.padding(padding);
        return this;
    }

    @Override
    public GridLayout surface(Surface surface) {
        super.surface(surface);
        return this;
    }

    @Override
    public GridLayout horizontalAlignment(HorizontalAlignment alignment) {
        super.horizontalAlignment(alignment);
        return this;
    }

    @Override
    public GridLayout verticalAlignment(VerticalAlignment alignment) {
        super.verticalAlignment(alignment);
        return this;
    }

    // ---------- 布局 ----------

    /** 各列宽度（该列最宽子件的占位，含外边距） */
    private int[] columnWidths() {
        int[] widths = new int[this.columns];
        for (int row = 0; row < this.rows; row++) {
            for (int column = 0; column < this.columns; column++) {
                Component child = this.cells[row][column];
                if (child != null) {
                    widths[column] = Math.max(widths[column], base(child).measure().width() + child.margins().horizontal());
                }
            }
        }
        return widths;
    }

    /** 各行高度 */
    private int[] rowHeights() {
        int[] heights = new int[this.rows];
        for (int row = 0; row < this.rows; row++) {
            for (int column = 0; column < this.columns; column++) {
                Component child = this.cells[row][column];
                if (child != null) {
                    heights[row] = Math.max(heights[row], base(child).measure().height() + child.margins().vertical());
                }
            }
        }
        return heights;
    }

    @Override
    protected int determineHorizontalContentSize(Sizing sizing) {
        int total = 0;
        for (int width : this.columnWidths()) {
            total += width;
        }
        return total + this.gap * Math.max(0, this.columns - 1) + this.padding.horizontal();
    }

    @Override
    protected int determineVerticalContentSize(Sizing sizing) {
        int total = 0;
        for (int height : this.rowHeights()) {
            total += height;
        }
        return total + this.gap * Math.max(0, this.rows - 1) + this.padding.vertical();
    }

    @Override
    public void layout(Size space) {
        super.layout(space);
        int[] widths = this.columnWidths();
        int[] heights = this.rowHeights();
        int originX = this.x + this.padding.left;
        int originY = this.y + this.padding.top;
        int y = originY;
        for (int row = 0; row < this.rows; row++) {
            int x = originX;
            for (int column = 0; column < this.columns; column++) {
                Component child = this.cells[row][column];
                if (child != null) {
                    BaseComponent component = base(child);
                    Insets margins = child.margins();
                    component.layout(Size.of(
                            Math.max(0, widths[column] - margins.horizontal()),
                            Math.max(0, heights[row] - margins.vertical())));
                    component.moveTo(x + margins.left, y + margins.top);
                }
                x += widths[column] + this.gap;
            }
            y += heights[row] + this.gap;
        }
        // 网格里没有绝对定位 / 覆盖层子件的摆放语义：一律按格子摆
        this.refreshDrawingOrder();
    }
}

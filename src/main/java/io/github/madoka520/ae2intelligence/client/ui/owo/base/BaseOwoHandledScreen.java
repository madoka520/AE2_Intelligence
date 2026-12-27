package io.github.madoka520.ae2intelligence.client.ui.owo.base;

import io.github.madoka520.ae2intelligence.client.ui.owo.component.TextBoxComponent;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.Component;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.OwoUIAdapter;
import io.github.madoka520.ae2intelligence.client.ui.owo.core.ParentComponent;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

import javax.annotation.Nullable;

/**
 * 用界面树组装的容器屏幕（与 owo 同名）：菜单里可以没有槽位（本项目的两个终端用一个空壳菜单占位，
 * 只为了走原版容器屏的打开 / 关闭链路）。子类提供根容器的构造方式和界面组装。
 * <p>
 * 与原版容器屏的差别：不画原版的模糊背景和暗底（屏幕自己在 render 里画背景，再调 super），
 * 整个屏幕都是界面区；鼠标 / 键盘先交给界面树，没被处理再走原版。
 */
public abstract class BaseOwoHandledScreen<R extends ParentComponent, M extends AbstractContainerMenu>
        extends AbstractContainerScreen<M> {

    /** 界面树的宿主（init 时按需创建） */
    @Nullable
    protected OwoUIAdapter<R> uiAdapter;

    protected BaseOwoHandledScreen(M menu, Inventory inventory, net.minecraft.network.chat.Component title) {
        super(menu, inventory, title);
    }

    /** 根容器怎么建（通常 {@code OwoUIAdapter.create(this, Containers::verticalFlow)}） */
    protected abstract OwoUIAdapter<R> createAdapter();

    /** 组装界面（适配器为 null 时才会被调用：窗口尺寸变化时子类把适配器置空即触发重建） */
    protected abstract void build(R rootComponent);

    @Override
    protected void init() {
        super.init();
        // 整个屏幕都是界面区：原版容器屏按贴图尺寸居中的那套布局不用
        this.imageWidth = this.width;
        this.imageHeight = this.height;
        if (this.uiAdapter == null) {
            this.uiAdapter = this.createAdapter();
            this.build(this.uiAdapter.rootComponent);
            this.uiAdapter.inflateAndMount();
        } else {
            this.uiAdapter.moveAndResize(0, 0, this.width, this.height);
        }
    }

    /** 界面根容器（子类的 {@code uiRoot()} 转发到这里） */
    public R uiRoot() {
        if (this.uiAdapter == null) {
            throw new IllegalStateException("界面还没初始化");
        }
        return this.uiAdapter.rootComponent;
    }

    // ---------- 绘制 ----------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        if (this.uiAdapter != null) {
            this.uiAdapter.render(graphics, mouseX, mouseY, delta);
        }
    }

    /** 背景（模糊 + 暗底）不画：屏幕在调 super.render 之前自己画了 */
    @Override
    public void renderBackground(GuiGraphics graphics) {
    }

    /** 原版容器贴图：没有 */
    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
    }

    /** 原版容器上的文字标签：没有 */
    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
    }

    // ---------- 输入：先给界面树 ----------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return this.uiAdapter != null && this.uiAdapter.mouseClicked(mouseX, mouseY, button)
                || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return this.uiAdapter != null && this.uiAdapter.mouseReleased(mouseX, mouseY, button)
                || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return this.uiAdapter != null && this.uiAdapter.mouseDragged(mouseX, mouseY, button, dragX, dragY)
                || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    /** 1.20.1 的四参滚轮最终落到这里 */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        return this.uiAdapter != null && this.uiAdapter.mouseScrolled(mouseX, mouseY, 0, scrollY)
                || super.mouseScrolled(mouseX, mouseY, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return this.uiAdapter != null && this.uiAdapter.keyPressed(keyCode, scanCode, modifiers)
                || super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return this.uiAdapter != null && this.uiAdapter.charTyped(codePoint, modifiers)
                || super.charTyped(codePoint, modifiers);
    }

    /** 焦点在搜索框上时，原版看到的"聚焦控件"就是那个 EditBox（E 键守卫按它判断） */
    @Override
    public GuiEventListener getFocused() {
        io.github.madoka520.ae2intelligence.client.ui.owo.core.Component focused = this.uiAdapter == null ? null : this.uiAdapter.focusHandler().focused();
        if (focused instanceof TextBoxComponent textBox) {
            GuiEventListener editBox = textBox.editBox();
            if (editBox != null) {
                return editBox;
            }
        }
        return super.getFocused();
    }

    @Override
    public void removed() {
        if (this.uiAdapter != null) {
            this.uiAdapter.dispose();
        }
        super.removed();
    }
}

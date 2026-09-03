package io.github.madoka520.ae2intelligence.parts;

import appeng.api.parts.IPartItem;
import appeng.helpers.IPatternTerminalMenuHost;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.parts.encoding.PatternEncodingTerminalPart;
import io.github.madoka520.ae2intelligence.container.SmartTreeMenu;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * 智能样板编码终端的部件本体。
 * <p>
 * 继承 AE2 的样板编码终端部件（保留全部编码逻辑与 NBT 结构，供阶段 C 批量编码调用），
 * 右键直接打开智能合成树浏览器。世界模型沿用 AE2 原版三态模型，与原版外观严格一致。
 */
public class PartSmartPatternEncodingTerminal extends PatternEncodingTerminalPart {

    public PartSmartPatternEncodingTerminal(IPartItem<?> partItem) {
        super(partItem);
    }

    @Override
    public boolean onUseWithoutItem(Player player, Vec3 pos) {
        if (!isClientSide()) {
            MenuOpener.open(SmartTreeMenu.TYPE, player, MenuLocators.forPart(this));
        }
        return true;
    }
}

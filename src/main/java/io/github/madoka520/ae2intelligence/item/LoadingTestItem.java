package io.github.madoka520.ae2intelligence.item;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 加载动画测试物品（2026-09-15，开发期验收用）：右键打开加载动画预览屏
 * （三档尺寸常驻循环，见 client/gui/LoadingPreviewScreen）——树屏的真实加载
 * 空窗太短且首开卡顿会冻结渲染线程，动画观感只能在这样的专用预览屏里验收。
 * <p>
 * 客户端分支引用 {@code LoadingPreviewScreen.open()}：Java 类惰性加载，服务端
 * 永不解析该类（同模组无线物品 open 链路的隔层思路，但本物品无网络无状态，
 * 客户端直开即够）。
 */
public class LoadingTestItem extends Item {

    public LoadingTestItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide) {
            io.github.madoka520.ae2intelligence.client.gui.LoadingPreviewScreen.open();
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide());
    }
}

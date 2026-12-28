package io.github.madoka520.ae2intelligence.block;

import appeng.block.AEBaseEntityBlock;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * <b>样板缓存器</b>方块：样板缓存的实体化载体（2026-10-13 用户定稿"加个样板
 * 缓存器的机器"）。右键打开样板缓存界面（{@code PatternCacheScreen} 原样复用——
 * 54 格滚动视图/原版物品栏语义）；放在 ME 网络上即被批量编码发现（兜底投放/
 * 判重取用，见 {@code PatternBatchEncoder}）。
 * <p>
 * 直开（右键方块）与经管理终端打开的差别只在"返回"按钮：后者带管理终端锚点
 * 可返回总览，前者无锚不显示返回按钮（关屏即回游戏）。
 */
public class PatternCacheBlock extends AEBaseEntityBlock<PatternCacheBlockEntity> {

    public PatternCacheBlock() {
        super(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                .mapColor(net.minecraft.world.level.material.MapColor.COLOR_GRAY)
                .strength(2.2f, 11.0f)
                .requiresCorrectToolForDrops());
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState blockState) {
        return PatternCacheBlockEntity.create(pos, blockState);
    }

    /** 掉落物携带缓存内容（2026-10-14 用户实锤"拆掉后样板全消失"）：把库存序列化进
     *  BLOCK_ENTITY_DATA 组件，放置时 vanilla BlockItem 会经 loadAdditional→loadTag
     *  原样恢复——"拆走方块=整柜随身"（指南承诺的行为）。空缓存不带组件，保持可堆叠 */
    @Override
    public List<ItemStack> getDrops(BlockState state, net.minecraft.world.level.storage.loot.LootParams.Builder builder) {
        var drops = super.getDrops(state, builder);
        if (builder.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY)
                instanceof PatternCacheBlockEntity be && be.hasContents()) {
            var tag = new net.minecraft.nbt.CompoundTag();
            tag.put("Slots", be.handler().serializeNBT(builder.getLevel().registryAccess()));
            var data = net.minecraft.world.item.component.CustomData.of(tag);
            for (var stack : drops) {
                if (stack.is(this.asItem())) {
                    stack.set(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA, data);
                }
            }
        }
        return drops;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (level.getBlockEntity(pos) instanceof PatternCacheBlockEntity be) {
            if (!level.isClientSide()) {
                player.openMenu(new net.minecraft.world.MenuProvider() {
                    @Override
                    public net.minecraft.world.inventory.AbstractContainerMenu createMenu(
                            int id, net.minecraft.world.entity.player.Inventory inv,
                            net.minecraft.world.entity.player.Player p) {
                        // 直开无终端锚：占位锚=本方块位（fromTerminal=false 返回按钮不显示）
                        return new io.github.madoka520.ae2intelligence.block.PatternCacheMenu(
                                id, inv, io.github.madoka520.ae2intelligence.network.records.TerminalAnchor.of(
                                        pos, net.minecraft.core.Direction.NORTH), pos, false);
                    }

                    @Override
                    public net.minecraft.network.chat.Component getDisplayName() {
                        return net.minecraft.network.chat.Component.translatable(
                                "gui.ae2intelligence.pattern_cache");
                    }
                }, buf -> {
                    io.github.madoka520.ae2intelligence.network.records.TerminalAnchor.STREAM_CODEC.encode(buf,
                            io.github.madoka520.ae2intelligence.network.records.TerminalAnchor.of(
                                    pos, net.minecraft.core.Direction.NORTH));
                    buf.writeBlockPos(pos);
                    buf.writeBoolean(false);
                    buf.writeResourceKey(level.dimension());
                });
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }
        return super.useWithoutItem(state, level, pos, player, hitResult);
    }
}

package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.FriendlyByteBuf;
import io.github.madoka520.ae2intelligence.network.codec.ByteBufCodecs;
import io.github.madoka520.ae2intelligence.network.codec.StreamCodec;
import io.github.madoka520.ae2intelligence.network.codec.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.world.item.ItemStack;
import java.util.List;
public record StorageItems(List<ItemStack> stacks) implements CustomPacketPayload {
    public static final Type<StorageItems> TYPE = new Type<>(AE2Intelligence.id("smart_tree_storage"));
    public static final StreamCodec<FriendlyByteBuf, StorageItems> CODEC = StreamCodec.composite(
            ByteBufCodecs.OPTIONAL_ITEM_STACK.apply(ByteBufCodecs.list(2048)), StorageItems::stacks,
            StorageItems::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

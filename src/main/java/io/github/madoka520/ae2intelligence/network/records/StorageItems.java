package io.github.madoka520.ae2intelligence.network.records;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.madoka520.ae2intelligence.AE2Intelligence;
import net.minecraft.world.item.ItemStack;
import java.util.List;
public record StorageItems(List<ItemStack> stacks) implements CustomPacketPayload {
    public static final Type<StorageItems> TYPE = new Type<>(AE2Intelligence.id("smart_tree_storage"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StorageItems> CODEC = StreamCodec.composite(
            ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list(2048)), StorageItems::stacks,
            StorageItems::new);

    /** 载荷类型标识（注册键，见 TYPE） */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

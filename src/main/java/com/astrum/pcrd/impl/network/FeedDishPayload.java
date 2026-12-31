package com.astrum.pcrd.impl.network;

import com.astrum.pcrd.impl.InternalIds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * Client → Server request to feed one dish from the player's inventory to a chosen owned character
 * inside the Character Book.
 *
 * <p>The client names only {@code characterId} and {@code inventorySlot}; the server re-validates
 * ownership, dish tag, affection cap, and per-character daily cooldown authoritatively.
 */
@ApiStatus.Internal
public record FeedDishPayload(ResourceLocation characterId, int inventorySlot)
        implements CustomPacketPayload {

    public static final Type<FeedDishPayload> TYPE = new Type<>(InternalIds.id("feed_dish"));

    public static final StreamCodec<FriendlyByteBuf, FeedDishPayload> STREAM_CODEC =
            StreamCodec.of(FeedDishPayload::encode, FeedDishPayload::decode);

    private static void encode(FriendlyByteBuf buf, FeedDishPayload payload) {
        ResourceLocation.STREAM_CODEC.encode(buf, payload.characterId);
        buf.writeVarInt(payload.inventorySlot);
    }

    private static FeedDishPayload decode(FriendlyByteBuf buf) {
        ResourceLocation id = ResourceLocation.STREAM_CODEC.decode(buf);
        int slot = buf.readVarInt();
        return new FeedDishPayload(id, slot);
    }

    @Override
    public Type<FeedDishPayload> type() {
        return TYPE;
    }
}

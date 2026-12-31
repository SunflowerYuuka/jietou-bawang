package com.astrum.pcrd.impl.network;

import com.astrum.pcrd.impl.InternalIds;
import com.astrum.pcrd.impl.growth.DishFeed;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * Server → Client feedback for an in-book dish feeding attempt so the Character Book displays an
 * inline success or refusal toast without closing the GUI.
 */
@ApiStatus.Internal
public record FeedDishResultPayload(
        ResourceLocation characterId,
        DishFeed.Outcome outcome,
        String dishName,
        int affectionGain,
        boolean tierUp
) implements CustomPacketPayload {

    public static final Type<FeedDishResultPayload> TYPE = new Type<>(InternalIds.id("feed_dish_result"));

    public static final StreamCodec<FriendlyByteBuf, FeedDishResultPayload> STREAM_CODEC =
            StreamCodec.of(FeedDishResultPayload::encode, FeedDishResultPayload::decode);

    private static void encode(FriendlyByteBuf buf, FeedDishResultPayload payload) {
        ResourceLocation.STREAM_CODEC.encode(buf, payload.characterId);
        buf.writeEnum(payload.outcome);
        buf.writeUtf(payload.dishName == null ? "" : payload.dishName, 128);
        buf.writeVarInt(payload.affectionGain);
        buf.writeBoolean(payload.tierUp);
    }

    private static FeedDishResultPayload decode(FriendlyByteBuf buf) {
        ResourceLocation id = ResourceLocation.STREAM_CODEC.decode(buf);
        DishFeed.Outcome outcome = buf.readEnum(DishFeed.Outcome.class);
        String dishName = buf.readUtf(128);
        int gain = buf.readVarInt();
        boolean tierUp = buf.readBoolean();
        return new FeedDishResultPayload(id, outcome, dishName, gain, tierUp);
    }

    @Override
    public Type<FeedDishResultPayload> type() {
        return TYPE;
    }
}

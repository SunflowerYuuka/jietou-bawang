package com.astrum.pcrd.impl.network;

import com.astrum.pcrd.impl.InternalIds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * Client → Server request to forge the signature weapon of {@code characterId} inside the Character Book.
 *
 * <p>Server re-validates ownership, max affection (tier 3), weapon definition, and survival materials.
 */
@ApiStatus.Internal
public record ForgeWeaponPayload(ResourceLocation characterId) implements CustomPacketPayload {

    public static final Type<ForgeWeaponPayload> TYPE = new Type<>(InternalIds.id("forge_weapon"));

    public static final StreamCodec<FriendlyByteBuf, ForgeWeaponPayload> STREAM_CODEC =
            StreamCodec.of(ForgeWeaponPayload::encode, ForgeWeaponPayload::decode);

    private static void encode(FriendlyByteBuf buf, ForgeWeaponPayload payload) {
        ResourceLocation.STREAM_CODEC.encode(buf, payload.characterId);
    }

    private static ForgeWeaponPayload decode(FriendlyByteBuf buf) {
        return new ForgeWeaponPayload(ResourceLocation.STREAM_CODEC.decode(buf));
    }

    @Override
    public Type<ForgeWeaponPayload> type() {
        return TYPE;
    }
}

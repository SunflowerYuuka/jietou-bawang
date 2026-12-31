package com.astrum.pcrd.impl.network;

import com.astrum.pcrd.impl.InternalIds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.ApiStatus;

/**
 * Client → Server trigger for the dedicated signature weapon active-skill keybind.
 */
@ApiStatus.Internal
public record WeaponActivePayload() implements CustomPacketPayload {

    public static final Type<WeaponActivePayload> TYPE = new Type<>(InternalIds.id("weapon_active"));

    public static final StreamCodec<FriendlyByteBuf, WeaponActivePayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {}, buf -> new WeaponActivePayload());

    @Override
    public Type<WeaponActivePayload> type() {
        return TYPE;
    }
}

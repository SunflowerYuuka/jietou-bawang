package com.astrum.pcrd.impl.network;

import com.astrum.pcrd.impl.InternalIds;
import com.astrum.pcrd.impl.weapon.WeaponForge;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * Server → Client feedback for an in-book weapon forging request.
 */
@ApiStatus.Internal
public record ForgeWeaponResultPayload(
        ResourceLocation characterId,
        WeaponForge.Outcome outcome,
        String weaponName
) implements CustomPacketPayload {

    public static final Type<ForgeWeaponResultPayload> TYPE =
            new Type<>(InternalIds.id("forge_weapon_result"));

    public static final StreamCodec<FriendlyByteBuf, ForgeWeaponResultPayload> STREAM_CODEC =
            StreamCodec.of(ForgeWeaponResultPayload::encode, ForgeWeaponResultPayload::decode);

    private static void encode(FriendlyByteBuf buf, ForgeWeaponResultPayload payload) {
        ResourceLocation.STREAM_CODEC.encode(buf, payload.characterId);
        buf.writeEnum(payload.outcome);
        buf.writeUtf(payload.weaponName == null ? "" : payload.weaponName, 128);
    }

    private static ForgeWeaponResultPayload decode(FriendlyByteBuf buf) {
        ResourceLocation id = ResourceLocation.STREAM_CODEC.decode(buf);
        WeaponForge.Outcome outcome = buf.readEnum(WeaponForge.Outcome.class);
        String name = buf.readUtf(128);
        return new ForgeWeaponResultPayload(id, outcome, name);
    }

    @Override
    public Type<ForgeWeaponResultPayload> type() {
        return TYPE;
    }
}

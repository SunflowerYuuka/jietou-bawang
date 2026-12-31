package com.astrum.pcrd.impl.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.jetbrains.annotations.ApiStatus;

/**
 * Persistent & network-synchronized data component carried by an {@code astrum:home_stone} stack.
 *
 * <p>Binds the stone to one specific Guildhouse island ({@link #islandId}, centre coordinates, and
 * owner identity). Cloning the stone with an emerald produces an identical binding so friends can
 * share and co-build on the same Guildhouse island.
 */
@ApiStatus.Internal
public record HomeStoneBinding(
        int islandId,
        UUID ownerUuid,
        String ownerName,
        int centerX,
        int centerZ
) {

    public static final Codec<HomeStoneBinding> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("island_id").forGetter(HomeStoneBinding::islandId),
            UUIDUtil.CODEC.fieldOf("owner_uuid").forGetter(HomeStoneBinding::ownerUuid),
            Codec.STRING.fieldOf("owner_name").forGetter(HomeStoneBinding::ownerName),
            Codec.INT.fieldOf("center_x").forGetter(HomeStoneBinding::centerX),
            Codec.INT.fieldOf("center_z").forGetter(HomeStoneBinding::centerZ)
    ).apply(instance, HomeStoneBinding::new));

    public static final StreamCodec<ByteBuf, HomeStoneBinding> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, HomeStoneBinding::islandId,
            UUIDUtil.STREAM_CODEC, HomeStoneBinding::ownerUuid,
            ByteBufCodecs.STRING_UTF8, HomeStoneBinding::ownerName,
            ByteBufCodecs.VAR_INT, HomeStoneBinding::centerX,
            ByteBufCodecs.VAR_INT, HomeStoneBinding::centerZ,
            HomeStoneBinding::new
    );

    public HomeStoneBinding {
        if (islandId < 0) {
            throw new IllegalArgumentException("islandId must be >= 0, got " + islandId);
        }
        if (ownerUuid == null) {
            throw new IllegalArgumentException("ownerUuid must not be null");
        }
        if (ownerName == null) {
            ownerName = "";
        }
    }

    /** Creates a binding from an island index and owner identity using {@link AstrumDimensions}'s grid. */
    public static HomeStoneBinding forIsland(int islandId, UUID ownerUuid, String ownerName) {
        return new HomeStoneBinding(
                islandId,
                ownerUuid,
                ownerName == null ? "" : ownerName,
                AstrumDimensions.islandCenterX(islandId),
                AstrumDimensions.islandCenterZ(islandId));
    }

    /** Safe arrival X coordinate in the island's courtyard facing the portal monuments. */
    public double spawnX() {
        return centerX + 0.5;
    }

    /** Safe arrival Y coordinate in the island's courtyard. */
    public double spawnY() {
        return AstrumDimensions.ISLAND_Y + 1.5;
    }

    /** Safe arrival Z coordinate in the island's courtyard facing the portal monuments. */
    public double spawnZ() {
        return centerZ + 2.5;
    }
}

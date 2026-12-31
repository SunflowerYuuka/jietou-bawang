package com.astrum.pcrd.impl.world;

import com.astrum.pcrd.Astrum;
import com.astrum.pcrd.impl.config.ServerConfig;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.ApiStatus;

/**
 * Zero-dependency soft integration with FTB Chunks ({@code ftbchunks}).
 *
 * <p>When FTB Chunks is installed and {@code ServerConfig.WORLD.autoClaimFtbChunks} is enabled,
 * newly allocated Guildhouse islands are automatically claimed for their owner (with bonus claim
 * slots granted so the Guildhouse does not consume the player's Overworld claim allowance).
 * When FTB Chunks is absent, Astrum's built-in {@link GuildhouseProtection} handles anti-explosion
 * and island ownership seamlessly.
 */
@ApiStatus.Internal
public final class FtbChunksCompat {

    public static final String MOD_ID = "ftbchunks";

    /** Claim radius in blocks around the island centre (covers the 29x29 island + courtyard buffer). */
    public static final int ISLAND_CLAIM_RADIUS_BLOCKS = 32;

    /** Bonus claim chunks granted so the Guildhouse claim never eats into Overworld limits (5x5 max). */
    public static final int BONUS_CLAIM_CHUNKS = 9;

    private FtbChunksCompat() {
    }

    /** {@return true when FTB Chunks is present at runtime} */
    public static boolean isLoaded() {
        return ModList.get().isLoaded(MOD_ID);
    }

    /**
     * Claims the player's Guildhouse island chunks in FTB Chunks if installed and not yet claimed.
     */
    public static void ensureIslandClaimed(
            MinecraftServer server, ServerPlayer owner, GuildhouseSavedData.IslandRecord record) {
        if (record.ftbClaimed() || !ServerConfig.WORLD.autoClaimFtbChunks.get() || !isLoaded()) {
            return;
        }
        ServerLevel guildhouse = server.getLevel(AstrumDimensions.GUILDHOUSE);
        if (guildhouse == null) {
            return;
        }
        String playerName = owner.getGameProfile().getName();
        int cx = record.centerX();
        int cz = record.centerZ();
        try {
            CommandSourceStack source = server.createCommandSourceStack()
                    .withLevel(guildhouse)
                    .withPosition(new Vec3(cx + 0.5, AstrumDimensions.ISLAND_Y + 1.0, cz + 0.5))
                    .withPermission(4)
                    .withSuppressedOutput();
            server.getCommands().performPrefixedCommand(
                    source,
                    "ftbchunks admin extra_claim_chunks " + playerName + " add " + BONUS_CLAIM_CHUNKS);
            server.getCommands().performPrefixedCommand(
                    source,
                    "ftbchunks admin claim_as " + playerName + " " + ISLAND_CLAIM_RADIUS_BLOCKS
                            + " " + cx + " " + (AstrumDimensions.ISLAND_Y + 1) + " " + cz);
            GuildhouseSavedData.get(server).markIslandFtbClaimed(record.ownerUuid());
            Astrum.LOGGER.info("astrum: auto-claimed Guildhouse island #{} in FTB Chunks for {}",
                    record.islandId(), playerName);
        } catch (Exception ex) {
            Astrum.LOGGER.warn("astrum: FTB Chunks auto-claim failed for {} (built-in protection remains active): {}",
                    playerName, ex.getMessage());
        }
    }
}

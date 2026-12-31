package com.astrum.pcrd.impl.world;

import com.astrum.pcrd.impl.InternalIds;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus;

/**
 * Single source of truth for Astrum's custom dimensions, per-player Guildhouse island grid math,
 * and portal/altar interaction bounding boxes.
 *
 * <h2>Grid-sharded islands inside one dimension</h2>
 * Every player receives an independent floating island inside {@link #GUILDHOUSE} spaced
 * {@value #ISLAND_SPACING} blocks apart along the X axis ({@code centerX = islandId * 1024, centerZ = 0}).
 * That keeps neighbours well outside render distance with zero per-player dimension overhead.
 */
@ApiStatus.Internal
public final class AstrumDimensions {

    /** The peaceful Guildhouse dimension where each player owns a private floating island. */
    public static final ResourceKey<Level> GUILDHOUSE =
            ResourceKey.create(Registries.DIMENSION, InternalIds.id("guildhouse"));

    /** The shared Clan Battle battlefield dimension for summoning and fighting bosses. */
    public static final ResourceKey<Level> CLAN_BATTLE =
            ResourceKey.create(Registries.DIMENSION, InternalIds.id("clan_battle"));

    /** Centre-to-centre distance between adjacent player islands along the X axis. */
    public static final int ISLAND_SPACING = 1024;

    /** Half-width of each island's protected territory box around its centre (257x257 blocks). */
    public static final int ISLAND_PROTECT_RADIUS = 128;

    /** Surface Y level of Guildhouse islands and the Clan Battle battlefield. */
    public static final int ISLAND_Y = 64;

    /** Default teleport warmup length in ticks (3 seconds). */
    public static final int DEFAULT_TELEPORT_WARMUP_TICKS = 60;

    /** Void safety rescue threshold in floating sky dimensions. */
    public static final int VOID_RESCUE_Y = 20;

    /** Half-width of the expanded Clan Battle combat floor (73x73 playable arena: -36..36). */
    public static final int CLAN_ARENA_RADIUS = 36;

    /** Outer invisible Barrier sky-wall radius enclosing the Clan Battle arena (-37..37). */
    public static final int CLAN_ARENA_WALL_RADIUS = 37;

    /** Bottom reinforced bedrock subfloor Y of the Clan Battle arena. */
    public static final int CLAN_ARENA_MIN_Y = 62;

    /** Maximum playable altitude inside the Clan Battle arena (32 blocks of headroom above Y=64). */
    public static final int CLAN_ARENA_MAX_Y = 96;

    /** Invisible Barrier ceiling Y enclosing the top of the Clan Battle arena. */
    public static final int CLAN_ARENA_CEILING_Y = 97;

    /** Z coordinate of the Clan Battle south return portal monument centre. */
    public static final int CLAN_RETURN_Z = 33;

    /** Safe player arrival Z coordinate in front of the south return portal. */
    public static final double CLAN_PLAYER_SPAWN_Z = 28.5;

    /** Boss summon Z coordinate on the north half of the Clan Battle arena. */
    public static final double CLAN_BOSS_SPAWN_Z = -14.5;

    /** Schema version for automatic in-place upgrade of older 41x41 Clan Battle arenas. */
    public static final int CLAN_BATTLE_ARENA_VERSION = 2;

    private AstrumDimensions() {
    }

    /** {@return the X centre block coordinate for the given non-negative island index} */
    public static int islandCenterX(int islandId) {
        if (islandId < 0) {
            throw new IllegalArgumentException("islandId must be >= 0, got " + islandId);
        }
        return islandId * ISLAND_SPACING;
    }

    /** {@return the Z centre block coordinate for the given island index (always 0)} */
    public static int islandCenterZ(int islandId) {
        if (islandId < 0) {
            throw new IllegalArgumentException("islandId must be >= 0, got " + islandId);
        }
        return 0;
    }

    /**
     * Resolves which island's protected territory contains {@code (blockX, blockZ)}, or {@code -1} if
     * the position lies in open sky outside every island's {@value #ISLAND_PROTECT_RADIUS}-block radius.
     */
    public static int islandIdAt(int blockX, int blockZ) {
        if (Math.abs(blockZ) > ISLAND_PROTECT_RADIUS) {
            return -1;
        }
        long candidate = Math.round((double) blockX / ISLAND_SPACING);
        if (candidate < 0 || candidate > Integer.MAX_VALUE) {
            return -1;
        }
        int id = (int) candidate;
        int cx = islandCenterX(id);
        return Math.abs(blockX - cx) <= ISLAND_PROTECT_RADIUS ? id : -1;
    }

    /** {@return true when {@code (bx, by, bz)} lies on the Adventure Portal Monument of the island at {@code (cx, cz)}} */
    public static boolean isInOverworldPortal(int bx, int by, int bz, int cx, int cz) {
        return inRelativeBox(bx, by, bz, cx, cz, -7, -5, 64, 69, -9, -7);
    }

    /** {@return true when {@code (bx, by, bz)} lies on the Clan Battle Portal Monument of the island at {@code (cx, cz)}} */
    public static boolean isInClanBattlePortal(int bx, int by, int bz, int cx, int cz) {
        return inRelativeBox(bx, by, bz, cx, cz, 5, 7, 64, 69, -9, -7);
    }

    /** {@return true when {@code (bx, by, bz)} lies on the south return monument in {@link #CLAN_BATTLE}} */
    public static boolean isInClanReturnPortal(int bx, int by, int bz) {
        return inRelativeBox(bx, by, bz, 0, 0, -1, 1, 64, 69, CLAN_RETURN_Z - 1, CLAN_RETURN_Z + 1);
    }

    /** {@return true when {@code (bx, by, bz)} lies on the central Boss Altar in {@link #CLAN_BATTLE}} */
    public static boolean isInClanBossAltar(int bx, int by, int bz) {
        return inRelativeBox(bx, by, bz, 0, 0, -1, 1, 64, 67, -1, 1);
    }

    /** {@return true when {@code (bx, by, bz)} lies within the full self-healing Clan Battle arena volume} */
    public static boolean isInClanArenaVolume(int bx, int by, int bz) {
        return Math.abs(bx) <= CLAN_ARENA_WALL_RADIUS
                && Math.abs(bz) <= CLAN_ARENA_WALL_RADIUS
                && by >= CLAN_ARENA_MIN_Y
                && by <= CLAN_ARENA_CEILING_Y;
    }

    /**
     * {@return true when {@code (bx, by, bz)} is a mission-critical block (Boss Altar, return portal,
     * bedrock foundation, or Barrier containment shell) that should self-heal immediately}
     */
    public static boolean isClanCriticalBlock(int bx, int by, int bz) {
        if (isInClanBossAltar(bx, by, bz) || isInClanReturnPortal(bx, by, bz)) {
            return true;
        }
        if (by == CLAN_ARENA_MIN_Y || by == CLAN_ARENA_CEILING_Y) {
            return Math.abs(bx) <= CLAN_ARENA_WALL_RADIUS && Math.abs(bz) <= CLAN_ARENA_WALL_RADIUS;
        }
        int maxHoriz = Math.max(Math.abs(bx), Math.abs(bz));
        return maxHoriz == CLAN_ARENA_WALL_RADIUS && by >= CLAN_ARENA_MIN_Y && by <= CLAN_ARENA_CEILING_Y;
    }

    private static boolean inRelativeBox(
            int x, int y, int z, int cx, int cz,
            int minDx, int maxDx, int minY, int maxY, int minDz, int maxDz) {
        int dx = x - cx;
        int dz = z - cz;
        return dx >= minDx && dx <= maxDx
                && y >= minY && y <= maxY
                && dz >= minDz && dz <= maxDz;
    }
}

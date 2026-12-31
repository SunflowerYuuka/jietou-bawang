package com.astrum.pcrd.impl.world;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.ApiStatus;

/**
 * Pure, deterministic O(1) canonical blueprint for the expanded 73×73 Clan Battle arena
 * ({@code x, z ∈ [-36..36]} playable colosseum + {@code ±37 / y=97} invisible Barrier containment shell).
 *
 * <p>Shared by both {@link GuildhouseBuilder} (initial construction & rebuild) and
 * {@link ClanBattleArenaGuard} (automatic incremental self-healing). Because both read the exact same
 * mathematical definition, zero snapshot storage is needed and any destroyed or Boss-placed block anywhere
 * in the arena heals back to its exact pristine state.
 */
@ApiStatus.Internal
public final class ClanBattleBlueprint {

    /** Arena surface floor Y (64). */
    public static final int FLOOR_Y = AstrumDimensions.ISLAND_Y;
    /** Playable arena radius (36 -> 73x73). */
    public static final int RADIUS = AstrumDimensions.CLAN_ARENA_RADIUS;
    /** Outer Barrier wall radius (37). */
    public static final int WALL_R = AstrumDimensions.CLAN_ARENA_WALL_RADIUS;
    /** Reinforced bedrock foundation Y (62). */
    public static final int MIN_Y = AstrumDimensions.CLAN_ARENA_MIN_Y;
    /** Invisible Barrier ceiling Y (97, giving 32 blocks of headroom up to Y=96). */
    public static final int CEILING_Y = AstrumDimensions.CLAN_ARENA_CEILING_Y;
    /** South return portal centre Z (33). */
    public static final int RETURN_Z = AstrumDimensions.CLAN_RETURN_Z;

    private static final int[][] PILLAR_COORDS = {
            {-34, -34}, {-17, -34}, {0, -34}, {17, -34}, {34, -34},
            {-34, -17}, {34, -17},
            {-34, 0}, {34, 0},
            {-34, 17}, {34, 17},
            {-34, 34}, {-17, 34}, {17, 34}, {34, 34}
    };

    private ClanBattleBlueprint() {
    }

    /**
     * {@return the exact canonical {@link BlockState} for {@code (x, y, z)} inside the Clan Battle arena}
     *
     * <p>Returns {@link Blocks#AIR} for all interior open combat air so Boss-placed junk blocks (fire,
     * lava, obsidian, ice, cobwebs, etc.) are also automatically cleaned up by self-healing.
     */
    public static BlockState expectedAt(int x, int y, int z) {
        int ax = Math.abs(x);
        int az = Math.abs(z);
        int maxH = Math.max(ax, az);

        if (maxH > WALL_R || y < MIN_Y || y > CEILING_Y) {
            return Blocks.AIR.defaultBlockState();
        }

        // 1. Invisible Barrier ceiling (y=97) & sky-wall (maxH == 37, y=64..97) for hard height & perimeter lock
        if (y == CEILING_Y || (maxH == WALL_R && y >= FLOOR_Y)) {
            return Blocks.BARRIER.defaultBlockState();
        }
        if (maxH == WALL_R) {
            return Blocks.AIR.defaultBlockState();
        }

        // 2. Reinforced foundation layers (y=62 bedrock, y=63 deepslate bricks)
        if (y == MIN_Y) {
            return Blocks.BEDROCK.defaultBlockState();
        }
        if (y == FLOOR_Y - 1) {
            return Blocks.DEEPSLATE_BRICKS.defaultBlockState();
        }

        // 3. Arena surface floor (y=64)
        if (y == FLOOR_Y) {
            return floorAt(x, z, ax, az, maxH);
        }

        // 4. Central Boss Altar (-1..1, y=65..66, -1..1)
        if (x == 0 && z == 0 && y == FLOOR_Y + 1) {
            return Blocks.GILDED_BLACKSTONE.defaultBlockState();
        }
        if (x == 0 && z == 0 && y == FLOOR_Y + 2) {
            return Blocks.RESPAWN_ANCHOR.defaultBlockState().setValue(RespawnAnchorBlock.CHARGE, 4);
        }
        if (x == 0 && z == 1 && y == FLOOR_Y + 1) {
            return Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.SOUTH);
        }

        // 5. South Return Portal Monument (-1..1, y=65..69, z=32..34)
        if (z == RETURN_Z && ax <= 1 && y >= FLOOR_Y + 1 && y <= FLOOR_Y + 5) {
            if (x == 0) {
                if (y == FLOOR_Y + 1 || y == FLOOR_Y + 3) {
                    return Blocks.LODESTONE.defaultBlockState();
                }
                if (y == FLOOR_Y + 2) {
                    return Blocks.SEA_LANTERN.defaultBlockState();
                }
                if (y == FLOOR_Y + 4) {
                    return Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
                }
                return Blocks.LANTERN.defaultBlockState();
            } else {
                if (y <= FLOOR_Y + 3) {
                    return Blocks.STONE_BRICK_WALL.defaultBlockState();
                }
                if (y == FLOOR_Y + 4) {
                    return Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
                }
            }
        }
        if (x == 0 && z == RETURN_Z - 1 && y == FLOOR_Y + 1) {
            return Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.NORTH);
        }

        // 6. Perimeter battlement parapet (maxH == 36, y=65..67)
        if (maxH == RADIUS) {
            if (y == FLOOR_Y + 1) {
                return Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            }
            if (y == FLOOR_Y + 2) {
                return Blocks.DEEPSLATE_BRICK_WALL.defaultBlockState();
            }
            if (y == FLOOR_Y + 3 && ((ax + az) % 4 == 0)) {
                return Blocks.DEEPSLATE_BRICK_SLAB.defaultBlockState();
            }
            return Blocks.AIR.defaultBlockState();
        }

        // 7. 15 tall luminous colosseum battle pillars (y=65..74)
        if (y >= FLOOR_Y + 1 && y <= FLOOR_Y + 10 && isPillarCoord(x, z)) {
            if (y == FLOOR_Y + 1) {
                return Blocks.CHISELED_DEEPSLATE.defaultBlockState();
            }
            if (y <= FLOOR_Y + 8) {
                return Blocks.QUARTZ_PILLAR.defaultBlockState();
            }
            if (y == FLOOR_Y + 9) {
                return Blocks.SEA_LANTERN.defaultBlockState();
            }
            return Blocks.SOUL_LANTERN.defaultBlockState();
        }

        return Blocks.AIR.defaultBlockState();
    }

    private static BlockState floorAt(int x, int z, int ax, int az, int maxH) {
        // Central Boss Altar dais
        if (ax <= 1 && az <= 1) {
            return Blocks.CRYING_OBSIDIAN.defaultBlockState();
        }
        // South Return Portal base
        if (ax <= 1 && z >= RETURN_Z - 1 && z <= RETURN_Z + 1) {
            return Blocks.EMERALD_BLOCK.defaultBlockState();
        }
        // Glowing inlaid floor lanterns at mid-ring cardinal intersections for clean night visibility
        if ((ax == 16 && az == 16) || (ax == 24 && az == 0) || (ax == 0 && az == 24)
                || (ax == 0 && az == -24) || (ax == 12 && az == 0) || (ax == 0 && az == 12)) {
            return Blocks.SEA_LANTERN.defaultBlockState();
        }
        // Outer dark trim ring
        if (maxH >= 31) {
            return (maxH == 31 || maxH == 36)
                    ? Blocks.DEEPSLATE_TILES.defaultBlockState()
                    : Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        }
        // Inner circular quartz sanctuary ring (radius <= 11)
        int distSq = x * x + z * z;
        if (distSq <= 121) {
            if (distSq >= 100) {
                return Blocks.CHISELED_QUARTZ_BLOCK.defaultBlockState();
            }
            return Blocks.QUARTZ_BRICKS.defaultBlockState();
        }
        // Cardinal tactical sightlines along X=0 and Z=0
        if (ax <= 1 || az <= 1) {
            return Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
        }
        // Outer geometric circle accent at radius ~24
        if (distSq >= 552 && distSq <= 600) {
            return Blocks.POLISHED_ANDESITE.defaultBlockState();
        }
        return Blocks.STONE_BRICKS.defaultBlockState();
    }

    /** {@return true when {@code (x, z)} is one of the 15 colosseum pillar bases} */
    public static boolean isPillarCoord(int x, int z) {
        for (int[] p : PILLAR_COORDS) {
            if (p[0] == x && p[1] == z) {
                return true;
            }
        }
        return false;
    }

    /** {@return true when {@code (x, y, z)} is the Boss Altar waxed wall sign} */
    public static boolean isAltarSign(int x, int y, int z) {
        return x == 0 && y == FLOOR_Y + 1 && z == 1;
    }

    /** {@return true when {@code (x, y, z)} is the Return Portal waxed wall sign} */
    public static boolean isReturnSign(int x, int y, int z) {
        return x == 0 && y == FLOOR_Y + 1 && z == RETURN_Z - 1;
    }

    /**
     * Compares an existing world {@link BlockState} against a blueprint {@code expected} state while
     * ignoring auto-computed wall/fence connection properties so connected perimeter walls never
     * trigger false-positive repair loops.
     */
    public static boolean matches(BlockState actual, BlockState expected) {
        if (actual == expected) {
            return true;
        }
        if (actual == null || expected == null) {
            return false;
        }
        if (expected.isAir()) {
            return actual.isAir();
        }
        if (actual.getBlock() != expected.getBlock()) {
            return false;
        }
        if (expected.getBlock() == Blocks.RESPAWN_ANCHOR) {
            return actual.getValue(RespawnAnchorBlock.CHARGE).equals(expected.getValue(RespawnAnchorBlock.CHARGE));
        }
        if (expected.getBlock() == Blocks.OAK_WALL_SIGN) {
            return actual.getValue(WallSignBlock.FACING) == expected.getValue(WallSignBlock.FACING);
        }
        return true;
    }
}

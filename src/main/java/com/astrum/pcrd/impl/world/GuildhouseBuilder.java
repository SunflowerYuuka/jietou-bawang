package com.astrum.pcrd.impl.world;

import com.astrum.pcrd.Astrum;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.jetbrains.annotations.ApiStatus;

/**
 * Constructs per-player floating Guildhouse islands in {@link AstrumDimensions#GUILDHOUSE} and
 * the shared Clan Battle battlefield in {@link AstrumDimensions#CLAN_BATTLE}.
 *
 * <p>Soft-compatible with Farmer's Delight: when {@code farmersdelight:stove} is present in the
 * block registry, the cottage kitchen receives a lit Stove, Cooking Pot, Cutting Board, stocked
 * Spruce Cabinet, and Rich Soil garden; otherwise it falls back cleanly to vanilla Smoker, Furnace,
 * Barrel, and Farmland.
 */
@ApiStatus.Internal
public final class GuildhouseBuilder {

    private static final ResourceLocation FD_STOVE = ResourceLocation.fromNamespaceAndPath("farmersdelight", "stove");
    private static final ResourceLocation FD_COOKING_POT = ResourceLocation.fromNamespaceAndPath("farmersdelight", "cooking_pot");
    private static final ResourceLocation FD_CUTTING_BOARD = ResourceLocation.fromNamespaceAndPath("farmersdelight", "cutting_board");
    private static final ResourceLocation FD_SPRUCE_CABINET = ResourceLocation.fromNamespaceAndPath("farmersdelight", "spruce_cabinet");
    private static final ResourceLocation FD_RICH_FARMLAND = ResourceLocation.fromNamespaceAndPath("farmersdelight", "rich_soil_farmland");

    private GuildhouseBuilder() {
    }

    /** Ensures the given island record has been built (or rebuilds it when {@code force} is true). */
    public static boolean ensureIslandBuilt(MinecraftServer server, GuildhouseSavedData.IslandRecord record, boolean force) {
        if (!force && record.built()) {
            return true;
        }
        ServerLevel level = server.getLevel(AstrumDimensions.GUILDHOUSE);
        if (level == null) {
            Astrum.LOGGER.warn("astrum: guildhouse dimension is not loaded; cannot build island #{}", record.islandId());
            return false;
        }
        int cx = record.centerX();
        int cz = record.centerZ();

        // Clear air volume above the island when rebuilding
        fill(level, cx - 15, 65, cz - 15, cx + 15, 76, cz + 15, Blocks.AIR.defaultBlockState());

        // 1. Floating island base (29x29)
        fill(level, cx - 12, 61, cz - 12, cx + 12, 61, cz + 12, Blocks.STONE.defaultBlockState());
        fill(level, cx - 13, 62, cz - 13, cx + 13, 62, cz + 13, Blocks.DIRT.defaultBlockState());
        fill(level, cx - 14, 63, cz - 14, cx + 14, 63, cz + 14, Blocks.DIRT.defaultBlockState());
        fill(level, cx - 14, 64, cz - 14, cx + 14, 64, cz + 14, Blocks.GRASS_BLOCK.defaultBlockState());

        // Warm paths & plaza
        fill(level, cx - 1, 64, cz - 8, cx + 1, 64, cz + 6, Blocks.DIRT_PATH.defaultBlockState());
        fill(level, cx - 8, 64, cz - 10, cx + 8, 64, cz - 7, Blocks.STONE_BRICKS.defaultBlockState());
        fill(level, cx - 3, 64, cz + 2, cx + 3, 64, cz + 6, Blocks.OAK_PLANKS.defaultBlockState());

        // Perimeter oak fence + warm lanterns
        BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
        fill(level, cx - 14, 65, cz - 14, cx + 14, 65, cz - 14, fence);
        fill(level, cx - 14, 65, cz + 14, cx + 14, 65, cz + 14, fence);
        fill(level, cx - 14, 65, cz - 14, cx - 14, 65, cz + 14, fence);
        fill(level, cx + 14, 65, cz - 14, cx + 14, 65, cz + 14, fence);

        int[][] lanternPosts = {
                {-14, -14}, {0, -14}, {14, -14},
                {-14, 0}, {14, 0},
                {-14, 14}, {0, 14}, {14, 14}
        };
        for (int[] p : lanternPosts) {
            set(level, cx + p[0], 65, cz + p[1], Blocks.OAK_LOG.defaultBlockState());
            set(level, cx + p[0], 66, cz + p[1], Blocks.LANTERN.defaultBlockState());
        }

        // 2. Cozy Guildhouse cottage (south side: dx -5..5, dz 6..12, interior air y=65..68)
        fill(level, cx - 5, 64, cz + 6, cx + 5, 64, cz + 12, Blocks.SPRUCE_PLANKS.defaultBlockState());
        BlockState wall = Blocks.WHITE_TERRACOTTA.defaultBlockState();
        fill(level, cx - 5, 65, cz + 6, cx + 5, 68, cz + 6, wall);
        fill(level, cx - 5, 65, cz + 12, cx + 5, 68, cz + 12, wall);
        fill(level, cx - 5, 65, cz + 6, cx - 5, 68, cz + 12, wall);
        fill(level, cx + 5, 65, cz + 6, cx + 5, 68, cz + 12, wall);

        // Timber frame corners & ceiling beam
        BlockState pillar = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
        fill(level, cx - 5, 65, cz + 6, cx - 5, 68, cz + 6, pillar);
        fill(level, cx + 5, 65, cz + 6, cx + 5, 68, cz + 6, pillar);
        fill(level, cx - 5, 65, cz + 12, cx - 5, 68, cz + 12, pillar);
        fill(level, cx + 5, 65, cz + 12, cx + 5, 68, cz + 12, pillar);
        fill(level, cx - 5, 69, cz + 6, cx + 5, 69, cz + 12, Blocks.SPRUCE_PLANKS.defaultBlockState());

        // Connected stepped roof (y=69..72)
        fill(level, cx - 6, 69, cz + 5, cx + 6, 69, cz + 5,
                Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
        fill(level, cx - 6, 69, cz + 13, cx + 6, 69, cz + 13,
                Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
        fill(level, cx - 6, 69, cz + 6, cx - 6, 69, cz + 12,
                Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST));
        fill(level, cx + 6, 69, cz + 6, cx + 6, 69, cz + 12,
                Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST));
        fill(level, cx - 5, 70, cz + 6, cx + 5, 70, cz + 12, Blocks.SPRUCE_PLANKS.defaultBlockState());
        fill(level, cx - 4, 71, cz + 7, cx + 4, 71, cz + 11, Blocks.SPRUCE_PLANKS.defaultBlockState());
        fill(level, cx - 3, 72, cz + 8, cx + 3, 72, cz + 10,
                Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));

        // Front doorway (3x3: y=65..67) & 2-tall windows
        fill(level, cx - 1, 65, cz + 6, cx + 1, 67, cz + 6, Blocks.AIR.defaultBlockState());
        BlockState pane = Blocks.GLASS_PANE.defaultBlockState();
        fill(level, cx - 4, 66, cz + 6, cx - 3, 67, cz + 6, pane);
        fill(level, cx + 3, 66, cz + 6, cx + 4, 67, cz + 6, pane);
        fill(level, cx - 3, 66, cz + 12, cx + 3, 67, cz + 12, pane);
        fill(level, cx - 5, 66, cz + 8, cx - 5, 67, cz + 10, pane);
        fill(level, cx + 5, 66, cz + 8, cx + 5, 67, cz + 10, pane);

        // Interior bed & lighting
        set(level, cx - 4, 65, cz + 11, Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.HEAD));
        set(level, cx - 4, 65, cz + 10, Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.FOOT));
        set(level, cx + 4, 65, cz + 11, Blocks.CRAFTING_TABLE.defaultBlockState());
        set(level, cx, 68, cz + 9, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        set(level, cx - 2, 65, cz + 5, Blocks.LANTERN.defaultBlockState());
        set(level, cx + 2, 65, cz + 5, Blocks.LANTERN.defaultBlockState());

        // Soft-compat Farmer's Delight kitchen vs vanilla fallback
        boolean hasFd = BuiltInRegistries.BLOCK.containsKey(FD_STOVE)
                && BuiltInRegistries.BLOCK.containsKey(FD_COOKING_POT)
                && BuiltInRegistries.BLOCK.containsKey(FD_CUTTING_BOARD)
                && BuiltInRegistries.BLOCK.containsKey(FD_SPRUCE_CABINET);
        if (hasFd) {
            placeFdBlock(level, cx + 3, 65, cz + 11, FD_STOVE, Direction.NORTH, true);
            placeFdBlock(level, cx + 3, 66, cz + 11, FD_COOKING_POT, Direction.NORTH, false);
            placeFdBlock(level, cx + 2, 65, cz + 11, FD_SPRUCE_CABINET, Direction.NORTH, false);
            placeFdBlock(level, cx + 2, 66, cz + 11, FD_CUTTING_BOARD, Direction.NORTH, false);
            stockStarterKitchen(level, new BlockPos(cx + 2, 65, cz + 11), true);
            set(level, cx + 4, 65, cz + 10, Blocks.SMOKER.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
        } else {
            set(level, cx + 3, 65, cz + 11, Blocks.SMOKER.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
            set(level, cx + 2, 65, cz + 11, Blocks.FURNACE.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        }
        set(level, cx + 4, 65, cz + 9, Blocks.BARREL.defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.WEST));
        if (!hasFd) {
            stockStarterKitchen(level, new BlockPos(cx + 4, 65, cz + 9), false);
        }
        set(level, cx + 4, 65, cz + 8, Blocks.CHEST.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));

        // 3. Kitchen garden (west side: dx -12..-8, dz 1..5)
        BlockState farmState = BuiltInRegistries.BLOCK.containsKey(FD_RICH_FARMLAND)
                ? withMoisture(BuiltInRegistries.BLOCK.get(FD_RICH_FARMLAND).defaultBlockState())
                : Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7);
        fill(level, cx - 12, 64, cz + 1, cx - 8, 64, cz + 5, farmState);
        set(level, cx - 10, 64, cz + 3, Blocks.WATER.defaultBlockState());
        BlockState ripeWheat = Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7);
        for (int x = cx - 12; x <= cx - 8; x++) {
            for (int z = cz + 1; z <= cz + 5; z++) {
                if (x == cx - 10 && z == cz + 3) {
                    set(level, x, 65, z, Blocks.LILY_PAD.defaultBlockState());
                } else {
                    set(level, x, 65, z, ripeWheat);
                }
            }
        }
        // Decorative flowers (east side)
        set(level, cx + 9, 65, cz + 2, Blocks.PINK_TULIP.defaultBlockState());
        set(level, cx + 10, 65, cz + 3, Blocks.ALLIUM.defaultBlockState());
        set(level, cx + 11, 65, cz + 1, Blocks.OXEYE_DAISY.defaultBlockState());
        set(level, cx + 8, 65, cz + 4, Blocks.POPPY.defaultBlockState());
        set(level, cx + 10, 65, cz, Blocks.CHERRY_SAPLING.defaultBlockState());

        // 4. Tall Portal Monument A: Adventure Gate -> Overworld (dx -7..-5, y 64..69, dz -9..-7)
        fill(level, cx - 7, 64, cz - 9, cx - 5, 64, cz - 7, Blocks.EMERALD_BLOCK.defaultBlockState());
        fill(level, cx - 7, 65, cz - 8, cx - 7, 68, cz - 8, Blocks.STONE_BRICK_WALL.defaultBlockState());
        fill(level, cx - 5, 65, cz - 8, cx - 5, 68, cz - 8, Blocks.STONE_BRICK_WALL.defaultBlockState());
        fill(level, cx - 7, 68, cz - 8, cx - 5, 68, cz - 8, Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
        set(level, cx - 6, 65, cz - 8, Blocks.LODESTONE.defaultBlockState());
        set(level, cx - 6, 66, cz - 8, Blocks.SEA_LANTERN.defaultBlockState());
        set(level, cx - 6, 67, cz - 8, Blocks.LODESTONE.defaultBlockState());
        set(level, cx - 6, 69, cz - 8, Blocks.LANTERN.defaultBlockState());
        placeWaxedWallSign(level, new BlockPos(cx - 6, 65, cz - 7), Direction.SOUTH,
                "[冒险传送碑]", "右键碑体任意处", "前往主世界", "采风与找食材");

        // 5. Tall Portal Monument B: Clan Battle Gate -> Clan Battle Battlefield (dx 5..7, y 64..69, dz -9..-7)
        fill(level, cx + 5, 64, cz - 9, cx + 7, 64, cz - 7, Blocks.CRYING_OBSIDIAN.defaultBlockState());
        fill(level, cx + 5, 65, cz - 8, cx + 5, 68, cz - 8, Blocks.POLISHED_BLACKSTONE_BRICK_WALL.defaultBlockState());
        fill(level, cx + 7, 65, cz - 8, cx + 7, 68, cz - 8, Blocks.POLISHED_BLACKSTONE_BRICK_WALL.defaultBlockState());
        fill(level, cx + 5, 68, cz - 8, cx + 7, 68, cz - 8, Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState());
        set(level, cx + 6, 65, cz - 8, Blocks.GILDED_BLACKSTONE.defaultBlockState());
        set(level, cx + 6, 66, cz - 8, Blocks.SHROOMLIGHT.defaultBlockState());
        set(level, cx + 6, 67, cz - 8, Blocks.GILDED_BLACKSTONE.defaultBlockState());
        set(level, cx + 6, 69, cz - 8, Blocks.SOUL_LANTERN.defaultBlockState());
        placeWaxedWallSign(level, new BlockPos(cx + 6, 65, cz - 7), Direction.SOUTH,
                "[公会战传送碑]", "右键碑体任意处", "进入公会战战场", "挑战公会 Boss");

        GuildhouseSavedData.get(server).markIslandBuilt(record.ownerUuid());
        Astrum.LOGGER.info("astrum: built Guildhouse island #{} for {} at ({}, 64, {})",
                record.islandId(), record.ownerName(), cx, cz);
        return true;
    }

    /**
     * Ensures the shared Clan Battle battlefield at (0, 64, 0) in {@link AstrumDimensions#CLAN_BATTLE}
     * is built from {@link ClanBattleBlueprint} (73×73 colosseum + invisible Barrier walls & ceiling).
     */
    public static boolean ensureClanBattleBuilt(MinecraftServer server, boolean force) {
        GuildhouseSavedData data = GuildhouseSavedData.get(server);
        if (!force && data.isClanBattleBuilt()) {
            return true;
        }
        ServerLevel level = server.getLevel(AstrumDimensions.CLAN_BATTLE);
        if (level == null) {
            Astrum.LOGGER.warn("astrum: clan_battle dimension is not loaded; cannot build battlefield");
            return false;
        }

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int r = ClanBattleBlueprint.WALL_R;
        for (int y = ClanBattleBlueprint.MIN_Y; y <= ClanBattleBlueprint.CEILING_Y; y++) {
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    cursor.set(x, y, z);
                    BlockState expected = ClanBattleBlueprint.expectedAt(x, y, z);
                    if (!ClanBattleBlueprint.matches(level.getBlockState(cursor), expected)) {
                        level.setBlock(cursor, expected, Block.UPDATE_ALL);
                    }
                }
            }
        }
        applyClanBattleSignText(level, new BlockPos(0, ClanBattleBlueprint.FLOOR_Y + 1, 1), true);
        applyClanBattleSignText(level,
                new BlockPos(0, ClanBattleBlueprint.FLOOR_Y + 1, ClanBattleBlueprint.RETURN_Z - 1), false);

        data.setClanBattleBuilt(true);
        Astrum.LOGGER.info("astrum: built expanded 73x73 Clan Battle battlefield (Y={}..{}) in astrum:clan_battle",
                ClanBattleBlueprint.MIN_Y, ClanBattleBlueprint.CEILING_Y);
        return true;
    }

    /** Writes waxed sign labels onto the Clan Battle Boss Altar or South Return Monument sign. */
    static void applyClanBattleSignText(ServerLevel level, BlockPos pos, boolean altar) {
        if (altar) {
            placeWaxedWallSign(level, pos, Direction.SOUTH,
                    "[公会战祭坛]", "右键召唤", "试作一王 Boss", "准备好了再点");
        } else {
            placeWaxedWallSign(level, pos, Direction.NORTH,
                    "[返回公会之家]", "右键传送碑", "安全回家", "");
        }
    }

    private static void placeFdBlock(
            ServerLevel level, int x, int y, int z, ResourceLocation blockId, Direction facing, boolean lit) {
        Block block = BuiltInRegistries.BLOCK.get(blockId);
        BlockState state = block.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        }
        if (lit && state.hasProperty(BlockStateProperties.LIT)) {
            state = state.setValue(BlockStateProperties.LIT, true);
        }
        set(level, x, y, z, state);
    }

    private static BlockState withMoisture(BlockState state) {
        if (state.hasProperty(FarmBlock.MOISTURE)) {
            return state.setValue(FarmBlock.MOISTURE, 7);
        }
        return state;
    }

    private static void stockStarterKitchen(ServerLevel level, BlockPos pos, boolean hasFd) {
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof Container container)) {
            return;
        }
        int slot = 0;
        if (hasFd) {
            slot = putOptionalItem(container, slot, "farmersdelight:iron_knife", 1);
            slot = putOptionalItem(container, slot, "farmersdelight:cabbage_seeds", 4);
            slot = putOptionalItem(container, slot, "farmersdelight:tomato_seeds", 4);
            slot = putOptionalItem(container, slot, "farmersdelight:onion", 4);
            slot = putOptionalItem(container, slot, "farmersdelight:rice", 4);
        } else {
            if (slot < container.getContainerSize()) {
                container.setItem(slot++, new ItemStack(Items.BREAD, 4));
            }
            if (slot < container.getContainerSize()) {
                container.setItem(slot++, new ItemStack(Items.COAL, 8));
            }
        }
        if (slot < container.getContainerSize()) {
            container.setItem(slot, new ItemStack(Items.BOWL, 8));
        }
        container.setChanged();
    }

    private static int putOptionalItem(Container container, int slot, String itemId, int count) {
        if (slot >= container.getContainerSize()) {
            return slot;
        }
        Optional<Item> item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(itemId));
        if (item.isPresent()) {
            container.setItem(slot, new ItemStack(item.get(), count));
            return slot + 1;
        }
        return slot;
    }

    private static void placeWaxedWallSign(
            ServerLevel level, BlockPos pos, Direction facing,
            String line1, String line2, String line3, String line4) {
        set(level, pos.getX(), pos.getY(), pos.getZ(),
                Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, facing));
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof SignBlockEntity sign) {
            SignText text = sign.getFrontText()
                    .setMessage(0, Component.literal(line1))
                    .setMessage(1, Component.literal(line2))
                    .setMessage(2, Component.literal(line3))
                    .setMessage(3, Component.literal(line4));
            sign.setText(text, true);
            sign.setWaxed(true);
            sign.setChanged();
        }
    }

    private static void fill(
            ServerLevel level, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, BlockState state) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    level.setBlock(cursor, state, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static void set(ServerLevel level, int x, int y, int z, BlockState state) {
        level.setBlock(new BlockPos(x, y, z), state, Block.UPDATE_CLIENTS);
    }
}

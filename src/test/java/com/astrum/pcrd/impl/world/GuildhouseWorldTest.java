package com.astrum.pcrd.impl.world;

import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for Astrum's merged Guildhouse & Clan Battle world rules:
 * island grid math, Home Stone binding codecs, co-living key access control,
 * stationary teleport warmup state machine, SavedData persistence, and datapack JSON validity.
 */
class GuildhouseWorldTest {

    @Test
    void islandGridSpacingAndLookupWorkAcrossIslands() {
        assertEquals(0, AstrumDimensions.islandCenterX(0));
        assertEquals(1024, AstrumDimensions.islandCenterX(1));
        assertEquals(5120, AstrumDimensions.islandCenterX(5));
        assertEquals(0, AstrumDimensions.islandCenterZ(5));
        assertThrows(IllegalArgumentException.class, () -> AstrumDimensions.islandCenterX(-1));

        // Inside island #0 and #3 protected radius
        assertEquals(0, AstrumDimensions.islandIdAt(0, 0));
        assertEquals(0, AstrumDimensions.islandIdAt(128, -128));
        assertEquals(3, AstrumDimensions.islandIdAt(3072 - 100, 50));

        // In open sky between islands or beyond Z radius -> -1
        assertEquals(-1, AstrumDimensions.islandIdAt(512, 0));
        assertEquals(-1, AstrumDimensions.islandIdAt(0, 200));
        assertEquals(-1, AstrumDimensions.islandIdAt(-200, 0));
    }

    @Test
    void portalBoxesFollowEachIslandsCentreCoordinates() {
        int cx = AstrumDimensions.islandCenterX(4);
        int cz = AstrumDimensions.islandCenterZ(4);
        assertTrue(AstrumDimensions.isInOverworldPortal(cx - 6, 65, cz - 8, cx, cz));
        assertTrue(AstrumDimensions.isInOverworldPortal(cx - 6, 64, cz - 7, cx, cz));
        assertFalse(AstrumDimensions.isInOverworldPortal(cx, 65, cz, cx, cz));

        assertTrue(AstrumDimensions.isInClanBattlePortal(cx + 6, 66, cz - 8, cx, cz));
        assertFalse(AstrumDimensions.isInClanBattlePortal(cx - 6, 66, cz - 8, cx, cz));

        assertTrue(AstrumDimensions.isInClanReturnPortal(0, 66, AstrumDimensions.CLAN_RETURN_Z));
        assertFalse(AstrumDimensions.isInClanReturnPortal(0, 66, 18));
        assertTrue(AstrumDimensions.isInClanBossAltar(0, 66, 0));
    }

    @Test
    void expandedClanBattleBlueprintHasBedrockFloorBarrierCeilingAndCleanInterior() {
        // Expanded 73x73 floor (-36..36) + Bedrock subfloor (y=62)
        assertEquals(Blocks.BEDROCK, ClanBattleBlueprint.expectedAt(0, 62, 0).getBlock());
        assertEquals(Blocks.BEDROCK, ClanBattleBlueprint.expectedAt(36, 62, -36).getBlock());
        assertEquals(Blocks.CRYING_OBSIDIAN, ClanBattleBlueprint.expectedAt(0, 64, 0).getBlock());
        assertEquals(Blocks.GILDED_BLACKSTONE, ClanBattleBlueprint.expectedAt(0, 65, 0).getBlock());
        assertEquals(Blocks.RESPAWN_ANCHOR, ClanBattleBlueprint.expectedAt(0, 66, 0).getBlock());
        assertEquals(Blocks.EMERALD_BLOCK,
                ClanBattleBlueprint.expectedAt(0, 64, AstrumDimensions.CLAN_RETURN_Z).getBlock());
        assertEquals(Blocks.LODESTONE,
                ClanBattleBlueprint.expectedAt(0, 65, AstrumDimensions.CLAN_RETURN_Z).getBlock());

        // Invisible Barrier sky-wall (±37) and height-limit ceiling (Y=97)
        assertEquals(Blocks.BARRIER, ClanBattleBlueprint.expectedAt(0, 97, 0).getBlock());
        assertEquals(Blocks.BARRIER, ClanBattleBlueprint.expectedAt(37, 80, 0).getBlock());
        assertEquals(Blocks.BARRIER, ClanBattleBlueprint.expectedAt(-37, 64, 37).getBlock());

        // Open combat air inside the 73x73 colosseum; all air variants (CAVE_AIR / VOID_AIR) must match AIR
        assertEquals(Blocks.AIR, ClanBattleBlueprint.expectedAt(10, 70, -10).getBlock());
        assertEquals(Blocks.AIR, ClanBattleBlueprint.expectedAt(0, 96, 0).getBlock());
        assertTrue(ClanBattleBlueprint.matches(Blocks.CAVE_AIR.defaultBlockState(), Blocks.AIR.defaultBlockState()));
        assertTrue(ClanBattleBlueprint.matches(Blocks.VOID_AIR.defaultBlockState(), Blocks.AIR.defaultBlockState()));
        ClanBattleArenaGuard.clearState();
        assertFalse(ClanBattleArenaGuard.isRepairActive());
        ClanBattleArenaGuard.triggerFullRepairSweep();
        assertTrue(ClanBattleArenaGuard.isRepairActive());
        ClanBattleArenaGuard.clearState();
        assertFalse(ClanBattleArenaGuard.isRepairActive());

        // Critical block priority classification
        assertTrue(AstrumDimensions.isClanCriticalBlock(0, 65, 0));
        assertTrue(AstrumDimensions.isClanCriticalBlock(0, 66, AstrumDimensions.CLAN_RETURN_Z));
        assertTrue(AstrumDimensions.isClanCriticalBlock(12, 97, -8));
        assertTrue(AstrumDimensions.isClanCriticalBlock(37, 72, 0));
        assertFalse(AstrumDimensions.isClanCriticalBlock(10, 64, 10));

        // Legacy v1 saves (clanBattleBuilt=true without clanBattleVersion) must trigger auto-upgrade
        CompoundTag legacyTag = new CompoundTag();
        legacyTag.putBoolean("clanBattleBuilt", true);
        GuildhouseSavedData legacyLoaded = GuildhouseSavedData.load(legacyTag, null);
        assertFalse(legacyLoaded.isClanBattleBuilt(),
                "older 41x41 arena saves must auto-upgrade to the expanded 73x73 protected arena");
    }

    @Test
    void homeStoneBindingRoundTripsThroughCodecAndStreamCodec() {
        UUID owner = UUID.randomUUID();
        HomeStoneBinding original = HomeStoneBinding.forIsland(2, owner, "Sunflower_Yuuka");
        assertEquals(2048, original.centerX());
        assertEquals(0, original.centerZ());
        assertEquals(2048.5, original.spawnX(), 1e-9);

        var encoded = HomeStoneBinding.CODEC.encodeStart(NbtOps.INSTANCE, original).getOrThrow();
        HomeStoneBinding decoded = HomeStoneBinding.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow();
        assertEquals(original, decoded);

        var buf = Unpooled.buffer();
        HomeStoneBinding.STREAM_CODEC.encode(buf, original);
        HomeStoneBinding streamed = HomeStoneBinding.STREAM_CODEC.decode(buf);
        assertEquals(original, streamed);
    }

    @Test
    void islandAccessAllowsOwnerKeyholdersAndOpsButBlocksVisitors() {
        UUID owner = UUID.randomUUID();
        UUID friend = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();

        HomeStoneBinding key0 = HomeStoneBinding.forIsland(0, owner, "Owner");
        HomeStoneBinding key1 = HomeStoneBinding.forIsland(1, stranger, "Other");

        assertTrue(IslandAccessRule.canModifyIsland(0, owner, owner, 0, List.of()));
        assertTrue(IslandAccessRule.canModifyIsland(0, owner, friend, 0, List.of(key0)),
                "friend carrying cloned Home Stone for island #0 should share build/storage access");
        assertFalse(IslandAccessRule.canModifyIsland(0, owner, friend, 0, List.of(key1)),
                "carrying a key to a different island must not grant access to island #0");
        assertFalse(IslandAccessRule.canModifyIsland(0, owner, stranger, 0, List.of()),
                "visitor without a key must be read-only");
        assertTrue(IslandAccessRule.canModifyIsland(0, owner, stranger, 2, List.of()),
                "server operator must retain admin access");
    }

    @Test
    void teleportChannelCompletesWhenStillAndCancelsOnMoveOrHurt() {
        TeleportChannelRule.ChannelState start = new TeleportChannelRule.ChannelState(
                TeleportChannelRule.TargetKind.GUILDHOUSE, "公会之家", null,
                3, "minecraft:overworld", 10.0, 64.0, 20.0, 20.0F);

        // Micro-jitter within 0.25 blocks continues cleanly
        var step1 = TeleportChannelRule.step(start, true, "minecraft:overworld", 10.1, 64.0, 20.1, 20.0F);
        assertEquals(TeleportChannelRule.StepOutcome.CONTINUE, step1.outcome());
        assertNotNull(step1.nextState());
        assertEquals(2, step1.nextState().ticksLeft());

        // Moving further than 0.25 blocks cancels immediately
        var moved = TeleportChannelRule.step(step1.nextState(), true, "minecraft:overworld", 10.5, 64.0, 20.0, 20.0F);
        assertEquals(TeleportChannelRule.StepOutcome.CANCEL_MOVED, moved.outcome());
        assertNull(moved.nextState());

        // Taking damage cancels immediately
        var hurt = TeleportChannelRule.step(step1.nextState(), true, "minecraft:overworld", 10.0, 64.0, 20.0, 18.0F);
        assertEquals(TeleportChannelRule.StepOutcome.CANCEL_HURT, hurt.outcome());

        // Staying still finishes cleanly
        var step2 = TeleportChannelRule.step(step1.nextState(), true, "minecraft:overworld", 10.0, 64.0, 20.0, 20.0F);
        assertEquals(TeleportChannelRule.StepOutcome.CONTINUE, step2.outcome());
        var step3 = TeleportChannelRule.step(step2.nextState(), true, "minecraft:overworld", 10.0, 64.0, 20.0, 20.0F);
        assertEquals(TeleportChannelRule.StepOutcome.COMPLETE, step3.outcome());
    }

    @Test
    void savedDataAllocatesUniqueIslandsAndPersistsThroughNbt() {
        GuildhouseSavedData data = new GuildhouseSavedData();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        var i1 = data.getOrAllocateIsland(p1, "Alice");
        var i2 = data.getOrAllocateIsland(p2, "Bob");
        assertEquals(0, i1.islandId());
        assertEquals(1, i2.islandId());
        assertEquals(p1, data.ownerOfIsland(0));
        assertEquals(p2, data.ownerOfIsland(1));

        data.markIslandBuilt(p1);
        data.markIslandFtbClaimed(p1);
        data.markPlayerInitialized(p1);
        data.setClanBattleBuilt(true);
        data.setOverworldPos(p1, 123.5, 70.0, -45.25, 90.0F, 15.0F);

        CompoundTag saved = data.save(new CompoundTag(), null);
        GuildhouseSavedData loaded = GuildhouseSavedData.load(saved, null);

        assertTrue(loaded.isClanBattleBuilt());
        assertTrue(loaded.isPlayerInitialized(p1));
        assertFalse(loaded.isPlayerInitialized(p2));
        assertEquals(0, loaded.findIslandByOwnerName("alice").orElseThrow().islandId());
        assertTrue(loaded.findIslandByOwner(p1).orElseThrow().built());
        assertTrue(loaded.findIslandByOwner(p1).orElseThrow().ftbClaimed());
        assertEquals(123.5, loaded.getOverworldPos(p1).orElseThrow().x(), 1e-9);

        // Next player gets island #2 after reload
        UUID p3 = UUID.randomUUID();
        assertEquals(2, loaded.getOrAllocateIsland(p3, "Carol").islandId());
    }

    @Test
    void dimensionAndRecipeResourcesExistAndParseCleanly() {
        List<String> resources = List.of(
                "/data/astrum/worldgen/biome/guildhouse_garden.json",
                "/data/astrum/worldgen/biome/clan_battle_field.json",
                "/data/astrum/dimension_type/guildhouse.json",
                "/data/astrum/dimension_type/clan_battle.json",
                "/data/astrum/dimension/guildhouse.json",
                "/data/astrum/dimension/clan_battle.json",
                "/data/astrum/recipe/home_stone_clone.json",
                "/data/astrum/guildhouse/starter_kit.json",
                "/assets/astrum/models/item/home_stone.json");
        for (String path : resources) {
            try (InputStream in = GuildhouseWorldTest.class.getResourceAsStream(path)) {
                assertNotNull(in, "missing resource: " + path);
                String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                assertTrue(JsonParser.parseString(text).isJsonObject(), path + " must be a JSON object");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}

package com.astrum.pcrd.impl.world;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * World-level persistent registry for per-player Guildhouse islands, Overworld return coordinates,
 * first-join starter kit status, and Clan Battle battlefield generation.
 *
 * <p>Stored on the Overworld's {@code DimensionDataStorage} under {@value #DATA_NAME} so it is a
 * single source of truth shared across every dimension.
 */
@ApiStatus.Internal
public final class GuildhouseSavedData extends SavedData {

    public static final String DATA_NAME = "astrum_guildhouse";

    public record IslandRecord(
            int islandId,
            UUID ownerUuid,
            String ownerName,
            boolean built,
            boolean ftbClaimed
    ) {
        public int centerX() {
            return AstrumDimensions.islandCenterX(islandId);
        }

        public int centerZ() {
            return AstrumDimensions.islandCenterZ(islandId);
        }

        public HomeStoneBinding toBinding() {
            return HomeStoneBinding.forIsland(islandId, ownerUuid, ownerName);
        }

        public IslandRecord withBuilt(boolean builtValue) {
            return new IslandRecord(islandId, ownerUuid, ownerName, builtValue, ftbClaimed);
        }

        public IslandRecord withFtbClaimed(boolean claimedValue) {
            return new IslandRecord(islandId, ownerUuid, ownerName, built, claimedValue);
        }

        public IslandRecord withOwnerName(String newName) {
            return new IslandRecord(islandId, ownerUuid, newName, built, ftbClaimed);
        }
    }

    public record SavedOverworldPos(double x, double y, double z, float yaw, float pitch) {
    }

    private int nextIslandId = 0;
    private final Map<UUID, IslandRecord> playerIslands = new HashMap<>();
    private final Map<Integer, UUID> islandOwners = new HashMap<>();
    private final Map<UUID, SavedOverworldPos> overworldPositions = new HashMap<>();
    private final Set<UUID> initializedPlayers = new HashSet<>();
    private int clanBattleVersion = 0;

    public GuildhouseSavedData() {
    }

    /** Retrieves or creates the world's {@link GuildhouseSavedData} on the Overworld storage. */
    public static GuildhouseSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                new Factory<>(GuildhouseSavedData::new, GuildhouseSavedData::load),
                DATA_NAME);
    }

    /**
     * Returns the player's existing island record or allocates a brand-new island index on the 1024-block
     * grid. Keeps {@code ownerName} up to date if the player renamed their account.
     */
    public IslandRecord getOrAllocateIsland(UUID playerUuid, String playerName) {
        IslandRecord existing = playerIslands.get(playerUuid);
        if (existing != null) {
            if (playerName != null && !playerName.isEmpty() && !playerName.equals(existing.ownerName())) {
                IslandRecord updated = existing.withOwnerName(playerName);
                playerIslands.put(playerUuid, updated);
                setDirty();
                return updated;
            }
            return existing;
        }
        int id = nextIslandId++;
        IslandRecord created = new IslandRecord(id, playerUuid, playerName == null ? "" : playerName, false, false);
        playerIslands.put(playerUuid, created);
        islandOwners.put(id, playerUuid);
        setDirty();
        return created;
    }

    public Optional<IslandRecord> findIslandByOwner(UUID ownerUuid) {
        return Optional.ofNullable(playerIslands.get(ownerUuid));
    }

    /** Case-insensitive lookup by recorded owner username for {@code /visit <player>}. */
    public Optional<IslandRecord> findIslandByOwnerName(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        for (IslandRecord rec : playerIslands.values()) {
            if (rec.ownerName().equalsIgnoreCase(name)) {
                return Optional.of(rec);
            }
        }
        return Optional.empty();
    }

    public @Nullable UUID ownerOfIsland(int islandId) {
        return islandOwners.get(islandId);
    }

    public Optional<IslandRecord> findIslandById(int islandId) {
        UUID owner = islandOwners.get(islandId);
        return owner == null ? Optional.empty() : Optional.ofNullable(playerIslands.get(owner));
    }

    public void markIslandBuilt(UUID ownerUuid) {
        IslandRecord rec = playerIslands.get(ownerUuid);
        if (rec != null && !rec.built()) {
            playerIslands.put(ownerUuid, rec.withBuilt(true));
            setDirty();
        }
    }

    public void markIslandFtbClaimed(UUID ownerUuid) {
        IslandRecord rec = playerIslands.get(ownerUuid);
        if (rec != null && !rec.ftbClaimed()) {
            playerIslands.put(ownerUuid, rec.withFtbClaimed(true));
            setDirty();
        }
    }

    public boolean isClanBattleBuilt() {
        return clanBattleVersion >= AstrumDimensions.CLAN_BATTLE_ARENA_VERSION;
    }

    public void setClanBattleBuilt(boolean built) {
        int target = built ? AstrumDimensions.CLAN_BATTLE_ARENA_VERSION : 0;
        if (this.clanBattleVersion != target) {
            this.clanBattleVersion = target;
            setDirty();
        }
    }

    public boolean isPlayerInitialized(UUID playerUuid) {
        return initializedPlayers.contains(playerUuid);
    }

    public void markPlayerInitialized(UUID playerUuid) {
        if (initializedPlayers.add(playerUuid)) {
            setDirty();
        }
    }

    public Optional<SavedOverworldPos> getOverworldPos(UUID playerUuid) {
        return Optional.ofNullable(overworldPositions.get(playerUuid));
    }

    public void setOverworldPos(UUID playerUuid, double x, double y, double z, float yaw, float pitch) {
        overworldPositions.put(playerUuid, new SavedOverworldPos(x, y, z, yaw, pitch));
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("nextIslandId", nextIslandId);
        tag.putBoolean("clanBattleBuilt", isClanBattleBuilt());
        tag.putInt("clanBattleVersion", clanBattleVersion);

        ListTag islands = new ListTag();
        for (IslandRecord rec : playerIslands.values()) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("id", rec.islandId());
            entry.putUUID("owner", rec.ownerUuid());
            entry.putString("ownerName", rec.ownerName());
            entry.putBoolean("built", rec.built());
            entry.putBoolean("ftbClaimed", rec.ftbClaimed());
            islands.add(entry);
        }
        tag.put("islands", islands);

        ListTag owList = new ListTag();
        for (Map.Entry<UUID, SavedOverworldPos> e : overworldPositions.entrySet()) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("player", e.getKey());
            entry.putDouble("x", e.getValue().x());
            entry.putDouble("y", e.getValue().y());
            entry.putDouble("z", e.getValue().z());
            entry.putFloat("yaw", e.getValue().yaw());
            entry.putFloat("pitch", e.getValue().pitch());
            owList.add(entry);
        }
        tag.put("overworldPositions", owList);

        ListTag initList = new ListTag();
        for (UUID uuid : initializedPlayers) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("player", uuid);
            initList.add(entry);
        }
        tag.put("initializedPlayers", initList);
        return tag;
    }

    public static GuildhouseSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        GuildhouseSavedData data = new GuildhouseSavedData();
        data.nextIslandId = Math.max(0, tag.getInt("nextIslandId"));
        if (tag.contains("clanBattleVersion")) {
            data.clanBattleVersion = Math.max(0, tag.getInt("clanBattleVersion"));
        } else {
            data.clanBattleVersion = tag.getBoolean("clanBattleBuilt") ? 1 : 0;
        }

        ListTag islands = tag.getList("islands", Tag.TAG_COMPOUND);
        for (int i = 0; i < islands.size(); i++) {
            CompoundTag entry = islands.getCompound(i);
            if (!entry.hasUUID("owner")) {
                continue;
            }
            int id = Math.max(0, entry.getInt("id"));
            UUID owner = entry.getUUID("owner");
            String ownerName = entry.getString("ownerName");
            boolean built = entry.getBoolean("built");
            boolean ftbClaimed = entry.getBoolean("ftbClaimed");
            IslandRecord rec = new IslandRecord(id, owner, ownerName, built, ftbClaimed);
            data.playerIslands.put(owner, rec);
            data.islandOwners.put(id, owner);
            if (id >= data.nextIslandId) {
                data.nextIslandId = id + 1;
            }
        }

        ListTag owList = tag.getList("overworldPositions", Tag.TAG_COMPOUND);
        for (int i = 0; i < owList.size(); i++) {
            CompoundTag entry = owList.getCompound(i);
            if (!entry.hasUUID("player")) {
                continue;
            }
            data.overworldPositions.put(
                    entry.getUUID("player"),
                    new SavedOverworldPos(
                            entry.getDouble("x"),
                            entry.getDouble("y"),
                            entry.getDouble("z"),
                            entry.getFloat("yaw"),
                            entry.getFloat("pitch")));
        }

        ListTag initList = tag.getList("initializedPlayers", Tag.TAG_COMPOUND);
        for (int i = 0; i < initList.size(); i++) {
            CompoundTag entry = initList.getCompound(i);
            if (entry.hasUUID("player")) {
                data.initializedPlayers.add(entry.getUUID("player"));
            }
        }
        return data;
    }
}

package com.astrum.pcrd.impl.growth;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.ApiStatus;

/**
 * Monotonic "feeding day" counter for the per-character daily dish cooldown.
 *
 * <h2>Why not {@code dayTime / 24000}</h2>
 * {@code /time set night} writes an <b>absolute</b> day time (13000), which drops the day index back to 0;
 * sleeping then wakes at 24000 — day index 1 again. A cooldown keyed on that index therefore saw the same
 * "day" twice and refused the dish on the third morning. This clock instead counts <b>mornings crossed</b>:
 * whenever the Overworld day index moves forward the counter increments once; when the time jumps backwards
 * ({@code /time set}) the observation is simply re-synced and nothing is counted.
 *
 * <p>Observed once per server tick (one long compare) and lazily before every read, persisted on the
 * Overworld's data storage so it survives restarts. A fresh world starts the counter at the current day index
 * so cooldown records written by older builds stay comparable.
 */
@ApiStatus.Internal
public final class FeedDayClock extends SavedData {

    public static final String DATA_NAME = "astrum_feed_day";
    static final long TICKS_PER_DAY = 24_000L;

    private long day;
    private long lastDayTime;

    private FeedDayClock(long day, long lastDayTime) {
        this.day = day;
        this.lastDayTime = lastDayTime;
    }

    /** Wires the per-tick observation on the game bus. */
    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, FeedDayClock::onServerTick);
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        currentDay(event.getServer());
    }

    /** {@return the current monotonic feeding day for this world} */
    public static long currentDay(MinecraftServer server) {
        long now = server.overworld().getDayTime();
        FeedDayClock clock = server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(() -> new FeedDayClock(now / TICKS_PER_DAY, now), FeedDayClock::load),
                DATA_NAME);
        if (clock.observe(now)) {
            clock.setDirty();
        }
        return clock.day;
    }

    /**
     * Pure step: advances by one when the day index moved forward, re-syncs on any backwards jump.
     *
     * @return whether the persisted state changed
     */
    boolean observe(long nowDayTime) {
        if (nowDayTime == lastDayTime) {
            return false;
        }
        boolean morningCrossed = Math.floorDiv(nowDayTime, TICKS_PER_DAY)
                > Math.floorDiv(lastDayTime, TICKS_PER_DAY);
        if (morningCrossed) {
            day++;
        }
        lastDayTime = nowDayTime;
        return morningCrossed;
    }

    long day() {
        return day;
    }

    /** Test seam. */
    static FeedDayClock forTest(long day, long lastDayTime) {
        return new FeedDayClock(day, lastDayTime);
    }

    private static FeedDayClock load(CompoundTag tag, HolderLookup.Provider registries) {
        return new FeedDayClock(tag.getLong("day"), tag.getLong("lastDayTime"));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("day", day);
        tag.putLong("lastDayTime", lastDayTime);
        return tag;
    }
}

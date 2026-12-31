package com.astrum.pcrd.impl.client;

import com.astrum.pcrd.impl.growth.DishFeed;
import com.astrum.pcrd.impl.network.FeedDishResultPayload;
import com.astrum.pcrd.impl.network.ForgeWeaponResultPayload;
import com.astrum.pcrd.impl.network.PartyEditResultPayload;
import com.astrum.pcrd.impl.party.PartyRules;
import com.astrum.pcrd.impl.weapon.WeaponForge;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * The client's memory of the latest Character Book feedback (party edit refusals and dish feeding
 * results), so the book can show a live inline banner without requiring chat.
 */
@ApiStatus.Internal
public final class ClientBookFeedback {

    public static final int WINDOW_TICKS = 100;

    public record Refusal(int slot, PartyRules.Reason reason, long gameTime) {
    }

    public record FeedNotice(
            ResourceLocation characterId,
            DishFeed.Outcome outcome,
            String dishName,
            int affectionGain,
            boolean tierUp,
            long gameTime
    ) {
        public boolean success() {
            return outcome == DishFeed.Outcome.FED;
        }
    }

    public record ForgeNotice(
            ResourceLocation characterId,
            WeaponForge.Outcome outcome,
            String weaponName,
            long gameTime
    ) {
        public boolean success() {
            return outcome == WeaponForge.Outcome.SUCCESS;
        }
    }

    private static volatile Refusal latest;
    private static volatile FeedNotice latestFeed;
    private static volatile ForgeNotice latestForge;

    private ClientBookFeedback() {
    }

    public static void accept(PartyEditResultPayload payload, long gameTime) {
        latest = new Refusal(payload.slot(), payload.reason(), gameTime);
        latestFeed = null;
        latestForge = null;
    }

    public static void acceptFeed(FeedDishResultPayload payload, long gameTime) {
        latestFeed = new FeedNotice(
                payload.characterId(),
                payload.outcome(),
                payload.dishName(),
                payload.affectionGain(),
                payload.tierUp(),
                gameTime);
        latest = null;
        latestForge = null;
    }

    public static void acceptForge(ForgeWeaponResultPayload payload, long gameTime) {
        latestForge = new ForgeNotice(
                payload.characterId(),
                payload.outcome(),
                payload.weaponName(),
                gameTime);
        latest = null;
        latestFeed = null;
    }

    public static Optional<Refusal> active(long now) {
        Refusal refusal = latest;
        if (refusal == null) {
            return Optional.empty();
        }
        if (!RefusalFeedback.isActive(now, refusal.gameTime(), WINDOW_TICKS)) {
            return Optional.empty();
        }
        return Optional.of(refusal);
    }

    public static Optional<FeedNotice> activeFeed(long now) {
        FeedNotice notice = latestFeed;
        if (notice == null) {
            return Optional.empty();
        }
        if (!RefusalFeedback.isActive(now, notice.gameTime(), WINDOW_TICKS)) {
            return Optional.empty();
        }
        return Optional.of(notice);
    }

    public static Optional<ForgeNotice> activeForge(long now) {
        ForgeNotice notice = latestForge;
        if (notice == null) {
            return Optional.empty();
        }
        if (!RefusalFeedback.isActive(now, notice.gameTime(), WINDOW_TICKS)) {
            return Optional.empty();
        }
        return Optional.of(notice);
    }

    public static void clear() {
        latest = null;
        latestFeed = null;
        latestForge = null;
    }
}

package com.astrum.pcrd.impl.growth;

import com.astrum.pcrd.Astrum;
import org.jetbrains.annotations.ApiStatus;

/**
 * Growth subsystem bootstrap.
 *
 * <p>Dishes are now fed exclusively inside the Character Book ({@code FeedDishPayload} →
 * {@link DishFeed#feedCharacter}), so world right-clicks on blocks with food items are left completely
 * untouched for normal vanilla / Farmer's Delight eating and block placement.
 */
@ApiStatus.Internal
public final class GrowthEvents {

    private GrowthEvents() {
    }

    /** Logs growth wiring on mod initialization. */
    public static void register() {
        FeedDayClock.register();
        Astrum.LOGGER.info("astrum: growth wired — kills pay exp, dishes are fed inside the character book");
    }
}

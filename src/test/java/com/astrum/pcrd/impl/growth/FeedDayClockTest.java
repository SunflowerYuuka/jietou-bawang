package com.astrum.pcrd.impl.growth;

import com.astrum.pcrd.impl.attach.FedDishes;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FeedDayClockTest {

    private static final ResourceLocation CHARA = ResourceLocation.fromNamespaceAndPath("astrum", "test_chara");

    @Test
    void timeSetNightThenSleepRepeatedlyAlwaysOpensANewFeedingDay() {
        // Morning of day 1 (as after the first sleep), counter = 1.
        FeedDayClock clock = FeedDayClock.forTest(1, 24_500L);
        FedDishes fed = FedDishes.empty();
        assertTrue(fed.allowCharacter(CHARA, clock.day()));

        for (int round = 0; round < 5; round++) {
            long before = clock.day();
            clock.observe(13_000L);   // /time set night — absolute, day index drops to 0
            assertEquals(before, clock.day(), "a backwards jump never opens a new day");
            assertFalse(fed.allowCharacter(CHARA, clock.day()), "still the same feeding day at night");
            clock.observe(24_000L);   // sleep → next morning, day index 1 again
            assertEquals(before + 1, clock.day(), "waking up always counts as a new morning");
            assertTrue(fed.allowCharacter(CHARA, clock.day()), "round " + round + " must allow feeding");
        }
    }

    @Test
    void naturalTimeFlowCountsOneMorningPerDayBoundary() {
        FeedDayClock clock = FeedDayClock.forTest(0, 0L);
        for (long t = 20; t <= 72_000L; t += 20) {
            clock.observe(t);
        }
        assertEquals(3, clock.day());
    }

    @Test
    void multiDayForwardJumpCountsOnce() {
        FeedDayClock clock = FeedDayClock.forTest(4, 100L);
        clock.observe(240_000L);
        assertEquals(5, clock.day());
    }
}

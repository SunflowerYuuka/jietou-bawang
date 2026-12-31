package com.astrum.pcrd.impl.growth;

import com.astrum.pcrd.impl.attach.FedDishes;
import com.astrum.pcrd.impl.client.BookLayout.Box;
import com.astrum.pcrd.impl.client.ClientBookFeedback;
import com.astrum.pcrd.impl.client.PcrBookLayout;
import com.astrum.pcrd.impl.network.FeedDishPayload;
import com.astrum.pcrd.impl.network.FeedDishResultPayload;
import com.astrum.pcrd.impl.network.RosterSyncPayload;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for Option 1.B (per-character shared daily dish cooldown across all dishes),
 * in-book feeding network payloads, feedback banner cache, and the PCR Character Book layout.
 */
class PcrBookAndFeedTest {

    private static final ResourceLocation CHAR_A = ResourceLocation.fromNamespaceAndPath("astrum", "unit_a");
    private static final ResourceLocation CHAR_B = ResourceLocation.fromNamespaceAndPath("astrum", "unit_b");

    @Test
    void perCharacterCooldownBlocksSecondDishSameDayButAllowsOtherCharactersAndNextDay() {
        FedDishes fed = FedDishes.empty();

        // First dish for CHAR_A on day 5 succeeds and bumps revision
        int rev0 = fed.revision();
        assertTrue(fed.allowCharacter(CHAR_A, 5L));
        assertTrue(fed.alreadyFedCharacter(CHAR_A, 5L));
        assertTrue(fed.revision() > rev0);

        // Second dish (any dish!) for CHAR_A on day 5 is blocked (shared CD per character)
        assertFalse(fed.allowCharacter(CHAR_A, 5L));

        // CHAR_B on the same day 5 is independent and succeeds
        assertFalse(fed.alreadyFedCharacter(CHAR_B, 5L));
        assertTrue(fed.allowCharacter(CHAR_B, 5L));
        assertTrue(fed.alreadyFedCharacter(CHAR_B, 5L));

        // Sleeping to day 6 refreshes CHAR_A
        assertFalse(fed.alreadyFedCharacter(CHAR_A, 6L));
        assertTrue(fed.allowCharacter(CHAR_A, 6L));

        // Codec round-trip preserves per-character fed days
        var nbt = FedDishes.CODEC.encodeStart(NbtOps.INSTANCE, fed).getOrThrow();
        FedDishes decoded = FedDishes.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow();
        assertTrue(decoded.alreadyFedCharacter(CHAR_A, 6L));
        assertTrue(decoded.alreadyFedCharacter(CHAR_B, 5L));
        assertFalse(decoded.alreadyFedCharacter(CHAR_B, 6L));
    }

    @Test
    void feedAndRosterPayloadsRoundTripOverNetworkBuffer() {
        FeedDishPayload req = new FeedDishPayload(CHAR_A, 7);
        FriendlyByteBuf buf1 = new FriendlyByteBuf(Unpooled.buffer());
        FeedDishPayload.STREAM_CODEC.encode(buf1, req);
        assertEquals(req, FeedDishPayload.STREAM_CODEC.decode(buf1));

        FeedDishResultPayload res = new FeedDishResultPayload(CHAR_A, DishFeed.Outcome.FED, "烤鸡盛宴", 3, true);
        FriendlyByteBuf buf2 = new FriendlyByteBuf(Unpooled.buffer());
        FeedDishResultPayload.STREAM_CODEC.encode(buf2, res);
        assertEquals(res, FeedDishResultPayload.STREAM_CODEC.decode(buf2));

        RosterSyncPayload roster = new RosterSyncPayload(
                List.of(
                        new RosterSyncPayload.Entry(CHAR_A, 18, 120, 200, 6, 2, true),
                        new RosterSyncPayload.Entry(CHAR_B, 10, 30, 140, 2, 1, false)),
                false);
        FriendlyByteBuf buf3 = new FriendlyByteBuf(Unpooled.buffer());
        RosterSyncPayload.STREAM_CODEC.encode(buf3, roster);
        RosterSyncPayload decoded = RosterSyncPayload.STREAM_CODEC.decode(buf3);
        assertTrue(decoded.entry(CHAR_A).orElseThrow().fedToday());
        assertFalse(decoded.entry(CHAR_B).orElseThrow().fedToday());
    }

    @Test
    void clientBookFeedbackExpiresFeedNoticeAfterWindow() {
        ClientBookFeedback.clear();
        FeedDishResultPayload res = new FeedDishResultPayload(CHAR_A, DishFeed.Outcome.FED, "米饭", 1, false);
        ClientBookFeedback.acceptFeed(res, 100L);
        assertTrue(ClientBookFeedback.activeFeed(100L).isPresent());
        assertTrue(ClientBookFeedback.activeFeed(150L).orElseThrow().success());
        assertTrue(ClientBookFeedback.activeFeed(250L).isEmpty());
        ClientBookFeedback.clear();
    }

    @Test
    void pcrBookLayoutFitsInsideBothComfortableAndCompactScreensWithoutOverlap() {
        for (int[] size : new int[][] { { 854, 480 }, { 320, 240 } }) {
            PcrBookLayout layout = PcrBookLayout.at(size[0], size[1]);
            Box panel = layout.panel();
            assertTrue(panel.x() >= 0 && panel.y() >= 0, "panel must start on screen");
            assertTrue(panel.right() <= size[0] && panel.bottom() <= size[1], "panel must fit on screen");

            // Tabs stay inside tab strip and never overlap each other
            for (int i = 0; i < PcrBookLayout.TAB_COUNT; i++) {
                Box tab = layout.tabBox(i);
                assertTrue(tab.x() >= layout.tabStrip().x() && tab.right() <= layout.tabStrip().right());
                if (i > 0) {
                    assertTrue(tab.x() > layout.tabBox(i - 1).right(), "adjacent tabs must not overlap");
                }
            }

            // BOARD CG showcase and Growth card sit side-by-side inside body
            assertTrue(layout.boardCgBox().right() < layout.boardGrowthBox().x());
            assertTrue(layout.boardGrowthBox().right() <= layout.body().right());

            // FEED left growth and right pantry sit side-by-side inside body
            assertTrue(layout.feedGrowthBox().right() < layout.feedPantryBox().x());
            assertTrue(layout.feedPantryBox().right() <= layout.body().right());
            for (int i = 0; i < layout.feedVisibleDishes(); i++) {
                Box row = layout.feedDishRowBox(i);
                assertTrue(row.width() > 40 && row.height() >= 18);
                if (i > 0) {
                    assertTrue(row.y() > layout.feedDishRowBox(i - 1).bottom());
                }
            }
        }
    }
}

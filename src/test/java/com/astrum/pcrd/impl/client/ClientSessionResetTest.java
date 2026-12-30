package com.astrum.pcrd.impl.client;

import com.astrum.pcrd.api.v1.AstrumApi;
import com.astrum.pcrd.api.v1.CharacterDef;
import com.astrum.pcrd.api.v1.RegistryKeys;
import com.astrum.pcrd.impl.InternalIds;
import com.astrum.pcrd.impl.attach.Party;
import com.astrum.pcrd.impl.attach.UbCooldown;
import com.astrum.pcrd.impl.network.ChargeSyncPayload;
import com.astrum.pcrd.impl.network.PartyEditResultPayload;
import com.astrum.pcrd.impl.network.PartySyncPayload;
import com.astrum.pcrd.impl.network.RosterSyncPayload;
import com.astrum.pcrd.impl.network.UbCastFeedbackPayload;
import com.astrum.pcrd.impl.party.PartyRules;
import com.astrum.pcrd.impl.ub.CastGate;
import com.mojang.serialization.Lifecycle;
import java.util.List;
import java.util.Map;
import net.minecraft.core.MappedRegistry;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that disconnecting from a world or remote server clears every client-side session cache,
 * including partial multi-part roster frames, and unbinds {@link AstrumApi} when disconnecting from a
 * remote server where {@code ServerStoppedEvent} never fires.
 */
class ClientSessionResetTest {

    private static final ResourceLocation DJEETA = InternalIds.id("djeeta");

    @AfterEach
    void cleanUp() {
        ClientEvents.resetClientSession(true);
    }

    @Test
    void remoteDisconnectClearsAllCachesAndUnbindsApi() {
        MappedRegistry<CharacterDef> registry = new MappedRegistry<>(RegistryKeys.CHARACTERS, Lifecycle.stable());
        AstrumApi.bind(registry);

        ClientUbCache.accept(new ChargeSyncPayload(85.0f, Map.of(DJEETA, new UbCooldown(500L, 100))));
        ClientPartyCache.accept(PartySyncPayload.of(Party.empty().with(0, DJEETA), 1));
        ClientRosterCache.accept(new RosterSyncPayload(
                List.of(new RosterSyncPayload.Entry(DJEETA, 10, 50, 200, 5, 2)), false, 0, 1));
        // Also leave a partial multi-part transfer mid-flight to verify clear() resets reassembly state.
        ClientRosterCache.accept(new RosterSyncPayload(
                List.of(new RosterSyncPayload.Entry(DJEETA, 10, 50, 200, 5, 2)), false, 0, 2));
        ClientCastFeedback.accept(new UbCastFeedbackPayload(CastGate.Reason.PANICKING), 100L);
        ClientBookFeedback.accept(new PartyEditResultPayload(0, PartyRules.Reason.NOT_OWNED), 100L);
        WheelPreset.select(3);

        ClientEvents.resetClientSession(true);

        assertEquals(0.0f, ClientUbCache.charge(), 1e-6f);
        assertEquals(UbCooldown.NONE, ClientUbCache.cooldownOf(DJEETA));
        assertTrue(ClientPartyCache.isEmpty());
        assertEquals(0, ClientRosterCache.size());
        assertFalse(ClientRosterCache.quarantined());
        assertTrue(ClientCastFeedback.active(100L, RefusalFeedback.WINDOW_TICKS).isEmpty());
        assertTrue(ClientBookFeedback.active(100L).isEmpty());
        assertEquals(WheelPreset.DEFAULT_SLOT, WheelPreset.slot());
        assertTrue(AstrumApi.characters().isEmpty(), "remote disconnect must unbind the stale registry");
    }

    @Test
    void localDisconnectClearsCachesWithoutPrematurelyUnbindingIntegratedServerRegistry() {
        MappedRegistry<CharacterDef> registry = new MappedRegistry<>(RegistryKeys.CHARACTERS, Lifecycle.stable());
        AstrumApi.bind(registry);
        ClientUbCache.accept(new ChargeSyncPayload(100.0f, Map.of()));
        WheelPreset.select(4);

        ClientEvents.resetClientSession(false);

        assertEquals(0.0f, ClientUbCache.charge(), 1e-6f);
        assertEquals(WheelPreset.DEFAULT_SLOT, WheelPreset.slot());
        assertTrue(AstrumApi.characters().isPresent(),
                "integrated server shutdown unbinds AstrumApi via ServerStoppedEvent");
    }
}

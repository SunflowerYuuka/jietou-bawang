package com.astrum.pcrd.api.v1;

import com.astrum.pcrd.api.v1.event.UbActivatedEvent;
import com.astrum.pcrd.api.v1.event.UbChargeEvent;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the public {@link AstrumCombatApi} addon facade and the backward-compatible player
 * accessors added to {@link UbChargeEvent} and {@link UbActivatedEvent}.
 */
class AstrumCombatApiTest {

    private static final ResourceLocation SAMPLE_ID = ResourceLocation.fromNamespaceAndPath("astrum", "pecorine");

    @Test
    void ubEventsCarryOptionalServerPlayerAndStayBackwardCompatible() {
        UbChargeEvent legacyCharge = new UbChargeEvent(SAMPLE_ID, 12.5);
        assertNull(legacyCharge.player());
        assertEquals(SAMPLE_ID, legacyCharge.characterId());
        assertEquals(12.5, legacyCharge.amount(), 1e-6);

        UbChargeEvent withPlayer = new UbChargeEvent(null, SAMPLE_ID, 25.0);
        withPlayer.setAmount(30.0);
        assertNull(withPlayer.player());
        assertEquals(30.0, withPlayer.amount(), 1e-6);

        UbActivatedEvent legacyAct = new UbActivatedEvent(SAMPLE_ID, 2, true);
        assertNull(legacyAct.player());
        assertEquals(SAMPLE_ID, legacyAct.characterId());
        assertEquals(2, legacyAct.slot());
        assertTrue(legacyAct.enhanced());

        UbActivatedEvent actWithPlayer = new UbActivatedEvent(null, SAMPLE_ID, 0, false);
        assertNull(actWithPlayer.player());
        assertFalse(actWithPlayer.enhanced());
    }

    @Test
    void combatApiExposesAttributesAndHandlesNullInputsSafely() {
        assertNotNull(AstrumCombatApi.magicAttackAttribute());
        assertNotNull(AstrumCombatApi.critChanceAttribute());
        assertTrue(AstrumCombatApi.maxUbCharge() > 0.0);

        assertEquals(0.0, AstrumCombatApi.currentUbCharge(null), 1e-6);
        assertFalse(AstrumCombatApi.grantUbCharge(null, SAMPLE_ID, 10.0));
        assertEquals(0, AstrumCombatApi.grantShield(null, 8.0F, 5.0, SAMPLE_ID));
        assertFalse(AstrumCombatApi.applyDefenceDown(null, 1, 6.0));
        assertFalse(AstrumCombatApi.applyMagicDefenceDown(null, 1, 6.0));

        assertTrue(AstrumCombatApi.isWeaponAntiStripEnabled());
        assertTrue(AstrumCombatApi.isWeaponAntiSilenceEnabled());
        assertEquals(0, AstrumCombatApi.maxAffectionPartyCount(null));
        assertTrue(AstrumCombatApi.equippedWeaponStats(null).isEmpty());
        assertEquals(0, AstrumCombatApi.grantPartyExperience(null, 50));
        assertFalse(AstrumCombatApi.reduceWeaponActiveCooldown(null, 0.25));
    }
}

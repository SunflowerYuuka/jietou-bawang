package com.astrum.pcrd.impl.combat;

import org.jetbrains.annotations.ApiStatus;

/**
 * Unified 10x combat damage scale shared across skill damage hooks, Ultimate Burst damage,
 * signature weapons, EX flat attack ({@code FlatAttack.PHYSICAL_SCALE = 0.1}), and companion
 * relics so every offensive channel stays proportional.
 *
 * <p>Percentage-based mechanics (crit chance, max-HP {@code percent_damage}, speed, damage
 * reduction) are intentionally exempt.
 */
@ApiStatus.Internal
public final class CombatScale {

    public static final double DAMAGE_MULTIPLIER = 10.0;

    private CombatScale() {
    }

    public static double scaleDamage(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return 0.0;
        }
        return raw * DAMAGE_MULTIPLIER;
    }

    public static float scaleDamage(float raw) {
        if (!Float.isFinite(raw) || raw <= 0.0F) {
            return 0.0F;
        }
        return raw * (float) DAMAGE_MULTIPLIER;
    }
}

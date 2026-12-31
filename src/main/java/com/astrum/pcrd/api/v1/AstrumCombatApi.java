package com.astrum.pcrd.api.v1;

import com.astrum.pcrd.impl.attach.Attachments;
import com.astrum.pcrd.impl.attach.ShieldKind;
import com.astrum.pcrd.impl.effect.Crit;
import com.astrum.pcrd.impl.effect.MagicAttack;
import com.astrum.pcrd.impl.effect.PartyEffects;
import com.astrum.pcrd.impl.effect.Shields;
import com.astrum.pcrd.impl.ub.ChargeKernel;
import com.astrum.pcrd.impl.ub.UbCharge;
import com.astrum.pcrd.impl.weapon.WeaponAntiStripGuard;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import org.jetbrains.annotations.ApiStatus;

/**
 * Public combat & attribute integration facade for official and third-party Astrum addons
 * (such as accessory addons and Clan Battle boss addons).
 *
 * <p>Keeps addons strictly decoupled from {@code com.astrum.pcrd.impl.*} internals. All methods
 * are null-safe and return neutral defaults rather than throwing on uninitialized or invalid inputs.
 */
@ApiStatus.Experimental
public final class AstrumCombatApi {

    private AstrumCombatApi() {
    }

    /** {@return the registered {@code astrum:magic_attack} entity attribute holder} */
    public static Holder<Attribute> magicAttackAttribute() {
        return MagicAttack.MAGIC_DAMAGE;
    }

    /** {@return the registered {@code astrum:crit_chance} entity attribute holder} */
    public static Holder<Attribute> critChanceAttribute() {
        return Crit.CRIT_CHANCE;
    }

    /** {@return maximum UB gauge capacity in charge points} */
    public static double maxUbCharge() {
        return ChargeKernel.MAX_CHARGE;
    }

    /** {@return {@code player}'s current UB charge points, or {@code 0.0} when unavailable} */
    public static double currentUbCharge(ServerPlayer player) {
        if (player == null) {
            return 0.0;
        }
        return player.getData(Attachments.UB_STATE).charge();
    }

    /**
     * Credits (or drains if negative) UB charge points on {@code player}, passing through
     * {@link com.astrum.pcrd.api.v1.event.UbChargeEvent} and the player's charge-rate multiplier.
     */
    public static boolean grantUbCharge(ServerPlayer player, ResourceLocation sourceId, double delta) {
        if (player == null || sourceId == null || !Double.isFinite(delta) || delta == 0.0) {
            return false;
        }
        return UbCharge.apply(player, sourceId, delta);
    }

    /**
     * Grants a personal Astrum absorption shield to {@code player}.
     *
     * @param player   target player
     * @param amount   shield absorption HP (must be &gt; 0)
     * @param seconds  duration in seconds
     * @param sourceId attribution id for logging
     * @return number of recipients granted shield (0 or 1)
     */
    public static int grantShield(ServerPlayer player, float amount, double seconds, ResourceLocation sourceId) {
        if (player == null || amount <= 0.0F || !Float.isFinite(amount) || seconds <= 0.0) {
            return 0;
        }
        return Shields.apply(player, ShieldKind.BOTH, amount, seconds, sourceId, OptionalDouble.of(0.0));
    }

    /**
     * Applies physical defence-down ({@code astrum:defence_down}) to {@code target}.
     *
     * @param target  living target
     * @param tier    1-based tier (clamped to {@code [1, 5]})
     * @param seconds duration in seconds
     */
    public static boolean applyDefenceDown(LivingEntity target, int tier, double seconds) {
        return applyTieredDebuff(target, PartyEffects.defenceDownHolder(), tier, seconds);
    }

    /**
     * Applies magic defence-down ({@code astrum:magic_defence_down}) to {@code target}.
     *
     * @param target  living target
     * @param tier    1-based tier (clamped to {@code [1, 5]})
     * @param seconds duration in seconds
     */
    public static boolean applyMagicDefenceDown(LivingEntity target, int tier, double seconds) {
        return applyTieredDebuff(target, PartyEffects.magicDefenceDownHolder(), tier, seconds);
    }

    /** {@return whether core signature weapon anti-strip protection is enabled in server config} */
    public static boolean isWeaponAntiStripEnabled() {
        return WeaponAntiStripGuard.isAntiStripEnabled();
    }

    /** {@return whether core signature weapon anti-silence protection is enabled in server config} */
    public static boolean isWeaponAntiSilenceEnabled() {
        return WeaponAntiStripGuard.isAntiSilenceEnabled();
    }

    private static boolean applyTieredDebuff(LivingEntity target, Optional<Holder<MobEffect>> holderOpt,
            int tier, double seconds) {
        if (target == null || !target.isAlive() || holderOpt.isEmpty() || seconds <= 0.0 || !Double.isFinite(seconds)) {
            return false;
        }
        int clampedTier = Math.max(1, Math.min(5, tier));
        int ticks = Math.max(1, (int) Math.round(seconds * 20.0));
        return target.addEffect(new MobEffectInstance(holderOpt.get(), ticks, clampedTier - 1, false, true, true));
    }
}

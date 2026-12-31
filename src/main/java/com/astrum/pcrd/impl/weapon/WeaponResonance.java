package com.astrum.pcrd.impl.weapon;

import com.astrum.pcrd.api.v1.AstrumApi;
import com.astrum.pcrd.api.v1.WeaponDef;
import com.astrum.pcrd.impl.attach.Attachments;
import com.astrum.pcrd.impl.attach.Party;
import com.astrum.pcrd.impl.item.AstrumDataComponents;
import com.astrum.pcrd.impl.item.AstrumItems;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.ApiStatus;

/**
 * Runtime query and pure math for main-hand signature weapon resonance.
 *
 * <p>Resonance is active strictly when:
 * <ol>
 *   <li>The player holds {@code astrum:character_weapon} in their <b>main hand</b>;</li>
 *   <li>The weapon's {@code astrum:character_id} matches the character currently firing a skill or UB;</li>
 *   <li>That character is currently equipped in the player's active party.</li>
 * </ol>
 *
 * <p>This enhancement is completely independent of the 6★ affection tier upgrade and stacks cleanly
 * on top of 1★, 3★, and 6★ kits.
 */
@ApiStatus.Internal
public final class WeaponResonance {

    private WeaponResonance() {
    }

    /** {@return the character id stamped on {@code stack}, if it is a character weapon} */
    public static Optional<ResourceLocation> heldCharacterId(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.is(AstrumItems.CHARACTER_WEAPON.get())) {
            return Optional.empty();
        }
        return Optional.ofNullable(stack.get(AstrumDataComponents.WEAPON_CHARACTER_ID.get()));
    }

    /** {@return the weapon definition for {@code stack}, if it is a valid character weapon} */
    public static Optional<WeaponDef> weaponOf(ItemStack stack) {
        return heldCharacterId(stack).flatMap(AstrumApi::weaponForCharacter);
    }

    /** {@return the equipped signature weapon stack: Curios {@code astrum_weapon} slot when Curios is installed (with anti-silence anchor fallback), else main hand} */
    public static ItemStack equippedWeaponStack(Player player) {
        if (player == null) {
            return ItemStack.EMPTY;
        }
        if (CuriosWeaponCompat.isCuriosLoaded()) {
            ItemStack live = CuriosWeaponCompat.getEquippedWeapon(player);
            if (heldCharacterId(live).isPresent()) {
                return live;
            }
            if (WeaponAntiStripGuard.isAntiSilenceEnabled()) {
                ItemStack anchored = WeaponAntiStripGuard.anchoredWeapon(player);
                if (heldCharacterId(anchored).isPresent()) {
                    return anchored;
                }
            }
            return ItemStack.EMPTY;
        }
        ItemStack main = player.getMainHandItem();
        return heldCharacterId(main).isPresent() ? main : ItemStack.EMPTY;
    }

    /** {@return the character id of the player's currently equipped signature weapon} */
    public static Optional<ResourceLocation> equippedCharacterId(Player player) {
        return heldCharacterId(equippedWeaponStack(player));
    }

    /** {@return the weapon definition of the player's currently equipped signature weapon} */
    public static Optional<WeaponDef> equippedWeapon(Player player) {
        return weaponOf(equippedWeaponStack(player));
    }

    /**
     * {@return the active resonance for {@code characterId} on {@code player}, or empty if her weapon
     * is not equipped in the signature weapon slot or she is not in the active party}
     */
    public static Optional<WeaponDef.Resonance> activeFor(ServerPlayer player, ResourceLocation characterId) {
        if (player == null || characterId == null) {
            return Optional.empty();
        }
        Optional<ResourceLocation> equipped = equippedCharacterId(player);
        if (equipped.isEmpty() || !characterId.equals(equipped.get())) {
            return Optional.empty();
        }
        Party party = player.getData(Attachments.PARTY);
        boolean inParty = party.slots().stream()
                .anyMatch(slot -> slot.map(characterId::equals).orElse(false));
        if (!inParty) {
            return Optional.empty();
        }
        return AstrumApi.weaponForCharacter(characterId).map(WeaponDef::resonance);
    }

    /**
     * {@return whether {@code player} currently has {@code characterId}'s signature weapon equipped}
     */
    public static boolean isEquipped(Player player, ResourceLocation characterId) {
        if (player == null || characterId == null) {
            return false;
        }
        return equippedCharacterId(player).map(characterId::equals).orElse(false);
    }

    /** Pure helper: applies weapon skill multiplier onto an already-composed multiplier. */
    public static double scaleSkillMultiplier(double baseMultiplier, WeaponDef.Resonance resonance) {
        if (resonance == null || !Double.isFinite(baseMultiplier) || baseMultiplier <= 0.0) {
            return baseMultiplier;
        }
        return baseMultiplier * resonance.skillMultiplier();
    }

    /** Pure helper: applies weapon tier bonus onto a resolved tiered effect rung (0 stays unresolved). */
    public static int boostTier(int resolvedTier, int tierBonus) {
        if (resolvedTier <= 0 || tierBonus <= 0) {
            return resolvedTier;
        }
        return resolvedTier + tierBonus;
    }

    /** Pure helper: computes refunded UB charge points from max charge and refund fraction. */
    public static int refundChargePoints(int maxCharge, double refundFraction) {
        if (maxCharge <= 0 || !Double.isFinite(refundFraction) || refundFraction <= 0.0) {
            return 0;
        }
        double clamped = Math.max(0.0, Math.min(0.5, refundFraction));
        return (int) Math.round(maxCharge * clamped);
    }
}

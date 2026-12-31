package com.astrum.pcrd.impl.weapon;

import com.astrum.pcrd.api.v1.WeaponDef;
import com.astrum.pcrd.impl.InternalIds;
import com.astrum.pcrd.impl.effect.Crit;
import com.astrum.pcrd.impl.effect.MagicAttack;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.ApiStatus;

/**
 * Synchronizes passive attribute bonuses from the player's equipped signature weapon (in the
 * dedicated Curios {@code astrum_weapon} slot, or main-hand fallback when Curios is absent).
 *
 * <p>Diffs against the last applied weapon id per player so steady-state ticks do zero attribute
 * writes, and cleans up immediately when the weapon is unequipped or swapped.
 */
@ApiStatus.Internal
public final class WeaponAttributeSync {

    private static final ResourceLocation MOD_DAMAGE = InternalIds.id("curio_weapon_attack_damage");
    private static final ResourceLocation MOD_MAGIC = InternalIds.id("curio_weapon_magic_attack");
    private static final ResourceLocation MOD_CRIT = InternalIds.id("curio_weapon_crit_chance");
    private static final ResourceLocation MOD_REACH = InternalIds.id("curio_weapon_reach");

    /**
     * Passive attack-damage scale when worn in the Curios slot (so it complements the player's held
     * Minecraft sword/tool rather than double-stacking a full sword's damage on top).
     */
    public static final double PASSIVE_ATTACK_SCALE = 0.40;

    private static final Map<UUID, ResourceLocation> LAST_APPLIED = new HashMap<>();

    private WeaponAttributeSync() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(WeaponAttributeSync::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(WeaponAttributeSync::onLoggedOut);
        NeoForge.EVENT_BUS.addListener(WeaponAttributeSync::onServerStopping);
    }

    /** Pure helper: computes the passive Curios-slot attack bonus from a weapon's attackDamage stat. */
    public static double passiveAttackBonus(WeaponDef.Stats stats) {
        if (stats == null || stats.attackDamage() <= 0.0) {
            return 0.0;
        }
        return Math.round(stats.attackDamage() * PASSIVE_ATTACK_SCALE * 10.0) / 10.0;
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Optional<ResourceLocation> currentId = WeaponResonance.equippedCharacterId(player);
        ResourceLocation target = currentId.orElse(null);
        ResourceLocation previous = LAST_APPLIED.get(player.getUUID());
        if (target == null && previous == null) {
            return;
        }
        if (target != null && target.equals(previous)) {
            // Anti-silence integrity check: if an external curio-silence / dispel mod stripped our
            // passive attribute modifiers while the signature weapon is still worn, immediately restore them.
            if (WeaponAntiStripGuard.isAntiSilenceEnabled()) {
                WeaponResonance.equippedWeapon(player).ifPresent(def -> {
                    if (!hasAllExpectedModifiers(player, def.stats())) {
                        applyModifiers(player, def.stats());
                    }
                });
            }
            return;
        }
        clearModifiers(player);
        if (target != null) {
            WeaponResonance.equippedWeapon(player).ifPresent(def -> applyModifiers(player, def.stats()));
            LAST_APPLIED.put(player.getUUID(), target);
        } else {
            LAST_APPLIED.remove(player.getUUID());
        }
    }

    private static boolean hasAllExpectedModifiers(ServerPlayer player, WeaponDef.Stats stats) {
        double atk = passiveAttackBonus(stats);
        if (atk > 0.0 && !hasModifierValue(player, Attributes.ATTACK_DAMAGE, MOD_DAMAGE, atk)) {
            return false;
        }
        if (stats.magicAttack() > 0.0 && !hasModifierValue(player, MagicAttack.MAGIC_DAMAGE, MOD_MAGIC, stats.magicAttack())) {
            return false;
        }
        if (stats.critChance() > 0.0 && !hasModifierValue(player, Crit.CRIT_CHANCE, MOD_CRIT, stats.critChance())) {
            return false;
        }
        if (stats.reach() > 0.0 && !hasModifierValue(player, Attributes.ENTITY_INTERACTION_RANGE, MOD_REACH, stats.reach())) {
            return false;
        }
        return true;
    }

    private static boolean hasModifierValue(ServerPlayer player, Holder<Attribute> attr,
            ResourceLocation id, double expected) {
        AttributeInstance inst = player.getAttribute(attr);
        if (inst == null) {
            return true;
        }
        AttributeModifier mod = inst.getModifier(id);
        return mod != null && Math.abs(mod.amount() - expected) < 1e-6;
    }

    private static void applyModifiers(ServerPlayer player, WeaponDef.Stats stats) {
        double atk = passiveAttackBonus(stats);
        if (atk > 0.0) {
            setTransient(player, Attributes.ATTACK_DAMAGE, MOD_DAMAGE, atk);
        }
        if (stats.magicAttack() > 0.0) {
            setTransient(player, MagicAttack.MAGIC_DAMAGE, MOD_MAGIC, stats.magicAttack());
        }
        if (stats.critChance() > 0.0) {
            setTransient(player, Crit.CRIT_CHANCE, MOD_CRIT, stats.critChance());
        }
        if (stats.reach() > 0.0) {
            setTransient(player, Attributes.ENTITY_INTERACTION_RANGE, MOD_REACH, stats.reach());
        }
    }

    private static void clearModifiers(ServerPlayer player) {
        removeModifier(player, Attributes.ATTACK_DAMAGE, MOD_DAMAGE);
        removeModifier(player, MagicAttack.MAGIC_DAMAGE, MOD_MAGIC);
        removeModifier(player, Crit.CRIT_CHANCE, MOD_CRIT);
        removeModifier(player, Attributes.ENTITY_INTERACTION_RANGE, MOD_REACH);
    }

    private static void setTransient(ServerPlayer player, Holder<Attribute> attr,
            ResourceLocation id, double amount) {
        AttributeInstance inst = player.getAttribute(attr);
        if (inst == null) {
            return;
        }
        inst.removeModifier(id);
        inst.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
    }

    private static void removeModifier(ServerPlayer player, Holder<Attribute> attr, ResourceLocation id) {
        AttributeInstance inst = player.getAttribute(attr);
        if (inst != null) {
            inst.removeModifier(id);
        }
    }

    private static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_APPLIED.remove(event.getEntity().getUUID());
    }

    private static void onServerStopping(ServerStoppingEvent event) {
        LAST_APPLIED.clear();
    }
}

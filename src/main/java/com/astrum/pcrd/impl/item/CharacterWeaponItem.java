package com.astrum.pcrd.impl.item;

import com.astrum.pcrd.api.v1.AstrumApi;
import com.astrum.pcrd.api.v1.CharacterDef;
import com.astrum.pcrd.api.v1.WeaponDef;
import com.astrum.pcrd.impl.InternalIds;
import com.astrum.pcrd.impl.effect.Crit;
import com.astrum.pcrd.impl.effect.MagicAttack;
import com.astrum.pcrd.impl.weapon.WeaponAttributeSync;
import com.astrum.pcrd.impl.weapon.WeaponResonance;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;

/**
 * Single data-driven, unbreakable signature weapon relic ({@code astrum:character_weapon}).
 *
 * <p>Equipped in the dedicated Curios {@code astrum_weapon} slot (or held in main hand when Curios is
 * absent). Never takes durability damage or breaks; grants passive attributes, activates character
 * skill/UB resonance, and for weapons with an active skill ({@link WeaponDef#hasActiveSkill()}), fires
 * on demand via the dedicated weapon-active keybind.
 */
@ApiStatus.Internal
public final class CharacterWeaponItem extends Item {

    public static final String KEY_STYLE_MELEE = "astrum.weapon.style.melee";
    public static final String KEY_STYLE_MAGIC = "astrum.weapon.style.magic";
    public static final String KEY_STYLE_BOW = "astrum.weapon.style.bow";
    public static final String KEY_BOUND_CHARACTER = "astrum.weapon.bound_character";
    public static final String KEY_RESONANCE_HEADER = "astrum.weapon.resonance.header";
    public static final String KEY_MAGIC_CAST_HINT = "astrum.weapon.magic_cast_hint";
    public static final String KEY_BOW_HINT = "astrum.weapon.bow_hint";
    public static final String KEY_SLOT_HINT = "astrum.weapon.slot_hint";
    public static final String KEY_UNBOUND = "astrum.weapon.unbound";
    public static final String KEY_ACTIVE_NONE = "astrum.weapon.active.none";
    public static final String KEY_ACTIVE_PASSIVE = "astrum.weapon.active.passive";
    public static final String KEY_ACTIVE_COOLDOWN = "astrum.weapon.active.cooldown";

    private static final ResourceKey<DamageType> MAGIC_DAMAGE_TYPE =
            ResourceKey.create(Registries.DAMAGE_TYPE, InternalIds.id("magic"));
    private static final ResourceKey<DamageType> UB_DAMAGE_TYPE =
            ResourceKey.create(Registries.DAMAGE_TYPE, InternalIds.id("ub_damage"));

    private static final String TAG_NEXT_CAST_TICK = "astrum_weapon_next_cast";
    private static final String TAG_COOLDOWN_REDUCED_MARK = "astrum_weapon_cd_reduced_mark";
    private static final double MAGIC_CAST_RANGE = 24.0;
    private static final double BOW_CAST_RANGE = 42.0;
    private static final double HIT_INFLATE = 0.55;

    private static final int COLOR_NAME_MELEE = 0xF5C443;
    private static final int COLOR_NAME_MAGIC = 0x80D8FF;
    private static final int COLOR_NAME_BOW = 0xFF9F4A;
    private static final int COLOR_STYLE = 0xC6D4E8;
    private static final int COLOR_BOUND = 0xFFD980;
    private static final int COLOR_RESONANCE = 0x7CF2A7;
    private static final int COLOR_RESONANCE_BODY = 0xD8FFE6;
    private static final int COLOR_HINT = 0x99B4D4;
    private static final int COLOR_SLOT = 0x88E0FF;
    private static final int COLOR_LORE = 0xA8A4B4;
    private static final int COLOR_WARN = 0xFFB866;

    public CharacterWeaponItem(Properties properties) {
        super(properties);
    }

    /** Creates an unbreakable signature weapon stack bound to {@code characterId}. */
    public static ItemStack createFor(ResourceLocation characterId) {
        ItemStack stack = new ItemStack(AstrumItems.CHARACTER_WEAPON.get());
        if (characterId != null) {
            stack.set(AstrumDataComponents.WEAPON_CHARACTER_ID.get(), characterId);
        }
        return stack;
    }

    /** {@return language keys referenced by weapon tooltips and active-skill feedback} */
    public static Set<String> langKeys() {
        return Set.of(
                KEY_STYLE_MELEE,
                KEY_STYLE_MAGIC,
                KEY_STYLE_BOW,
                KEY_BOUND_CHARACTER,
                KEY_RESONANCE_HEADER,
                KEY_MAGIC_CAST_HINT,
                KEY_BOW_HINT,
                KEY_SLOT_HINT,
                KEY_UNBOUND,
                KEY_ACTIVE_NONE,
                KEY_ACTIVE_PASSIVE,
                KEY_ACTIVE_COOLDOWN,
                com.astrum.pcrd.impl.weapon.WeaponAntiStripGuard.KEY_ANTI_STRIP);
    }

    @Override
    public Component getName(ItemStack stack) {
        Optional<WeaponDef> defOpt = WeaponResonance.weaponOf(stack);
        if (defOpt.isPresent()) {
            WeaponDef def = defOpt.get();
            int color = switch (def.style()) {
                case MAGIC -> COLOR_NAME_MAGIC;
                case BOW -> COLOR_NAME_BOW;
                case MELEE -> COLOR_NAME_MELEE;
            };
            return Component.literal(def.displayName()).withColor(color);
        }
        return super.getName(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return WeaponResonance.heldCharacterId(stack).isPresent();
    }

    /**
     * Completely indestructible as a dropped item: immune to lava, fire, explosions, cactus, lightning,
     * anvils, and any other damage source.
     */
    @Override
    public boolean canBeHurtBy(ItemStack stack, DamageSource source) {
        return false;
    }

    /** Never takes durability damage even if an external mechanic attempts to damage it. */
    @Override
    public <T extends LivingEntity> int damageItem(ItemStack stack, int amount, T entity, Consumer<Item> onBroken) {
        return 0;
    }

    /** Never naturally despawns while lying on the ground. */
    @Override
    public int getEntityLifespan(ItemStack itemStack, Level level) {
        return Integer.MAX_VALUE;
    }

    /**
     * Keeps dropped signature weapons safe: unlimited lifetime, extinguishes fire, floats out of lava,
     * and rescues itself from falling into the void.
     */
    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (entity == null) {
            return false;
        }
        entity.setUnlimitedLifetime();
        if (entity.isOnFire()) {
            entity.clearFire();
        }
        if (entity.isInLava()) {
            Vec3 vel = entity.getDeltaMovement();
            entity.setDeltaMovement(vel.x * 0.85, Math.max(vel.y + 0.08, 0.14), vel.z * 0.85);
        }
        Level level = entity.level();
        int minY = level.getMinBuildHeight();
        if (entity.getY() < minY + 1.0) {
            entity.setPos(entity.getX(), minY + 4.0, entity.getZ());
            entity.setDeltaMovement(0.0, 0.12, 0.0);
            entity.setNoGravity(true);
        }
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip,
            TooltipFlag flag) {
        Optional<ResourceLocation> charIdOpt = WeaponResonance.heldCharacterId(stack);
        Optional<WeaponDef> defOpt = WeaponResonance.weaponOf(stack);
        if (charIdOpt.isEmpty() || defOpt.isEmpty()) {
            tooltip.add(Component.translatable(KEY_UNBOUND).withColor(COLOR_LORE));
            return;
        }
        WeaponDef def = defOpt.get();
        String styleKey = switch (def.style()) {
            case MAGIC -> KEY_STYLE_MAGIC;
            case BOW -> KEY_STYLE_BOW;
            case MELEE -> KEY_STYLE_MELEE;
        };
        tooltip.add(Component.translatable(styleKey).withColor(COLOR_STYLE));
        tooltip.add(Component.translatable(KEY_SLOT_HINT).withColor(COLOR_SLOT));

        String charName = AstrumApi.characters()
                .map(reg -> reg.get(charIdOpt.get()))
                .map(CharacterDef::displayName)
                .orElse(charIdOpt.get().getPath());
        tooltip.add(Component.translatable(KEY_BOUND_CHARACTER, charName).withColor(COLOR_BOUND));

        // Passive attribute preview line
        StringBuilder passiveLine = new StringBuilder();
        double passiveAtk = WeaponAttributeSync.passiveAttackBonus(def.stats());
        if (passiveAtk > 0.0) {
            passiveLine.append("物攻 +").append(String.format("%.1f", passiveAtk));
        }
        if (def.stats().magicAttack() > 0.0) {
            if (!passiveLine.isEmpty()) {
                passiveLine.append(" · ");
            }
            passiveLine.append("魔攻 +").append(String.format("%.0f", def.stats().magicAttack()));
        }
        if (def.stats().critChance() > 0.0) {
            if (!passiveLine.isEmpty()) {
                passiveLine.append(" · ");
            }
            passiveLine.append("暴击 +").append((int) Math.round(def.stats().critChance() * 100)).append("%");
        }
        if (def.stats().reach() > 0.0) {
            if (!passiveLine.isEmpty()) {
                passiveLine.append(" · ");
            }
            passiveLine.append("距离 +").append(String.format("%.2f", def.stats().reach()));
        }
        if (!passiveLine.isEmpty()) {
            tooltip.add(Component.literal("  " + passiveLine).withColor(0xE8F4FF));
        }

        if (!def.resonance().summary().isBlank()) {
            tooltip.add(Component.translatable(KEY_RESONANCE_HEADER).withColor(COLOR_RESONANCE));
            tooltip.add(Component.literal("  " + def.resonance().summary()).withColor(COLOR_RESONANCE_BODY));
        }

        if (def.style() == WeaponDef.Style.MAGIC) {
            tooltip.add(Component.translatable(KEY_MAGIC_CAST_HINT,
                    String.format("%.1f", def.stats().magicCastDamage())).withColor(COLOR_HINT));
        } else if (def.style() == WeaponDef.Style.BOW) {
            tooltip.add(Component.translatable(KEY_BOW_HINT).withColor(COLOR_HINT));
        }

        if (!def.lore().isBlank()) {
            tooltip.add(Component.literal(def.lore()).withColor(COLOR_LORE));
        }
    }

    /**
     * Server-authoritative trigger for the dedicated signature weapon active-skill keybind.
     */
    public static void activateEquipped(ServerPlayer caster) {
        if (caster == null || !(caster.level() instanceof ServerLevel level) || !caster.isAlive()) {
            return;
        }
        Optional<WeaponDef> defOpt = WeaponResonance.equippedWeapon(caster);
        if (defOpt.isEmpty()) {
            caster.displayClientMessage(Component.translatable(KEY_ACTIVE_NONE).withColor(COLOR_WARN), true);
            return;
        }
        WeaponDef def = defOpt.get();
        if (!def.hasActiveSkill()) {
            caster.displayClientMessage(
                    Component.translatable(KEY_ACTIVE_PASSIVE, def.displayName()).withColor(COLOR_HINT), true);
            return;
        }
        long now = level.getGameTime();
        long ready = caster.getPersistentData().getLong(TAG_NEXT_CAST_TICK);
        if (now < ready) {
            double remSec = (ready - now) / 20.0;
            caster.displayClientMessage(
                    Component.translatable(KEY_ACTIVE_COOLDOWN, String.format("%.1f", remSec))
                            .withColor(COLOR_WARN),
                    true);
            return;
        }
        caster.getPersistentData().putLong(TAG_NEXT_CAST_TICK, now + def.stats().castCooldownTicks());
        caster.getPersistentData().remove(TAG_COOLDOWN_REDUCED_MARK);
        if (def.style() == WeaponDef.Style.MAGIC) {
            castMagicBolt(level, caster, def);
        } else if (def.style() == WeaponDef.Style.BOW) {
            fireFlameShot(level, caster, def);
        }
    }

    /**
     * Reduces any newly-started signature weapon active-skill cooldown once per cast by {@code fraction}
     * (clamped to {@code [0.0, 0.75]}). Used by addons such as Princess Heart.
     */
    public static boolean reduceActiveCooldown(ServerPlayer player, double fraction) {
        if (player == null || !(player.level() instanceof ServerLevel level)
                || !Double.isFinite(fraction) || fraction <= 0.0) {
            return false;
        }
        long now = level.getGameTime();
        long ready = player.getPersistentData().getLong(TAG_NEXT_CAST_TICK);
        if (ready <= now) {
            return false;
        }
        if (player.getPersistentData().getLong(TAG_COOLDOWN_REDUCED_MARK) == ready) {
            return false;
        }
        double clamped = Math.min(0.75, fraction);
        long rem = ready - now;
        long nextReady = now + Math.max(1L, Math.round(rem * (1.0 - clamped)));
        player.getPersistentData().putLong(TAG_NEXT_CAST_TICK, nextReady);
        player.getPersistentData().putLong(TAG_COOLDOWN_REDUCED_MARK, nextReady);
        return true;
    }

    /**
     * Fires a raycast magic beam dealing {@code astrum:magic} ({@code #astrum:is_magic}) damage scaled by
     * {@code astrum:magic_attack} and {@code astrum:crit_chance}.
     */
    private static void castMagicBolt(ServerLevel level, ServerPlayer caster, WeaponDef def) {
        RayHit hit = traceRay(level, caster, MAGIC_CAST_RANGE);
        spawnBeamParticles(level, caster.getEyePosition().add(caster.getLookAngle().scale(0.8)),
                hit.endPos(), ParticleTypes.END_ROD, ParticleTypes.ELECTRIC_SPARK);
        level.playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7F, 1.35F);

        if (hit.target() != null) {
            DamageSource source = damageSource(level, caster, MAGIC_DAMAGE_TYPE);
            if (source == null) {
                return;
            }
            float base = (float) def.stats().magicCastDamage();
            float scaled = base
                    * (float) MagicAttack.scaleFor(caster, source)
                    * (float) Crit.factorFor(caster, level.getRandom(), OptionalDouble.empty());
            hit.target().hurt(source, scaled);
            level.sendParticles(ParticleTypes.END_ROD,
                    hit.endPos().x, hit.endPos().y, hit.endPos().z, 10, 0.25, 0.25, 0.25, 0.06);
        }
    }

    /**
     * Fires a blazing piercing flame shot for {@code BOW} signature weapons (e.g. Rino's 阳焰之箭).
     */
    private static void fireFlameShot(ServerLevel level, ServerPlayer caster, WeaponDef def) {
        RayHit hit = traceRay(level, caster, BOW_CAST_RANGE);
        spawnBeamParticles(level, caster.getEyePosition().add(caster.getLookAngle().scale(0.8)),
                hit.endPos(), ParticleTypes.FLAME, ParticleTypes.END_ROD);
        level.playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 1.0F, 1.05F);

        if (hit.target() != null) {
            DamageSource source = damageSource(level, caster, UB_DAMAGE_TYPE);
            if (source == null) {
                return;
            }
            float base = (float) (def.stats().attackDamage() * 1.15);
            float scaled = base * (float) Crit.factorFor(caster, level.getRandom(), OptionalDouble.empty());
            if (hit.target().hurt(source, scaled)) {
                hit.target().setRemainingFireTicks(120);
            }
            level.sendParticles(ParticleTypes.FLAME,
                    hit.endPos().x, hit.endPos().y, hit.endPos().z, 16, 0.35, 0.35, 0.35, 0.08);
        }
    }

    private record RayHit(LivingEntity target, Vec3 endPos) {
    }

    private static RayHit traceRay(ServerLevel level, ServerPlayer caster, double range) {
        Vec3 start = caster.getEyePosition();
        Vec3 look = caster.getLookAngle();
        Vec3 blockStop = start.add(look.scale(range));
        int steps = (int) Math.ceil(range * 2.0);
        for (int i = 1; i <= steps; i++) {
            double dist = (range * i) / steps;
            Vec3 p = start.add(look.scale(dist));
            BlockPos bp = BlockPos.containing(p.x, p.y, p.z);
            if (level.getBlockState(bp).blocksMotion()) {
                blockStop = p;
                break;
            }
        }

        double maxDistSq = start.distanceToSqr(blockStop);
        AABB search = caster.getBoundingBox().expandTowards(look.scale(range)).inflate(1.5);
        LivingEntity bestTarget = null;
        Vec3 bestPos = blockStop;
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, search,
                e -> e != caster && e.isAlive() && e.isPickable() && !e.isSpectator())) {
            AABB box = candidate.getBoundingBox().inflate(HIT_INFLATE);
            Optional<Vec3> hitOpt = box.clip(start, blockStop);
            if (hitOpt.isPresent()) {
                double dSq = start.distanceToSqr(hitOpt.get());
                if (dSq < maxDistSq) {
                    maxDistSq = dSq;
                    bestTarget = candidate;
                    bestPos = hitOpt.get();
                }
            }
        }
        return new RayHit(bestTarget, bestPos);
    }

    private static DamageSource damageSource(ServerLevel level, ServerPlayer caster,
            ResourceKey<DamageType> typeKey) {
        Optional<Registry<DamageType>> dtReg = level.registryAccess().registry(Registries.DAMAGE_TYPE);
        Holder<DamageType> holder = dtReg.flatMap(r -> r.getHolder(typeKey)).orElse(null);
        return holder == null ? null : new DamageSource(holder, caster, caster);
    }

    private static void spawnBeamParticles(ServerLevel level, Vec3 from, Vec3 to,
            SimpleParticleType primary, SimpleParticleType accent) {
        double dist = from.distanceTo(to);
        int steps = Math.max(4, Math.min(36, (int) Math.ceil(dist * 2.0)));
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double x = from.x + (to.x - from.x) * t;
            double y = from.y + (to.y - from.y) * t;
            double z = from.z + (to.z - from.z) * t;
            level.sendParticles(primary, x, y, z, 1, 0.03, 0.03, 0.03, 0.005);
            if (i % 3 == 0) {
                level.sendParticles(accent, x, y, z, 1, 0.04, 0.04, 0.04, 0.01);
            }
        }
    }
}

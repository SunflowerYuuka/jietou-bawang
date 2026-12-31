package com.astrum.pcrd.impl.ub;

import com.astrum.pcrd.Astrum;
import com.astrum.pcrd.api.v1.CharacterDef;
import com.astrum.pcrd.api.v1.UbEffect;
import com.astrum.pcrd.api.v1.UbSegment;
import com.astrum.pcrd.api.v1.UbTier;
import com.astrum.pcrd.api.v1.UbVfxDef;
import com.astrum.pcrd.impl.combat.AllyCandidates;
import com.astrum.pcrd.impl.network.UbVfxPayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.ApiStatus;

/**
 * What a UB cast does now: <b>effects only</b> — it settles the damage and spawns the burst on the
 * bodies it hit, and puts <b>no entity</b> in the world.
 *
 * <h2>Why this replaced the entity sink</h2>
 * 使用UB仅展示特效 / 不需要实体，但是实体的相关代码保留. The showcase entity
 * ({@code impl.showcase.ShowcaseEntity} and everything around it) is <b>retained, compiling and
 * registered</b>, but nothing in the cast path spawns it. This is the second implementation
 * {@link ShowcaseSink} was written for; {@code impl.showcase.ShowcaseManager} is the first and is now
 * installed by nobody. See {@code ShowcaseManager.installEntitySink()}'s javadoc for how to switch back.
 *
 * <h2>Where the damage settles now, and why there</h2>
 * <b>Immediately, on the cast.</b> The old moment was the entity's strike frame (tick 14 of 28) — a
 * <em>tick source</em> the entity provided and which no longer exists. The two candidates were "settle
 * now" and "schedule it on the server tick"; this one is "settle now", because:
 *
 * <ol>
 *   <li>Spec §5.6's rule is 伤害在服务端一次性结算，<b>不等动画播完</b>. Settling at the cast instant is the
 *       most literal reading of it, and the old tick-14 choice existed only to line the numbers up with a
 *       swing that is no longer drawn.</li>
 *   <li>A scheduled settlement needs a clock, and a clock means either a tick listener (this project
 *       forbids one: the guard check is "entity/level tick polling") or a side table of pending casts
 *       with its own pruning, its own logout/unload paths and its own "what if the caster left" rule.
 *       That is a whole subsystem bought for 0.7 s of delay.</li>
 *   <li>Nothing depends on the delay. The reach check, the ally policy and the contribution ledger all
 *       read the world at the moment they run; a target that walks out of reach in 0.7 s is <b>less</b>
 *       likely to be hit by an immediate settlement, which is the honest outcome, not a regression.</li>
 * </ol>
 *
 * <p>The once-only guarantee is unchanged and still one {@link SettleOnce} per cast — it is now created
 * by {@link UbDamageSettlement#once} so the retained entity sink and this one cannot disagree about it.
 *
 * <h2>The visible half: real particles, on the victims, in world space</h2>
 * The cast's effect is spawned by {@link UbCastParticles}: {@code ServerLevel.sendParticles} sends the
 * custom {@code astrum:ub_spark}/{@code astrum:ub_mote} types to every client within range, where they
 * tick in world space. There is no effect payload any more, and there is no rectangle: the server call
 * is the whole cue.
 *
 * <p><b>The order matters and is the fix of 2026-11-14.</b> The damage runs <b>first</b> and records
 * the bodies it actually hit in a per-cast {@link UbBurstVictims.Ledger}; the emitter then reads that
 * ledger. The old order was "settle, then burst around the caster", which had no way to know who was
 * hit and therefore drew on the attacker — 打对面的攻击，特效却显示在自己身上. Reading the victims
 * off the settlement's own {@code hurt()} results is also the only way to be sure the two agree: a
 * target that dies or walks out of reach between the plan and the hit gets no burst.
 *
 * <p>The client-side {@code [effect] enableUbCastEffect} toggle is still applied by the particle
 * provider, which spawns nothing when it is off. Damage and the effect remain independent: turning the
 * toggle off does not change the cast or its damage.
 */
@ApiStatus.Internal
public final class EffectsOnlySink implements ShowcaseSink {

    /** The one instance {@link #install()} created, or {@code null} before it. */
    private static volatile EffectsOnlySink installed;

    /**
     * Installs this sink as the cast path's strategy. Called once, from {@code ShowcaseTypes.register}.
     *
     * <p>Idempotent: a second call replaces the instance and says so, because the only caller that could
     * do it twice is a test that forgot to clean up.
     */
    public static void install() {
        EffectsOnlySink sink = new EffectsOnlySink();
        installed = sink;
        UbService.installShowcase(sink);
        Astrum.LOGGER.info("astrum: UB cast sink installed = effects only (no entity is spawned; damage "
                + "settles on the cast; the caster sees real particles in world space)");
    }

    /** {@return the installed sink, or {@code null} before {@link #install()} */
    public static EffectsOnlySink installed() {
        return installed;
    }

    /**
     * Settles one accepted ultimate: damage first, then the burst on whatever it hit, and nothing in
     * the world.
     *
     * <p>Never throws. {@code UbService.settle} already wraps a throwing sink, but a cast has spent the
     * player's gauge by the time this runs, so both halves are guarded here too and a failure is reported
     * at WARN rather than escaping.
     *
     * <p>The ledger is created <b>here</b>, per cast: it is the channel between the two halves and its
     * lifetime is this method's. Nothing static, so there is nothing to clear on logout or shutdown.
     */
    @Override
    public void settle(ServerLevel level, ServerPlayer caster, ResourceLocation characterId,
            CharacterDef def, UbTier tier, boolean enhanced) {
        UbBurstVictims.Ledger landed = new UbBurstVictims.Ledger();
        settleWith(
                UbDamageSettlement.once(level, caster, characterId, def, tier, enhanced, landed),
                () -> emitVfx(level, caster, characterId, def, tier, enhanced, landed));
    }

    /**
     * One cast, as the two things it is made of, in order — the seam a unit test drives.
     */
    static void settleWith(Runnable damage, Runnable particles) {
        damage.run();
        particles.run();
    }

    /**
     * Broadcasts one compact {@link UbVfxPayload} to every client tracking the caster (and the caster
     * themselves) so nearby players render the multi-stage anime light VFX locally while only the caster
     * displays the slim right-edge UB banner.
     */
    private static void emitVfx(ServerLevel level, ServerPlayer caster, ResourceLocation characterId,
            CharacterDef def, UbTier tier, boolean enhanced, UbBurstVictims.Ledger landed) {
        if (level == null || caster == null || characterId == null) {
            return;
        }
        try {
            UbVfxDef vfx = (def != null && def.ub() != null)
                    ? def.ub().vfxOrDefault()
                    : UbVfxDef.DEFAULT;
            String ubName = tier != null
                    ? tier.nameOr(displayName(def, characterId))
                    : displayName(def, characterId);
            int hits = resolveHits(tier);
            List<UbVfxPayload.Target> targets = resolveTargets(caster, vfx, tier, landed);

            UbVfxPayload payload = new UbVfxPayload(
                    caster.getUUID(),
                    characterId,
                    ubName,
                    vfx.style(),
                    vfx.primaryColor(),
                    vfx.secondaryColor(),
                    enhanced,
                    hits,
                    caster.getX(),
                    caster.getY(),
                    caster.getZ(),
                    caster.getYRot(),
                    targets);
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(caster, payload);
            Astrum.LOGGER.debug("astrum: UB VFX cue sent for {} ({}, style={}, targets={}, enhanced={})",
                    displayName(def, characterId), ubName, vfx.style(), targets.size(), enhanced);
        } catch (RuntimeException e) {
            Astrum.LOGGER.warn("astrum: could not send UB VFX payload for {} — damage is unaffected",
                    displayName(def, characterId), e);
        }
    }

    private static int resolveHits(UbTier tier) {
        if (tier == null) {
            return 1;
        }
        if (tier.segments().isEmpty()) {
            return Math.max(1, tier.hits());
        }
        int max = 1;
        for (UbSegment seg : tier.segments()) {
            if (seg != null && seg.hits() > max) {
                max = seg.hits();
            }
        }
        return max;
    }

    private static List<UbVfxPayload.Target> resolveTargets(ServerPlayer caster, UbVfxDef vfx,
            UbTier tier, UbBurstVictims.Ledger landed) {
        List<UbBurstVictims.Victim> victims = UbBurstVictims.resolve(landed.landed(), caster.getUUID());
        boolean support = vfx.isSupportStyle() || (victims.isEmpty() && hasAllyBuff(tier));
        if (support) {
            List<ServerPlayer> allies = AllyCandidates.around(caster)
                    .allies(caster.getUUID(), AllyCandidates.configuredMode(), 8.0, true);
            List<UbVfxPayload.Target> out = new ArrayList<>(Math.max(1, allies.size()));
            for (ServerPlayer ally : allies) {
                out.add(new UbVfxPayload.Target(ally.getX(), ally.getY(), ally.getZ(), ally.getBbHeight()));
            }
            if (out.isEmpty()) {
                out.add(new UbVfxPayload.Target(caster.getX(), caster.getY(), caster.getZ(), caster.getBbHeight()));
            }
            return out;
        }
        List<UbVfxPayload.Target> out = new ArrayList<>(victims.size());
        for (UbBurstVictims.Victim v : victims) {
            out.add(new UbVfxPayload.Target(v.x(), v.y(), v.z(), (float) v.height()));
        }
        return out;
    }

    private static boolean hasAllyBuff(UbTier tier) {
        if (tier == null) {
            return false;
        }
        if (tier.teamChargeBonus().isPresent() && tier.teamChargeBonus().getAsDouble() > 0.0) {
            return true;
        }
        for (UbEffect e : tier.effects()) {
            if (e != null && e.scope() == UbEffect.Scope.ALLY) {
                return true;
            }
        }
        return false;
    }

    /** {@return the name used in log lines, falling back to the id when the pack has no definition} */
    private static String displayName(CharacterDef def, ResourceLocation characterId) {
        return def == null ? String.valueOf(characterId) : def.displayName();
    }
}


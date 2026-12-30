package com.astrum.pcrd.impl.ub;

import com.astrum.pcrd.api.v1.CharacterDef;
import com.astrum.pcrd.api.v1.EffectHook;
import com.astrum.pcrd.api.v1.EffectType;
import com.astrum.pcrd.api.v1.RegistryKeys;
import com.astrum.pcrd.api.v1.SkillLadder;
import com.astrum.pcrd.api.v1.UbEffect;
import com.astrum.pcrd.api.v1.UbTier;
import com.astrum.pcrd.impl.combat.AllyMode;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins the high-priority gameplay and data fixes:
 * <ul>
 *   <li>Saren's base UB hits every enemy within radius 7.0 (not only the nearest one);</li>
 *   <li>Nozomi's 6★ UB plans an effect-only AoE panic strike on enemies in radius 6.0 despite 0 damage;</li>
 *   <li>{@link UbDamageSettlement#teamChargeBonusOf} accepts positive finite values and degrades hostile ones;</li>
 *   <li>Tsumugi, Nozomi, Shizuru, and Christina carry the data clauses supported by existing mechanics.</li>
 * </ul>
 */
class UbFixesTest {

    private static CharacterDef load(String id) throws Exception {
        String path = "/data/astrum/" + Registries.elementsDirPath(RegistryKeys.CHARACTERS) + "/" + id + ".json";
        try (InputStream in = UbFixesTest.class.getResourceAsStream(path)) {
            assertNotNull(in, id + ".json must exist at " + path);
            var json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            return CharacterDef.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        }
    }

    @Test
    void sarenBaseUltimatePlansDamageAgainstAllEnemiesInRadiusSeven() throws Exception {
        CharacterDef saren = load("saren");
        UUID casterId = UUID.randomUUID();
        UUID near = UUID.randomUUID();
        UUID mid = UUID.randomUUID();
        UUID outside = UUID.randomUUID();
        List<UbDamage.Target> candidates = List.of(
                new UbDamage.Target(near, false, false, Optional.empty(), 2.0, false),
                new UbDamage.Target(mid, false, false, Optional.empty(), 6.5, false),
                new UbDamage.Target(outside, false, false, Optional.empty(), 7.5, false));

        UbDamage.Plan plan = UbDamage.plan(saren.ub().base(),
                new UbDamage.Caster(casterId, true), candidates, AllyMode.ALL_PLAYERS);

        assertEquals(List.of(near, mid), plan.targets(),
                "Phoenix Sword must strike every enemy inside radius 7.0, not just the nearest one");
        assertEquals(2, plan.hits().size());
        assertEquals(12.0, plan.total(), 1e-9);
    }

    @Test
    void nozomiEnhancedUltimatePlansAnEffectOnlyPanicStrikeOnAllEnemiesInRadiusSix() throws Exception {
        CharacterDef nozomi = load("nozomi");
        UUID casterId = UUID.randomUUID();
        UUID e1 = UUID.randomUUID();
        UUID e2 = UUID.randomUUID();
        UUID far = UUID.randomUUID();
        List<UbDamage.Target> candidates = List.of(
                new UbDamage.Target(e1, false, false, Optional.empty(), 2.0, false),
                new UbDamage.Target(e2, false, false, Optional.empty(), 5.5, false),
                new UbDamage.Target(far, false, false, Optional.empty(), 6.5, false));

        UbDamage.Plan plan = UbDamage.plan(nozomi.ub().enhanced(),
                new UbDamage.Caster(casterId, true), candidates, AllyMode.ALL_PLAYERS);

        assertTrue(plan.hits().isEmpty(), "nozomi's 6★ UB deals no damage");
        assertEquals(1, plan.segments().size(), "one effect-only panic clause must be planned");
        UbDamage.Strike strike = plan.segments().get(0);
        assertTrue(strike.effectOnly(), "clause must run via the effect-only branch");
        assertEquals(List.of(e1, e2), strike.targets());
    }

    @Test
    void teamChargeBonusHelperValidatesAmounts() {
        UbTier withBonus = new UbTier("ub_cast", 1, 10.0, OptionalDouble.empty(), Optional.empty(),
                List.of(), OptionalDouble.of(25.0), Optional.empty(), Optional.empty());
        UbTier absent = new UbTier("ub_cast", 1, 10.0, OptionalDouble.empty(), Optional.empty(),
                List.of(), OptionalDouble.empty(), Optional.empty(), Optional.empty());
        UbTier negative = new UbTier("ub_cast", 1, 10.0, OptionalDouble.empty(), Optional.empty(),
                List.of(), OptionalDouble.of(-5.0), Optional.empty(), Optional.empty());
        UbTier nan = new UbTier("ub_cast", 1, 10.0, OptionalDouble.empty(), Optional.empty(),
                List.of(), OptionalDouble.of(Double.NaN), Optional.empty(), Optional.empty());
        UbTier inf = new UbTier("ub_cast", 1, 10.0, OptionalDouble.empty(), Optional.empty(),
                List.of(), OptionalDouble.of(Double.POSITIVE_INFINITY), Optional.empty(), Optional.empty());

        assertEquals(25.0, UbDamageSettlement.teamChargeBonusOf(withBonus), 1e-9);
        assertEquals(0.0, UbDamageSettlement.teamChargeBonusOf(absent), 1e-9);
        assertEquals(0.0, UbDamageSettlement.teamChargeBonusOf(negative), 1e-9);
        assertEquals(0.0, UbDamageSettlement.teamChargeBonusOf(nan), 1e-9);
        assertEquals(0.0, UbDamageSettlement.teamChargeBonusOf(inf), 1e-9);
        assertEquals(0.0, UbDamageSettlement.teamChargeBonusOf(null), 1e-9);
    }

    @Test
    void tsumugiNozomiShizuruChristinaCarryUpdatedDataClauses() throws Exception {
        // Tsumugi: UB panic durations 2.5s / 4.0s, skill 2 slowness 240t
        CharacterDef tsumugi = load("tsumugi");
        UbEffect tsumugiBasePanic = tsumugi.ub().base().effects().stream()
                .filter(e -> e.type() == EffectType.PANIC).findFirst().orElseThrow();
        UbEffect tsumugiEnhPanic = tsumugi.ub().enhanced().effects().stream()
                .filter(e -> e.type() == EffectType.PANIC).findFirst().orElseThrow();
        assertEquals(2.5, tsumugiBasePanic.params().seconds().orElseThrow(), 1e-9);
        assertEquals(4.0, tsumugiEnhPanic.params().seconds().orElseThrow(), 1e-9);
        EffectHook.ApplyEffect slow = tsumugi.effects().stream()
                .filter(EffectHook.ApplyEffect.class::isInstance)
                .map(EffectHook.ApplyEffect.class::cast)
                .findFirst().orElseThrow();
        assertEquals(ResourceLocation.parse("minecraft:slowness"), slow.effect());
        assertEquals(240, slow.duration());

        // Nozomi: skill 1 tier 2 panic 2.0s
        CharacterDef nozomi = load("nozomi");
        SkillLadder soundSlash = nozomi.affection().skills().stream()
                .filter(s -> "sound_slash".equals(s.skill())).findFirst().orElseThrow();
        EffectHook nozomiPanic = soundSlash.tier2().orElseThrow().effects().stream()
                .filter(h -> h.type() == EffectType.PANIC).findFirst().orElseThrow();
        assertEquals(2.0, nozomiPanic.tieredParams().orElseThrow().seconds().orElseThrow(), 1e-9);

        // Shizuru: 6★ UB regeneration over 8.5s instead of one-shot heal_area
        CharacterDef shizuru = load("shizuru");
        UbEffect regen = shizuru.ub().enhanced().effects().stream()
                .filter(e -> e.type() == EffectType.ALLY_EFFECT)
                .findFirst().orElseThrow();
        assertEquals(ResourceLocation.parse("minecraft:regeneration"), regen.vanillaEffect().orElseThrow());
        assertEquals(8.5, regen.params().seconds().orElseThrow(), 1e-9);
        assertFalse(shizuru.ub().enhanced().effects().stream().anyMatch(e -> e.type() == EffectType.HEAL_AREA));

        // Christina: OVERLAY+ grants +10% crit damage for 180s
        CharacterDef christina = load("christina");
        SkillLadder overlay = christina.affection().skills().stream()
                .filter(s -> "overlay".equals(s.skill())).findFirst().orElseThrow();
        EffectHook.CritDamageUp critDmg = overlay.tier2().orElseThrow().effects().stream()
                .filter(EffectHook.CritDamageUp.class::isInstance)
                .map(EffectHook.CritDamageUp.class::cast)
                .findFirst().orElseThrow();
        assertEquals(10.0, critDmg.percent(), 1e-9);
        assertEquals(180.0, critDmg.seconds(), 1e-9);
    }
}

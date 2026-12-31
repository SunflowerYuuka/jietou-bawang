package com.astrum.pcrd.impl.weapon;

import com.astrum.pcrd.api.v1.RegistryKeys;
import com.astrum.pcrd.api.v1.WeaponDef;
import com.astrum.pcrd.impl.client.BookLayout.Box;
import com.astrum.pcrd.impl.client.PcrBookLayout;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies all 22 data-driven character signature weapons, their built-in textures/models,
 * resonance math, forging material checks, and the 5-tab Character Book Forge layout.
 */
class SignatureWeaponTest {

    private static final List<String> ALL_CHARACTERS = List.of(
            "ayane", "chika", "christina", "djeeta", "hiyori", "kokkoro", "kurumi", "kyaru",
            "kyoka", "mimi", "misogi", "muimi", "nozomi", "pecorine", "rei", "rino",
            "saren", "sheffy", "shizuru", "suzume", "tsumugi", "yui");

    @Test
    void everyShippedCharacterHasValidWeaponJsonModelAndBuiltinTexture() throws Exception {
        String weaponDir = "/data/astrum/" + Registries.elementsDirPath(RegistryKeys.WEAPONS) + "/";
        assertEquals("/data/astrum/astrum/weapon/", weaponDir);

        int magicCount = 0;
        int bowCount = 0;
        for (String id : ALL_CHARACTERS) {
            String path = weaponDir + id + ".json";
            try (InputStream in = getClass().getResourceAsStream(path)) {
                assertNotNull(in, "missing weapon JSON: " + path);
                String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                WeaponDef def = WeaponDef.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(text)).getOrThrow();
                assertEquals(ResourceLocation.fromNamespaceAndPath("astrum", id), def.characterId(),
                        id + " weapon must bind to astrum:" + id);
                assertFalse(def.displayName().isBlank(), id + " displayName must not be blank");
                assertFalse(def.resonance().summary().isBlank(), id + " resonance summary must not be blank");
                assertTrue(def.resonance().skillMultiplier() >= 1.2, id + " must enhance skills");
                assertTrue(def.resonance().ubDamageMultiplier() >= 1.2, id + " must enhance UB");
                assertFalse(def.recipe().isEmpty(), id + " must define survival forge ingredients");
                if (def.style() == WeaponDef.Style.MAGIC) {
                    assertTrue(def.stats().magicAttack() > 0.0, id + " magic weapon must grant magicAttack");
                    assertTrue(def.stats().magicCastDamage() > 0.0, id + " magic weapon must have cast damage");
                    magicCount++;
                } else if (def.style() == WeaponDef.Style.BOW) {
                    bowCount++;
                }
            }

            assertNotNull(getClass().getResourceAsStream("/assets/astrum/models/item/weapon/" + id + ".json"),
                    "missing model JSON for weapon: " + id);
            assertNotNull(getClass().getResourceAsStream("/assets/astrum/textures/item/weapon/" + id + ".png"),
                    "missing built-in pixel texture for weapon: " + id);
        }
        assertEquals(5, magicCount, "kyaru, kyoka, yui, chika, suzume should be magic weapons");
        assertEquals(1, bowCount, "rino should be a bow weapon");
    }

    @Test
    void weaponResonanceMathScalesCleanlyAndSafely() {
        WeaponDef.Resonance res = new WeaponDef.Resonance(1.30, 1, 1.25, 1, 0.20, 0.15, 2.0, "test");
        assertEquals(2.60, WeaponResonance.scaleSkillMultiplier(2.0, res), 1e-6);
        assertEquals(4, WeaponResonance.boostTier(3, res.skillTierBonus()));
        assertEquals(0, WeaponResonance.boostTier(0, res.skillTierBonus()),
                "unresolved tier 0 must remain unresolved");
        assertEquals(20, WeaponResonance.refundChargePoints(100, res.ubChargeRefund()));
        assertEquals(50, WeaponResonance.refundChargePoints(100, 0.99),
                "refund fraction must be capped at 50%");
    }

    @Test
    void forgeMaterialCheckMatchesExactInventoryCounts() {
        List<WeaponDef.IngredientCost> recipe = List.of(
                new WeaponDef.IngredientCost(ResourceLocation.withDefaultNamespace("netherite_ingot"), 1),
                new WeaponDef.IngredientCost(ResourceLocation.fromNamespaceAndPath("astrum", "memory_token"), 8));
        Map<ResourceLocation, Integer> enough = Map.of(
                ResourceLocation.withDefaultNamespace("netherite_ingot"), 2,
                ResourceLocation.fromNamespaceAndPath("astrum", "memory_token"), 8);
        Map<ResourceLocation, Integer> shortTokens = Map.of(
                ResourceLocation.withDefaultNamespace("netherite_ingot"), 1,
                ResourceLocation.fromNamespaceAndPath("astrum", "memory_token"), 7);

        assertTrue(WeaponForge.hasAllMaterials(recipe, id -> enough.getOrDefault(id, 0)));
        assertFalse(WeaponForge.hasAllMaterials(recipe, id -> shortTokens.getOrDefault(id, 0)));
    }

    @Test
    void forgeTabAndBoxesFitInsideBothWindowTiers() {
        for (int[] size : new int[][]{{480, 320}, {340, 240}}) {
            PcrBookLayout layout = PcrBookLayout.at(size[0], size[1]);
            assertEquals(5, PcrBookLayout.TAB_COUNT);
            Box lastTab = layout.tabBox(PcrBookLayout.TAB_COUNT - 1);
            assertTrue(lastTab.right() <= layout.tabStrip().right(),
                    "5th Forge tab must stay inside tabStrip on " + size[0] + "x" + size[1]);

            Box left = layout.forgeWeaponCardBox();
            Box right = layout.forgeRecipeCardBox();
            assertTrue(left.right() < right.x(), "weapon card and recipe card must not overlap");
            Box btn = layout.forgeActionButton();
            assertTrue(btn.bottom() <= right.bottom(), "forge button must fit inside recipe card");
        }
    }

    @Test
    void curiosDedicatedSlotResourcesAndPassiveStatsAreValid() {
        assertNotNull(getClass().getResourceAsStream("/data/astrum/curios/slots/astrum_weapon.json"),
                "Curios dedicated slot definition must exist");
        assertNotNull(getClass().getResourceAsStream("/data/astrum/curios/entities/astrum_player.json"),
                "Curios player slot attachment must exist");
        assertNotNull(getClass().getResourceAsStream("/data/curios/tags/item/astrum_weapon.json"),
                "Curios item tag for astrum_weapon must exist");
        assertNotNull(getClass().getResourceAsStream("/assets/astrum/textures/slot/empty_astrum_weapon_slot.png"),
                "Curios empty slot icon must exist");

        WeaponDef.Stats melee = new WeaponDef.Stats(9.0, -2.4, 0.0, 0.06, 0.5, 0.0, 14, "#FFD452");
        assertEquals(3.6, WeaponAttributeSync.passiveAttackBonus(melee), 1e-6);
    }

    @Test
    void signatureWeaponIsIndestructibleAgainstWorldDamageAndDespawn() throws Exception {
        Class<?> cls = com.astrum.pcrd.impl.item.CharacterWeaponItem.class;
        assertNotNull(cls.getDeclaredMethod("canBeHurtBy",
                net.minecraft.world.item.ItemStack.class,
                net.minecraft.world.damagesource.DamageSource.class),
                "signature weapons must override canBeHurtBy to block lava, fire, explosions, and cactus");
        assertNotNull(cls.getDeclaredMethod("damageItem",
                net.minecraft.world.item.ItemStack.class,
                int.class,
                net.minecraft.world.entity.LivingEntity.class,
                java.util.function.Consumer.class),
                "signature weapons must override damageItem to prevent durability loss");
        assertNotNull(cls.getDeclaredMethod("getEntityLifespan",
                net.minecraft.world.item.ItemStack.class,
                net.minecraft.world.level.Level.class),
                "signature weapons must override getEntityLifespan to prevent despawn");
        assertNotNull(cls.getDeclaredMethod("onEntityItemUpdate",
                net.minecraft.world.item.ItemStack.class,
                net.minecraft.world.entity.item.ItemEntity.class),
                "signature weapons must override onEntityItemUpdate for lava buoyancy and void rescue");
    }

    @Test
    void antiStripGuardBlocksCombatConfiscationAndAllowsManualCuriosMenuSwap() throws Exception {
        // Combat / closed menu -> forced strip must be blocked
        assertFalse(WeaponAntiStripGuard.isLegitimateUnequip(false, 1000L, 0L));
        assertFalse(WeaponAntiStripGuard.isLegitimateUnequip(false, 1000L, 900L));
        // Player actively has Curios UI open -> legitimate manual swap allowed
        assertTrue(WeaponAntiStripGuard.isLegitimateUnequip(true, 1000L, 1000L));
        // Short grace window right after closing Curios UI -> allowed
        assertTrue(WeaponAntiStripGuard.isLegitimateUnequip(false, 1004L, 1000L));
        // Past grace window -> protected again
        assertFalse(WeaponAntiStripGuard.isLegitimateUnequip(false, 1005L, 1000L));

        // Default protection toggles must both be enabled out of the box
        assertTrue(WeaponAntiStripGuard.isAntiStripEnabled(),
                "weapon.antiStrip must default to true");
        assertTrue(WeaponAntiStripGuard.isAntiSilenceEnabled(),
                "weapon.antiSilence must default to true");
        assertTrue(com.astrum.pcrd.impl.config.ServerConfig.WEAPON.antiStrip.getDefault(),
                "ServerConfig weapon.antiStrip default must be true");
        assertTrue(com.astrum.pcrd.impl.config.ServerConfig.WEAPON.antiSilence.getDefault(),
                "ServerConfig weapon.antiSilence default must be true");

        // Curios slot definition must keep signature weapon on death
        try (var in = getClass().getResourceAsStream("/data/astrum/curios/slots/astrum_weapon.json")) {
            assertNotNull(in);
            String json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(json.contains("\"drop_rule\": \"ALWAYS_KEEP\""),
                    "astrum_weapon Curios slot must declare ALWAYS_KEEP drop_rule");
        }
    }
}

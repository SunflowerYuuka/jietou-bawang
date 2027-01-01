package com.astrum.pcrd.api.v1;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Locale;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.ApiStatus;

/**
 * Static definition of a character's signature weapon, loaded from
 * {@code data/<namespace>/astrum/weapon/<id>.json}.
 *
 * <p>Holding this weapon in the main hand while the bound character is in the active party activates
 * {@link #resonance()}, enhancing that character's skills and ultimate independently of the 6★
 * affection tier upgrade.
 */
@ApiStatus.Experimental
public record WeaponDef(
        int schemaVersion,
        ResourceLocation characterId,
        String displayName,
        String lore,
        Style style,
        Stats stats,
        Resonance resonance,
        List<IngredientCost> recipe) {

    public static final Codec<WeaponDef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("schemaVersion", 1).forGetter(WeaponDef::schemaVersion),
            ResourceLocation.CODEC.fieldOf("characterId").forGetter(WeaponDef::characterId),
            Codec.STRING.fieldOf("displayName").forGetter(WeaponDef::displayName),
            Codec.STRING.optionalFieldOf("lore", "").forGetter(WeaponDef::lore),
            Style.CODEC.optionalFieldOf("style", Style.MELEE).forGetter(WeaponDef::style),
            Stats.CODEC.fieldOf("stats").forGetter(WeaponDef::stats),
            Resonance.CODEC.fieldOf("resonance").forGetter(WeaponDef::resonance),
            IngredientCost.CODEC.listOf().optionalFieldOf("recipe", List.of()).forGetter(WeaponDef::recipe)
    ).apply(instance, WeaponDef::new));

    public WeaponDef {
        displayName = displayName == null ? "" : displayName;
        lore = lore == null ? "" : lore;
        style = style == null ? Style.MELEE : style;
        recipe = recipe == null ? List.of() : List.copyOf(recipe);
    }

    /** {@return whether this signature weapon provides a keybind-triggered active skill} */
    public boolean hasActiveSkill() {
        return style == Style.MAGIC || style == Style.BOW;
    }

    /** Combat archetype determining how the weapon handles in the player's main hand. */
    public enum Style implements StringRepresentable {
        MELEE("melee"),
        MAGIC("magic"),
        BOW("bow");

        public static final Codec<Style> CODEC = StringRepresentable.fromEnum(Style::values);

        private final String id;

        Style(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    /** Base handheld attributes and cast parameters. */
    public record Stats(
            double attackDamage,
            double attackSpeed,
            double magicAttack,
            double critChance,
            double reach,
            double magicCastDamage,
            int castCooldownTicks,
            String vfxColor) {

        public static final Codec<Stats> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.DOUBLE.optionalFieldOf("attackDamage", 7.0).forGetter(Stats::attackDamage),
                Codec.DOUBLE.optionalFieldOf("attackSpeed", -2.4).forGetter(Stats::attackSpeed),
                Codec.DOUBLE.optionalFieldOf("magicAttack", 0.0).forGetter(Stats::magicAttack),
                Codec.DOUBLE.optionalFieldOf("critChance", 0.0).forGetter(Stats::critChance),
                Codec.DOUBLE.optionalFieldOf("reach", 0.0).forGetter(Stats::reach),
                Codec.DOUBLE.optionalFieldOf("magicCastDamage", 8.0).forGetter(Stats::magicCastDamage),
                Codec.INT.optionalFieldOf("castCooldownTicks", 14).forGetter(Stats::castCooldownTicks),
                Codec.STRING.optionalFieldOf("vfxColor", "#FFD452").forGetter(Stats::vfxColor)
        ).apply(instance, Stats::new));

        public Stats {
            attackDamage = sanitize(attackDamage, 0.0, 1000.0);
            attackSpeed = sanitize(attackSpeed, -3.6, 2.0);
            magicAttack = sanitize(magicAttack, 0.0, 1000.0);
            critChance = sanitize(critChance, 0.0, 1.0);
            reach = sanitize(reach, 0.0, 4.0);
            magicCastDamage = sanitize(magicCastDamage, 0.0, 1000.0);
            castCooldownTicks = Math.max(4, Math.min(200, castCooldownTicks));
            vfxColor = vfxColor == null || vfxColor.isBlank() ? "#FFD452" : vfxColor;
        }

        public int vfxRgb() {
            return parseHexColor(vfxColor, 0xFFD452);
        }
    }

    /**
     * Main-hand character resonance bonuses, applied strictly on top of the character's current
     * affection tier (1★ / 3★ / 6★) when this weapon is held in the main hand and the bound character
     * is in the active party.
     */
    public record Resonance(
            double skillMultiplier,
            int skillTierBonus,
            double ubDamageMultiplier,
            int ubTierBonus,
            double ubChargeRefund,
            double ubExtraCritChance,
            double ubRangeBonus,
            String summary) {

        public static final Resonance NEUTRAL =
                new Resonance(1.0, 0, 1.0, 0, 0.0, 0.0, 0.0, "");

        public static final Codec<Resonance> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.DOUBLE.optionalFieldOf("skillMultiplier", 1.25).forGetter(Resonance::skillMultiplier),
                Codec.INT.optionalFieldOf("skillTierBonus", 1).forGetter(Resonance::skillTierBonus),
                Codec.DOUBLE.optionalFieldOf("ubDamageMultiplier", 1.25).forGetter(Resonance::ubDamageMultiplier),
                Codec.INT.optionalFieldOf("ubTierBonus", 1).forGetter(Resonance::ubTierBonus),
                Codec.DOUBLE.optionalFieldOf("ubChargeRefund", 0.0).forGetter(Resonance::ubChargeRefund),
                Codec.DOUBLE.optionalFieldOf("ubExtraCritChance", 0.0).forGetter(Resonance::ubExtraCritChance),
                Codec.DOUBLE.optionalFieldOf("ubRangeBonus", 0.0).forGetter(Resonance::ubRangeBonus),
                Codec.STRING.optionalFieldOf("summary", "").forGetter(Resonance::summary)
        ).apply(instance, Resonance::new));

        public Resonance {
            skillMultiplier = sanitize(skillMultiplier, 1.0, 3.0);
            skillTierBonus = Math.max(0, Math.min(3, skillTierBonus));
            ubDamageMultiplier = sanitize(ubDamageMultiplier, 1.0, 3.0);
            ubTierBonus = Math.max(0, Math.min(3, ubTierBonus));
            ubChargeRefund = sanitize(ubChargeRefund, 0.0, 0.5);
            ubExtraCritChance = sanitize(ubExtraCritChance, 0.0, 1.0);
            ubRangeBonus = sanitize(ubRangeBonus, 0.0, 8.0);
            summary = summary == null ? "" : summary;
        }
    }

    /** One item ingredient required to forge this weapon inside the Character Book. */
    public record IngredientCost(ResourceLocation item, int count) {

        public static final Codec<IngredientCost> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("item").forGetter(IngredientCost::item),
                Codec.INT.optionalFieldOf("count", 1).forGetter(IngredientCost::count)
        ).apply(instance, IngredientCost::new));

        public IngredientCost {
            count = Math.max(1, Math.min(64 * 9, count));
        }
    }

    private static double sanitize(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    /** Parses a {@code #RRGGBB} color string, falling back cleanly on malformed input. */
    public static int parseHexColor(String hex, int fallback) {
        if (hex == null) {
            return fallback;
        }
        String trimmed = hex.trim().toUpperCase(Locale.ROOT);
        if (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1);
        }
        if (trimmed.length() != 6) {
            return fallback;
        }
        try {
            return Integer.parseInt(trimmed, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}

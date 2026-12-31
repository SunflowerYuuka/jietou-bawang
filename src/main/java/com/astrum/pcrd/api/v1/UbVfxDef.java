package com.astrum.pcrd.api.v1;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import java.util.Set;
import org.jetbrains.annotations.ApiStatus;

/**
 * Data-driven visual presentation for a character's UB cast: archetype style and two-tone anime light palette.
 *
 * <p>Declared optionally under {@code ub.vfx} in a character JSON so every character owns a distinct silhouette
 * and colour theme without hardcoding character identifiers in Java. Packs that omit {@code ub.vfx} fall back
 * cleanly to {@link #DEFAULT}.
 *
 * @param style          visual archetype identifier (e.g. {@code slash_arc}, {@code magic_sigil},
 *                       {@code aurora_heal})
 * @param primaryColor   24-bit RGB primary light colour ({@code 0x00RRGGBB})
 * @param secondaryColor 24-bit RGB accent / highlight colour ({@code 0x00RRGGBB})
 */
@ApiStatus.Experimental
public record UbVfxDef(String style, int primaryColor, int secondaryColor) {

    public static final String STYLE_SLASH_ARC = "slash_arc";
    public static final String STYLE_FLAME_WING = "flame_wing";
    public static final String STYLE_MAGIC_SIGIL = "magic_sigil";
    public static final String STYLE_STAR_BEAM = "star_beam";
    public static final String STYLE_SKY_BARRAGE = "sky_barrage";
    public static final String STYLE_FROST_HELIX = "frost_helix";
    public static final String STYLE_CYCLONE = "cyclone";
    public static final String STYLE_BOMB_BURST = "bomb_burst";
    public static final String STYLE_SHOCKWAVE = "shockwave";
    public static final String STYLE_THREAD_BIND = "thread_bind";
    public static final String STYLE_AURORA_HEAL = "aurora_heal";
    public static final String STYLE_STAGE_ENCORE = "stage_encore";

    /** All recognised archetype identifiers. */
    public static final Set<String> KNOWN_STYLES = Set.of(
            STYLE_SLASH_ARC,
            STYLE_FLAME_WING,
            STYLE_MAGIC_SIGIL,
            STYLE_STAR_BEAM,
            STYLE_SKY_BARRAGE,
            STYLE_FROST_HELIX,
            STYLE_CYCLONE,
            STYLE_BOMB_BURST,
            STYLE_SHOCKWAVE,
            STYLE_THREAD_BIND,
            STYLE_AURORA_HEAL,
            STYLE_STAGE_ENCORE
    );

    /** Clean golden-white slash fallback when a pack declares no {@code ub.vfx}. */
    public static final UbVfxDef DEFAULT = new UbVfxDef(STYLE_SLASH_ARC, 0xFFD452, 0xFFF6D6);

    /** Hex colour codec accepting {@code "#RRGGBB"} or {@code "RRGGBB"}. */
    public static final Codec<Integer> HEX_COLOR_CODEC = Codec.STRING.comapFlatMap(
            UbVfxDef::parseHexColor,
            UbVfxDef::formatHexColor);

    public static final Codec<UbVfxDef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.optionalFieldOf("style", STYLE_SLASH_ARC).forGetter(UbVfxDef::style),
            HEX_COLOR_CODEC.optionalFieldOf("primaryColor", DEFAULT.primaryColor())
                    .forGetter(UbVfxDef::primaryColor),
            HEX_COLOR_CODEC.optionalFieldOf("secondaryColor", DEFAULT.secondaryColor())
                    .forGetter(UbVfxDef::secondaryColor)
    ).apply(instance, UbVfxDef::new));

    public UbVfxDef {
        style = (style == null || style.isBlank())
                ? STYLE_SLASH_ARC
                : style.trim().toLowerCase(Locale.ROOT);
        primaryColor = primaryColor & 0xFFFFFF;
        secondaryColor = secondaryColor & 0xFFFFFF;
    }

    /** {@return whether this style centres on the caster and allied beneficiaries rather than enemy victims} */
    public boolean isSupportStyle() {
        return STYLE_AURORA_HEAL.equals(style) || STYLE_STAGE_ENCORE.equals(style);
    }

    private static DataResult<Integer> parseHexColor(String raw) {
        if (raw == null || raw.isBlank()) {
            return DataResult.error(() -> "empty hex colour");
        }
        String clean = raw.trim();
        if (clean.startsWith("#")) {
            clean = clean.substring(1);
        } else if (clean.startsWith("0x") || clean.startsWith("0X")) {
            clean = clean.substring(2);
        }
        if (clean.length() != 6) {
            return DataResult.error(() -> "expected 6-digit hex colour, got: " + raw);
        }
        try {
            return DataResult.success(Integer.parseInt(clean, 16) & 0xFFFFFF);
        } catch (NumberFormatException e) {
            return DataResult.error(() -> "invalid hex colour: " + raw);
        }
    }

    private static String formatHexColor(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }
}

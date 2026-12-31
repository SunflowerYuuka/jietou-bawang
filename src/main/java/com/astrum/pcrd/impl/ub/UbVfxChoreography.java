package com.astrum.pcrd.impl.ub;

import com.astrum.pcrd.api.v1.UbVfxDef;
import com.astrum.pcrd.impl.network.UbVfxPayload;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.ApiStatus;

/**
 * Pure, deterministic multi-stage UB VFX choreographer.
 *
 * <p>Turns a single {@link UbVfxPayload} into a clean, luminous Japanese anime light sequence ({@link Cue}s
 * scheduled across ticks {@code 0..14}, roughly 0.75 s) with:
 * <ul>
 *   <li>8 distinct visual archetypes (12 style identifiers) tailored to each character's palette;</li>
 *   <li>clean silhouettes and controlled particle counts that keep Boss fights completely readable;</li>
 *   <li>6★ ({@code enhanced}) escalation: royal golden caster seal at tick 0, elevated arc density, and a
 *       delayed golden aftershock shockwave + starlight burst.</li>
 * </ul>
 *
 * <p>Zero Minecraft client imports — 100% unit-testable in headless JUnit tests.
 */
@ApiStatus.Internal
public final class UbVfxChoreography {

    /** Sprite cell indices matching {@code assets/astrum/textures/particle/ub_light.png}. */
    public static final int CELL_ORB = 0;
    public static final int CELL_STAR4 = 1;
    public static final int CELL_STREAK = 2;
    public static final int CELL_CRESCENT = 3;
    public static final int CELL_RING = 4;
    public static final int CELL_DIAMOND = 5;
    public static final int CELL_PETAL = 6;
    public static final int CELL_FLARE = 7;

    /** Landsol royal gold palette for 6★ enhanced escalation layers. */
    public static final int ROYAL_GOLD = 0xFFE066;
    public static final int ROYAL_IVORY = 0xFFF9E2;

    /** Maximum cues emitted per single cast to keep frames silky even on large AOE hits. */
    public static final int MAX_CUES_PER_CAST = 720;

    /** Per-cell size amplification applied in the final pass (readability at combat distance). */
    static final float SCALE_RING = 1.30F;
    static final float SCALE_FLARE = 1.55F;
    static final float SCALE_ORB = 1.80F;
    static final float SCALE_SHAPE = 2.00F;

    /** Lifetime stretch for drifting cues (precisely-timed projectiles with drag >= 0.98 keep theirs). */
    static final float LIFE_STRETCH = 1.40F;

    /**
     * One scheduled luminous particle cue.
     *
     * @param delayTick  client ticks after cast arrival (0 = immediate)
     * @param cell       atlas cell index in {@code ub_light.png} (0..7)
     * @param x          world spawn x
     * @param y          world spawn y
     * @param z          world spawn z
     * @param vx         initial x velocity (blocks/tick)
     * @param vy         initial y velocity (blocks/tick)
     * @param vz         initial z velocity (blocks/tick)
     * @param colorRgb   24-bit RGB tint
     * @param sizeStart  initial quad radius
     * @param sizeEnd    final quad radius at end of lifetime
     * @param lifetime   particle lifetime in ticks
     * @param roll       initial Z-roll angle in radians
     * @param rollSpeed  Z-roll delta per tick
     * @param alphaPeak  peak alpha (0..1)
     * @param drag       per-tick velocity multiplier (0.80..1.00)
     */
    public record Cue(
            int delayTick,
            int cell,
            double x,
            double y,
            double z,
            double vx,
            double vy,
            double vz,
            int colorRgb,
            float sizeStart,
            float sizeEnd,
            int lifetime,
            float roll,
            float rollSpeed,
            float alphaPeak,
            float drag) {
    }

    private UbVfxChoreography() {
    }

    /** Builds the complete multi-stage cue list for one UB cast. */
    public static List<Cue> build(UbVfxPayload payload) {
        if (payload == null) {
            return List.of();
        }
        List<Cue> cues = new ArrayList<>(128);
        String style = payload.style();
        int primary = payload.primaryColor();
        int secondary = payload.secondaryColor();
        boolean enhanced = payload.enhanced();
        int hits = payload.hits();

        double cx = payload.casterX();
        double cy = payload.casterY();
        double cz = payload.casterZ();
        double yawRad = Math.toRadians(payload.casterYaw());
        // Minecraft yaw: 0 = +Z, 90 = -X
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);

        // Module C (Part 1): 6★ Royal Golden Caster Sparkles (3D octagram ground seal is drawn by UbVfxMeshRenderer).
        if (enhanced) {
            addCasterRoyalSeal(cues, cx, cy, cz, primary);
        }

        List<UbVfxPayload.Target> targets = payload.targets();
        if (targets.isEmpty()) {
            // Preview projection cleanly in front of caster so testing in open air frames the 3D VFX clearly.
            boolean support = isSupportStyle(style);
            if (support) {
                targets = List.of(new UbVfxPayload.Target(cx, cy, cz, 1.8F));
            } else {
                targets = List.of(new UbVfxPayload.Target(cx + fwdX * 3.8, cy, cz + fwdZ * 3.8, 1.8F));
            }
        }

        // Cap rendered targets so massive mob clusters stay crisp & lag-free.
        int maxTargets = Math.min(targets.size(), 8);
        float densityScale = maxTargets > 3 ? 0.65F : 1.0F;

        for (int idx = 0; idx < maxTargets && cues.size() < MAX_CUES_PER_CAST; idx++) {
            UbVfxPayload.Target t = targets.get(idx);
            // Direction from caster to target (horizontal unit vector).
            double dx = t.x() - cx;
            double dz = t.z() - cz;
            double len = Math.hypot(dx, dz);
            double dirX = len > 1e-4 ? dx / len : fwdX;
            double dirZ = len > 1e-4 ? dz / len : fwdZ;
            double rightX = -dirZ;
            double rightZ = dirX;

            switch (style) {
                case UbVfxDef.STYLE_FLAME_WING -> addFlameWing(
                        cues, cx, cy, cz, t, dirX, dirZ, rightX, rightZ, primary, secondary, enhanced, densityScale);
                case UbVfxDef.STYLE_MAGIC_SIGIL -> addMagicSigil(
                        cues, t, primary, secondary, enhanced, densityScale);
                case UbVfxDef.STYLE_STAR_BEAM -> addStarBeam(
                        cues, cx, cy, cz, t, dirX, dirZ, rightX, rightZ, primary, secondary, enhanced, densityScale);
                case UbVfxDef.STYLE_SKY_BARRAGE -> addSkyBarrage(
                        cues, t, dirX, dirZ, primary, secondary, enhanced, densityScale);
                case UbVfxDef.STYLE_FROST_HELIX -> addFrostHelix(
                        cues, t, primary, secondary, enhanced, densityScale);
                case UbVfxDef.STYLE_CYCLONE -> addCyclone(
                        cues, t, primary, secondary, enhanced, densityScale);
                case UbVfxDef.STYLE_BOMB_BURST -> addBombBurst(
                        cues, t, primary, secondary, enhanced, densityScale);
                case UbVfxDef.STYLE_SHOCKWAVE -> addShockwave(
                        cues, t, primary, secondary, enhanced, densityScale);
                case UbVfxDef.STYLE_THREAD_BIND -> addThreadBind(
                        cues, t, primary, secondary, enhanced, densityScale);
                case UbVfxDef.STYLE_AURORA_HEAL -> addAuroraHeal(
                        cues, t, primary, secondary, enhanced, densityScale);
                case UbVfxDef.STYLE_STAGE_ENCORE -> addStageEncore(
                        cues, t, primary, secondary, enhanced, densityScale);
                default -> addSlashArc(
                        cues, t, dirX, dirZ, rightX, rightZ, hits, primary, secondary, enhanced, densityScale);
            }

            // Archetype-clean lingering afterglow sparkles (no copy-paste generic rings!)
            if (idx < 4) {
                addAfterglowSparkles(cues, t, primary, secondary, style,
                        impactBeat(style, hits, enhanced));
            }

            // Module C (Part 2): 6★ Delayed Golden Aftershock Climax on primary target(s).
            if (enhanced && idx < 4) {
                addEnhancedAftershock(cues, t, primary, secondary, isSupportStyle(style));
            }
        }

        return amplify(cues);
    }

    /**
     * Final readability pass: enlarges every cue per cell family, stretches drifting lifetimes, and adds a
     * soft additive bloom halo behind the bold shapes so silhouettes read clearly at combat distance.
     */
    static List<Cue> amplify(List<Cue> raw) {
        List<Cue> out = new ArrayList<>(Math.min(MAX_CUES_PER_CAST, raw.size() + raw.size() / 3));
        List<Cue> halos = new ArrayList<>();
        for (Cue c : raw) {
            float k = switch (c.cell()) {
                case CELL_RING -> SCALE_RING;
                case CELL_FLARE -> SCALE_FLARE;
                case CELL_ORB -> SCALE_ORB;
                default -> SCALE_SHAPE;
            };
            int life = c.drag() >= 0.98F ? c.lifetime() : Math.round(c.lifetime() * LIFE_STRETCH);
            Cue big = new Cue(c.delayTick(), c.cell(), c.x(), c.y(), c.z(), c.vx(), c.vy(), c.vz(),
                    c.colorRgb(), c.sizeStart() * k, c.sizeEnd() * k, life,
                    c.roll(), c.rollSpeed(), c.alphaPeak(), c.drag());
            out.add(big);
            boolean bold = c.cell() == CELL_STAR4 || c.cell() == CELL_FLARE || c.cell() == CELL_CRESCENT;
            if (bold && big.sizeStart() >= 0.60F) {
                halos.add(new Cue(big.delayTick(), CELL_ORB, big.x(), big.y(), big.z(),
                        big.vx(), big.vy(), big.vz(), big.colorRgb(),
                        big.sizeStart() * 1.5F, big.sizeEnd() * 0.6F, life,
                        0.0F, 0.0F, 0.30F, big.drag()));
            }
        }
        for (Cue h : halos) {
            if (out.size() >= MAX_CUES_PER_CAST) {
                break;
            }
            out.add(h);
        }
        if (out.size() > MAX_CUES_PER_CAST) {
            return List.copyOf(out.subList(0, MAX_CUES_PER_CAST));
        }
        return List.copyOf(out);
    }

    /** {@return the tick at which each archetype's main blow visually lands} */
    static int impactBeat(String style, int hits, boolean enhanced) {
        return switch (style) {
            case UbVfxDef.STYLE_FLAME_WING -> 1;
            case UbVfxDef.STYLE_MAGIC_SIGIL -> 5;
            case UbVfxDef.STYLE_STAR_BEAM -> 3;
            case UbVfxDef.STYLE_SKY_BARRAGE -> 4;
            case UbVfxDef.STYLE_FROST_HELIX -> 6;
            case UbVfxDef.STYLE_CYCLONE -> 3;
            case UbVfxDef.STYLE_BOMB_BURST -> 2;
            case UbVfxDef.STYLE_SHOCKWAVE -> 0;
            case UbVfxDef.STYLE_THREAD_BIND -> 4;
            case UbVfxDef.STYLE_AURORA_HEAL, UbVfxDef.STYLE_STAGE_ENCORE -> 2;
            default -> {
                int slashCount = hits > 1 ? Math.min(4, hits) : (enhanced ? 2 : 1);
                yield (slashCount - 1) * 2 + 1;
            }
        };
    }

    // ------------------------------------------------------------------ Archetype-tailored afterglow

    private static void addAfterglowSparkles(List<Cue> out, UbVfxPayload.Target t,
            int primary, int secondary, String style, int beat) {
        boolean support = isSupportStyle(style);
        // Primary signature accent glint sized for combat readability (no generic billboard rings)
        int accentCell = switch (style) {
            case UbVfxDef.STYLE_FLAME_WING, UbVfxDef.STYLE_AURORA_HEAL -> CELL_PETAL;
            case UbVfxDef.STYLE_FROST_HELIX, UbVfxDef.STYLE_THREAD_BIND -> CELL_DIAMOND;
            case UbVfxDef.STYLE_CYCLONE -> CELL_CRESCENT;
            case UbVfxDef.STYLE_STAR_BEAM, UbVfxDef.STYLE_BOMB_BURST, UbVfxDef.STYLE_MAGIC_SIGIL -> CELL_FLARE;
            default -> CELL_STAR4;
        };
        double accentY = support ? (t.y() + 1.8) : t.chestY();
        out.add(new Cue(beat, accentCell, t.x(), accentY, t.z(), 0.0, support ? 0.03 : 0.01, 0.0,
                blend(secondary, 0xFFFFFF, 0.35F), 0.92F, 0.14F, 10, 0.25F, 0.08F, 0.90F, 0.92F));

        // Gentle lingering sparkles drifting upward for ~1.6 s after the 3D climax
        int motes = support ? 12 : 8;
        int driftCell = switch (style) {
            case UbVfxDef.STYLE_FLAME_WING, UbVfxDef.STYLE_CYCLONE, UbVfxDef.STYLE_AURORA_HEAL -> CELL_PETAL;
            case UbVfxDef.STYLE_FROST_HELIX, UbVfxDef.STYLE_THREAD_BIND -> CELL_DIAMOND;
            default -> CELL_STAR4;
        };
        for (int i = 0; i < motes; i++) {
            double ang = i * 2.399963;
            double r = 0.55 + (i % 4) * 0.35;
            out.add(new Cue(beat + 4 + i / 2, (i % 2 == 0) ? driftCell : CELL_ORB,
                    t.x() + Math.cos(ang) * r, t.y() + 0.35 + (i % 5) * 0.35, t.z() + Math.sin(ang) * r,
                    Math.cos(ang) * 0.015, 0.04 + (i % 3) * 0.01, Math.sin(ang) * 0.015,
                    (i % 2 == 0) ? secondary : primary,
                    0.14F, 0.02F, 19, (float) ang, 0.10F, 0.85F, 0.96F));
        }
    }

    private static boolean isSupportStyle(String style) {
        return UbVfxDef.STYLE_AURORA_HEAL.equals(style) || UbVfxDef.STYLE_STAGE_ENCORE.equals(style);
    }

    // ------------------------------------------------------------------ 1. SLASH ARC

    private static void addSlashArc(List<Cue> out, UbVfxPayload.Target t,
            double dirX, double dirZ, double rightX, double rightZ,
            int hits, int primary, int secondary, boolean enhanced, float scale) {
        double ty = t.chestY();
        int slashCount = hits > 1 ? Math.min(4, hits) : (enhanced ? 2 : 1);
        double[] tiltAngles = {0.42, -0.48, 0.15, -0.68};
        int arcSamples = Math.max(7, Math.round((enhanced ? 12 : 9) * scale));
        double arcRadius = enhanced ? 1.48 : 1.25;

        for (int s = 0; s < slashCount; s++) {
            int beat = s * 2;
            double tilt = tiltAngles[s % tiltAngles.length];
            boolean reverse = (s % 2 == 1);
            int arcColor = (s % 2 == 0) ? primary : blend(primary, secondary, 0.35F);

            // Crisp 3D tilted crescent arc sweeping across target chest
            for (int i = 0; i < arcSamples; i++) {
                double frac = (double) i / (arcSamples - 1);
                double a = (reverse ? (1.0 - frac) : frac) * 2.15 - 1.075; // ~123 deg sweep
                double localR = Math.sin(a) * arcRadius;
                double localF = (Math.cos(a) - 0.55) * arcRadius * 0.72;
                double localY = Math.sin(a) * Math.sin(tilt) * arcRadius * 0.85;

                double px = t.x() + rightX * localR + dirX * localF;
                double py = ty + localY;
                double pz = t.z() + rightZ * localR + dirZ * localF;

                double tanR = Math.cos(a) * (reverse ? -1.0 : 1.0);
                double vx = (rightX * tanR * 0.08) + dirX * 0.06;
                double vy = Math.cos(a) * Math.sin(tilt) * 0.05;
                double vz = (rightZ * tanR * 0.08) + dirZ * 0.06;

                boolean edge = (i == 0 || i == arcSamples - 1);
                int cell = (i % 3 == 1) ? CELL_CRESCENT : CELL_STREAK;
                float sz = edge ? 0.16F : (enhanced ? 0.34F : 0.28F);
                out.add(new Cue(beat, cell, px, py, pz, vx, vy, vz,
                        i % 2 == 0 ? arcColor : secondary,
                        sz, sz * 0.35F, 7 + (i % 3),
                        (float) (a + tilt), reverse ? -0.14F : 0.14F, 0.92F, 0.88F));
            }

            // Crisp anime cross-star flash at slash intersection
            out.add(new Cue(beat, CELL_STAR4, t.x(), ty, t.z(),
                    dirX * 0.02, 0.01, dirZ * 0.02,
                    secondary, enhanced ? 0.58F : 0.44F, 0.12F, 8,
                    (float) tilt, 0.06F, 0.95F, 0.92F));
        }

        // Clean directional sparks along the blow + ground slash ring
        int sparks = Math.max(5, Math.round((enhanced ? 10 : 7) * scale));
        int impactBeat = (slashCount - 1) * 2 + 1;
        for (int i = 0; i < sparks; i++) {
            double ang = (i * 2.399963);
            double spread = 0.22 + (i % 3) * 0.14;
            double vx = dirX * 0.20 + rightX * Math.cos(ang) * spread;
            double vy = 0.05 + Math.sin(ang) * 0.10;
            double vz = dirZ * 0.20 + rightZ * Math.cos(ang) * spread;
            out.add(new Cue(impactBeat, (i % 2 == 0) ? CELL_STAR4 : CELL_DIAMOND,
                    t.x() + dirX * 0.2, ty, t.z() + dirZ * 0.2,
                    vx, vy, vz,
                    (i % 3 == 0) ? secondary : primary,
                    0.16F, 0.03F, 10 + (i % 4), (float) ang, 0.18F, 0.88F, 0.90F));
        }
    }

    // ------------------------------------------------------------------ 2. FLAME WING

    private static void addFlameWing(List<Cue> out, double cx, double cy, double cz,
            UbVfxPayload.Target t, double dirX, double dirZ, double rightX, double rightZ,
            int primary, int secondary, boolean enhanced, float scale) {
        double ty = t.chestY();
        int feathersPerWing = Math.max(6, Math.round((enhanced ? 11 : 8) * scale));
        // Twin symmetrical phoenix wings unfurling cleanly behind the impact plane
        for (int side : new int[]{-1, 1}) {
            for (int i = 0; i < feathersPerWing; i++) {
                double u = (double) i / (feathersPerWing - 1);
                double span = 0.45 + u * (enhanced ? 2.15 : 1.75);
                double lift = Math.sin(u * Math.PI * 0.82) * (enhanced ? 1.45 : 1.15) + u * 0.35;
                double sweepBack = -u * 0.55;
                double px = t.x() + rightX * (side * span) + dirX * sweepBack;
                double py = ty + lift - 0.15;
                double pz = t.z() + rightZ * (side * span) + dirZ * sweepBack;

                double vx = rightX * (side * 0.055) + dirX * 0.04;
                double vy = 0.045 + u * 0.03;
                double vz = rightZ * (side * 0.055) + dirZ * 0.04;
                int beat = i / 3;
                int color = u > 0.6 ? secondary : primary;
                int cell = (i % 3 == 0) ? CELL_CRESCENT : CELL_PETAL;
                out.add(new Cue(beat, cell, px, py, pz, vx, vy, vz, color,
                        0.28F + (float) (0.12 * (1.0 - u)), 0.06F, 12 + (i % 4),
                        (float) (side * (0.4 + u * 0.9)), side * 0.05F, 0.90F, 0.91F));
            }
        }
        // Central solar flare + sweeping ground ember ring
        out.add(new Cue(1, CELL_FLARE, t.x(), ty + 0.15, t.z(),
                0.0, 0.02, 0.0, secondary, 0.55F, enhanced ? 1.25F : 0.95F, 10,
                0.0F, 0.08F, 0.90F, 0.94F));
        int embers = Math.max(8, Math.round((enhanced ? 14 : 10) * scale));
        for (int i = 0; i < embers; i++) {
            double ang = (2.0 * Math.PI * i) / embers;
            double r = 0.65;
            out.add(new Cue(3, (i % 2 == 0) ? CELL_ORB : CELL_PETAL,
                    t.x() + Math.cos(ang) * r, t.y() + 0.2, t.z() + Math.sin(ang) * r,
                    Math.cos(ang) * 0.09, 0.055 + (i % 3) * 0.015, Math.sin(ang) * 0.09,
                    (i % 2 == 0) ? primary : secondary,
                    0.18F, 0.04F, 14, (float) ang, 0.10F, 0.85F, 0.92F));
        }
    }

    // ------------------------------------------------------------------ 3. MAGIC SIGIL

    private static void addMagicSigil(List<Cue> out, UbVfxPayload.Target t,
            int primary, int secondary, boolean enhanced, float scale) {
        double groundY = t.y() + 0.12;
        double outerR = enhanced ? 1.85 : 1.50;
        int ringNodes = Math.max(10, Math.round((enhanced ? 18 : 14) * scale));

        // Beat 0: Crisp horizontal glowing magic circle at target's feet
        for (int i = 0; i < ringNodes; i++) {
            double ang = (2.0 * Math.PI * i) / ringNodes;
            double px = t.x() + Math.cos(ang) * outerR;
            double pz = t.z() + Math.sin(ang) * outerR;
            // Tangential rotation drift for spinning rune feel
            double tvx = -Math.sin(ang) * 0.045;
            double tvz = Math.cos(ang) * 0.045;
            out.add(new Cue(0, (i % 2 == 0) ? CELL_ORB : CELL_DIAMOND,
                    px, groundY, pz, tvx, 0.008, tvz,
                    (i % 3 == 0) ? secondary : primary,
                    0.17F, 0.05F, 14, (float) ang, 0.12F, 0.88F, 0.96F));
        }
        // Hexagram star vertices inside the circle
        for (int i = 0; i < 6; i++) {
            double ang = (Math.PI * i) / 3.0;
            double r = outerR * 0.62;
            out.add(new Cue(1, CELL_STAR4,
                    t.x() + Math.cos(ang) * r, groundY + 0.05, t.z() + Math.sin(ang) * r,
                    0.0, 0.02, 0.0, secondary, 0.22F, 0.06F, 12,
                    (float) ang, 0.08F, 0.92F, 0.95F));
        }

        // Beat 3-5: Clean luminous sky-to-ground magic pillar
        int pillarSteps = Math.max(8, Math.round((enhanced ? 14 : 10) * scale));
        for (int i = 0; i < pillarSteps; i++) {
            double frac = (double) i / (pillarSteps - 1);
            double py = groundY + (1.0 - frac) * 5.6;
            int beat = 3 + (i / 5);
            out.add(new Cue(beat, CELL_ORB, t.x(), py, t.z(),
                    0.0, -0.14, 0.0, (i % 2 == 0) ? primary : secondary,
                    enhanced ? 0.34F : 0.26F, 0.08F, 9, 0.0F, 0.0F, 0.86F, 0.92F));
            // Spiraling light thread around the pillar
            double spiralAng = frac * Math.PI * 3.0;
            double sr = 0.42 + (enhanced ? 0.15 : 0.0);
            out.add(new Cue(beat, CELL_STAR4,
                    t.x() + Math.cos(spiralAng) * sr, py, t.z() + Math.sin(spiralAng) * sr,
                    -Math.sin(spiralAng) * 0.05, -0.08, Math.cos(spiralAng) * 0.05,
                    secondary, 0.18F, 0.04F, 10, (float) spiralAng, 0.15F, 0.88F, 0.93F));
        }

        // Beat 5: Impact flare (3D ground hexagram + sky pillar rendered by UbVfxMeshRenderer)
        out.add(new Cue(5, CELL_FLARE, t.x(), t.chestY(), t.z(),
                0.0, 0.01, 0.0, secondary, 0.55F, enhanced ? 1.35F : 1.00F, 10,
                0.0F, 0.10F, 0.94F, 0.94F));
    }

    // ------------------------------------------------------------------ 4. STAR BEAM

    private static void addStarBeam(List<Cue> out, double cx, double cy, double cz,
            UbVfxPayload.Target t, double dirX, double dirZ, double rightX, double rightZ,
            int primary, int secondary, boolean enhanced, float scale) {
        double sx = cx + dirX * 0.85;
        double sy = cy + 1.25;
        double sz = cz + dirZ * 0.85;
        double ex = t.x();
        double ey = t.chestY();
        double ez = t.z();

        double bx = ex - sx;
        double by = ey - sy;
        double bz = ez - sz;
        double dist = Math.max(0.8, Math.sqrt(bx * bx + by * by + bz * bz));
        double ux = bx / dist;
        double uy = by / dist;
        double uz = bz / dist;

        int steps = Math.min(22, Math.max(7, (int) Math.round(dist * (enhanced ? 3.2 : 2.5) * scale)));
        for (int i = 0; i <= steps; i++) {
            double frac = (double) i / steps;
            double px = sx + bx * frac;
            double py = sy + by * frac;
            double pz = sz + bz * frac;
            int beat = (int) (frac * 3.0);

            // Crisp luminous beam core
            out.add(new Cue(beat, (i % 2 == 0) ? CELL_ORB : CELL_STREAK,
                    px, py, pz, ux * 0.07, uy * 0.07, uz * 0.07,
                    (i % 3 == 0) ? secondary : primary,
                    enhanced ? 0.25F : 0.20F, 0.04F, 9,
                    (float) (frac * Math.PI), 0.05F, 0.90F, 0.94F));

            // Helical starlight ribbon twisting around beam
            if (i % 2 == 0) {
                double ang = frac * Math.PI * 4.0;
                double hr = enhanced ? 0.36 : 0.26;
                double ox = rightX * Math.cos(ang) * hr;
                double oy = Math.sin(ang) * hr;
                double oz = rightZ * Math.cos(ang) * hr;
                out.add(new Cue(beat + 1, CELL_STAR4,
                        px + ox, py + oy, pz + oz,
                        ox * 0.08, oy * 0.08, oz * 0.08,
                        secondary, 0.16F, 0.03F, 10, (float) ang, 0.16F, 0.88F, 0.90F));
            }
        }

        // Cosmic starburst at target end
        out.add(new Cue(3, CELL_FLARE, ex, ey, ez, 0.0, 0.0, 0.0,
                secondary, 0.48F, enhanced ? 1.35F : 1.00F, 10, 0.0F, 0.12F, 0.95F, 0.95F));
        int stars = Math.max(6, Math.round((enhanced ? 12 : 8) * scale));
        for (int i = 0; i < stars; i++) {
            double ang = i * 2.399963;
            double elev = ((i % 3) - 1) * 0.45;
            double vx = Math.cos(ang) * Math.cos(elev) * 0.16;
            double vy = Math.sin(elev) * 0.14 + 0.03;
            double vz = Math.sin(ang) * Math.cos(elev) * 0.16;
            out.add(new Cue(3, (i % 2 == 0) ? CELL_STAR4 : CELL_DIAMOND,
                    ex, ey, ez, vx, vy, vz,
                    (i % 2 == 0) ? primary : secondary,
                    0.20F, 0.03F, 12, (float) ang, 0.20F, 0.90F, 0.89F));
        }
    }

    // ------------------------------------------------------------------ 5a. SKY BARRAGE

    private static void addSkyBarrage(List<Cue> out, UbVfxPayload.Target t,
            double dirX, double dirZ, int primary, int secondary, boolean enhanced, float scale) {
        int arrows = Math.max(6, Math.round((enhanced ? 14 : 10) * scale));
        for (int i = 0; i < arrows; i++) {
            int beat = (i * 7) / arrows;
            double ang = i * 2.399963;
            double rad = 0.25 + ((i % 5) / 4.0) * (enhanced ? 1.65 : 1.30);
            double landX = t.x() + Math.cos(ang) * rad;
            double landZ = t.z() + Math.sin(ang) * rad;
            double landY = t.y() + 0.15;

            // Slanted light arrow descending cleanly from high sky
            double startX = landX - dirX * 1.4;
            double startY = landY + 5.2;
            double startZ = landZ - dirZ * 1.4;
            double vx = (landX - startX) / 5.0;
            double vy = (landY - startY) / 5.0;
            double vz = (landZ - startZ) / 5.0;

            out.add(new Cue(beat, CELL_STREAK, startX, startY, startZ, vx, vy, vz,
                    (i % 2 == 0) ? primary : secondary,
                    0.26F, 0.14F, 6, 1.35F, 0.0F, 0.92F, 0.99F));
            // Feather tail glint
            out.add(new Cue(beat, CELL_STAR4, startX, startY + 0.35, startZ, vx * 0.9, vy * 0.9, vz * 0.9,
                    secondary, 0.14F, 0.03F, 6, (float) ang, 0.10F, 0.80F, 0.98F));
            // Crisp ground impact star glint 3 ticks later
            out.add(new Cue(beat + 3, (i % 2 == 0) ? CELL_STAR4 : CELL_DIAMOND,
                    landX, landY + 0.12, landZ, 0.0, 0.03, 0.0,
                    (i % 2 == 0) ? secondary : primary,
                    0.22F, 0.04F, 8, (float) ang, 0.10F, 0.88F, 0.94F));
        }
    }

    // ------------------------------------------------------------------ 5b. FROST HELIX

    private static void addFrostHelix(List<Cue> out, UbVfxPayload.Target t,
            int primary, int secondary, boolean enhanced, float scale) {
        double groundY = t.y() + 0.15;
        // Ground frost hexagram
        for (int i = 0; i < 6; i++) {
            double ang = (Math.PI * i) / 3.0;
            double r = enhanced ? 1.50 : 1.20;
            out.add(new Cue(0, CELL_DIAMOND,
                    t.x() + Math.cos(ang) * r, groundY, t.z() + Math.sin(ang) * r,
                    Math.cos(ang) * 0.04, 0.015, Math.sin(ang) * 0.04,
                    (i % 2 == 0) ? primary : secondary,
                    0.22F, 0.06F, 13, (float) ang, 0.12F, 0.90F, 0.94F));
        }
        // Twin ascending frost-dragon helix
        int steps = Math.max(10, Math.round((enhanced ? 18 : 14) * scale));
        for (int i = 0; i < steps; i++) {
            double frac = (double) i / (steps - 1);
            int beat = (int) (frac * 6.0);
            double r = (1.15 - frac * 0.45) * (enhanced ? 1.15 : 1.0);
            double py = groundY + frac * (enhanced ? 3.8 : 3.1);
            for (int arm = 0; arm < 2; arm++) {
                double ang = frac * Math.PI * 3.2 + arm * Math.PI;
                double px = t.x() + Math.cos(ang) * r;
                double pz = t.z() + Math.sin(ang) * r;
                out.add(new Cue(beat, (arm == 0) ? CELL_CRESCENT : CELL_DIAMOND,
                        px, py, pz,
                        -Math.sin(ang) * 0.07, 0.04, Math.cos(ang) * 0.07,
                        (arm == 0) ? primary : secondary,
                        0.22F, 0.05F, 10, (float) ang, 0.15F, 0.88F, 0.93F));
            }
        }
        // Moonlight crescent climax at apex
        out.add(new Cue(6, CELL_FLARE, t.x(), t.chestY() + 0.9, t.z(),
                0.0, 0.02, 0.0, secondary, 0.42F, enhanced ? 1.15F : 0.85F, 10,
                0.35F, 0.08F, 0.92F, 0.95F));
    }

    // ------------------------------------------------------------------ 5c. CYCLONE

    private static void addCyclone(List<Cue> out, UbVfxPayload.Target t,
            int primary, int secondary, boolean enhanced, float scale) {
        double groundY = t.y() + 0.15;
        int steps = Math.max(12, Math.round((enhanced ? 24 : 18) * scale));
        for (int i = 0; i < steps; i++) {
            double frac = (double) i / (steps - 1);
            int beat = (int) (frac * 6.0);
            double ang = frac * Math.PI * 5.0;
            double r = (0.45 + frac * 1.35) * (enhanced ? 1.15 : 1.0);
            double px = t.x() + Math.cos(ang) * r;
            double py = groundY + frac * (enhanced ? 3.6 : 2.9);
            double pz = t.z() + Math.sin(ang) * r;
            double tvx = -Math.sin(ang) * 0.11;
            double tvz = Math.cos(ang) * 0.11;
            int cell = (i % 3 == 0) ? CELL_CRESCENT : ((i % 3 == 1) ? CELL_PETAL : CELL_ORB);
            out.add(new Cue(beat, cell, px, py, pz, tvx, 0.065, tvz,
                    (i % 2 == 0) ? primary : secondary,
                    0.20F + (float) (frac * 0.10), 0.05F, 11,
                    (float) ang, 0.18F, 0.84F, 0.93F));
        }
    }

    // ------------------------------------------------------------------ 6a. BOMB BURST

    private static void addBombBurst(List<Cue> out, UbVfxPayload.Target t,
            int primary, int secondary, boolean enhanced, float scale) {
        double ty = t.chestY();
        // Beat 0: Crisp core flash warning spark
        out.add(new Cue(0, CELL_ORB, t.x(), ty, t.z(), 0.0, 0.01, 0.0,
                secondary, 0.22F, 0.42F, 4, 0.0F, 0.0F, 0.95F, 0.95F));
        // Beat 2: Radiant starburst explosion (3D explosion spikes rendered by UbVfxMeshRenderer)
        out.add(new Cue(2, CELL_FLARE, t.x(), ty, t.z(), 0.0, 0.0, 0.0,
                secondary, 0.60F, enhanced ? 1.50F : 1.15F, 9, 0.0F, 0.14F, 0.95F, 0.94F));

        int rays = Math.max(10, Math.round((enhanced ? 20 : 14) * scale));
        for (int i = 0; i < rays; i++) {
            double phi = Math.acos(1.0 - 2.0 * ((i + 0.5) / rays));
            double theta = i * 2.399963;
            double speed = (enhanced ? 0.22 : 0.17) + (i % 3) * 0.03;
            double vx = Math.sin(phi) * Math.cos(theta) * speed;
            double vy = Math.cos(phi) * speed * 0.8 + 0.03;
            double vz = Math.sin(phi) * Math.sin(theta) * speed;
            int cell = (i % 3 == 0) ? CELL_STAR4 : ((i % 3 == 1) ? CELL_STREAK : CELL_DIAMOND);
            out.add(new Cue(2 + (i % 2), cell, t.x(), ty, t.z(), vx, vy, vz,
                    (i % 2 == 0) ? primary : secondary,
                    0.22F, 0.04F, 11 + (i % 4), (float) theta, 0.20F, 0.90F, 0.87F));
        }
    }

    // ------------------------------------------------------------------ 6b. SHOCKWAVE

    private static void addShockwave(List<Cue> out, UbVfxPayload.Target t,
            int primary, int secondary, boolean enhanced, float scale) {
        double ty = t.chestY();
        out.add(new Cue(0, CELL_FLARE, t.x(), ty, t.z(), 0.0, 0.0, 0.0,
                secondary, 0.45F, 1.05F, 8, 0.0F, 0.08F, 0.92F, 0.94F));
        int waves = enhanced ? 3 : 2;
        int ringPoints = Math.max(8, Math.round((enhanced ? 14 : 10) * scale));
        for (int w = 0; w < waves; w++) {
            int beat = w * 3;
            double yPos = t.y() + 0.22 + w * 0.35;
            double speed = 0.14 + w * 0.04;
            int color = (w % 2 == 0) ? primary : secondary;
            for (int i = 0; i < ringPoints; i++) {
                double ang = (2.0 * Math.PI * i) / ringPoints + w * 0.3;
                double r = 0.45;
                out.add(new Cue(beat, (i % 2 == 0) ? CELL_ORB : CELL_STAR4,
                        t.x() + Math.cos(ang) * r, yPos, t.z() + Math.sin(ang) * r,
                        Math.cos(ang) * speed, 0.015, Math.sin(ang) * speed,
                        color, 0.16F, 0.03F, 10, (float) ang, 0.12F, 0.86F, 0.90F));
            }
        }
    }

    // ------------------------------------------------------------------ 7. THREAD BIND

    private static void addThreadBind(List<Cue> out, UbVfxPayload.Target t,
            int primary, int secondary, boolean enhanced, float scale) {
        double ty = t.chestY();
        int threads = enhanced ? 8 : 6;
        int ptsPerThread = Math.max(4, Math.round(5 * scale));
        double outerR = enhanced ? 1.85 : 1.50;

        // Beat 0-2: Luminous criss-cross threads closing into a diamond light cage
        for (int th = 0; th < threads; th++) {
            double ang = (2.0 * Math.PI * th) / threads;
            double sx = t.x() + Math.cos(ang) * outerR;
            double sy = ty + ((th % 2 == 0) ? 0.85 : -0.65);
            double sz = t.z() + Math.sin(ang) * outerR;

            double ex = t.x() + Math.cos(ang + Math.PI * 0.75) * 0.35;
            double ey = ty + ((th % 2 == 0) ? -0.45 : 0.55);
            double ez = t.z() + Math.sin(ang + Math.PI * 0.75) * 0.35;

            for (int p = 0; p < ptsPerThread; p++) {
                double frac = (double) p / (ptsPerThread - 1);
                double px = sx + (ex - sx) * frac;
                double py = sy + (ey - sy) * frac;
                double pz = sz + (ez - sz) * frac;
                // Gentle inward contraction velocity
                double vx = (t.x() - px) * 0.055;
                double vy = (ty - py) * 0.055;
                double vz = (t.z() - pz) * 0.055;
                out.add(new Cue(p / 2, (p == 0 || p == ptsPerThread - 1) ? CELL_DIAMOND : CELL_STREAK,
                        px, py, pz, vx, vy, vz,
                        (th % 2 == 0) ? primary : secondary,
                        0.17F, 0.05F, 12, (float) (ang + 0.7), 0.06F, 0.88F, 0.92F));
            }
        }
        // Beat 4: Snap-lock star flash
        out.add(new Cue(4, CELL_STAR4, t.x(), ty, t.z(), 0.0, 0.0, 0.0,
                secondary, 0.55F, 0.10F, 9, 0.785F, 0.12F, 0.95F, 0.95F));
    }

    // ------------------------------------------------------------------ 8a. AURORA HEAL

    private static void addAuroraHeal(List<Cue> out, UbVfxPayload.Target t,
            int primary, int secondary, boolean enhanced, float scale) {
        double groundY = t.y() + 0.12;
        double r = enhanced ? 1.80 : 1.45;
        // Gently rising luminous petals & stars (3D waving aurora curtains rendered by UbVfxMeshRenderer)
        int strands = Math.max(8, Math.round((enhanced ? 16 : 12) * scale));
        for (int i = 0; i < strands; i++) {
            double ang = (2.0 * Math.PI * i) / strands;
            int beat = (i % 4) * 2;
            double px = t.x() + Math.cos(ang) * r;
            double pz = t.z() + Math.sin(ang) * r;
            double tvx = -Math.sin(ang) * 0.025;
            double tvz = Math.cos(ang) * 0.025;
            int cell = (i % 3 == 0) ? CELL_PETAL : ((i % 3 == 1) ? CELL_STAR4 : CELL_ORB);
            out.add(new Cue(beat, cell, px, groundY + (i % 3) * 0.25, pz,
                    tvx, 0.075 + (i % 3) * 0.015, tvz,
                    (i % 2 == 0) ? primary : secondary,
                    0.20F, 0.05F, 17, (float) ang, 0.08F, 0.86F, 0.97F));
        }
    }

    // ------------------------------------------------------------------ 8b. STAGE ENCORE

    private static void addStageEncore(List<Cue> out, UbVfxPayload.Target t,
            int primary, int secondary, boolean enhanced, float scale) {
        double groundY = t.y() + 0.14;
        // Idol starlight confetti drifting inside the 3D spotlight cones
        int stars = Math.max(12, Math.round((enhanced ? 20 : 14) * scale));
        for (int i = 0; i < stars; i++) {
            double ang = (2.0 * Math.PI * i) / stars;
            double rad = 0.8 + (i % 3) * 0.45;
            out.add(new Cue(1 + (i % 5), (i % 2 == 0) ? CELL_STAR4 : CELL_DIAMOND,
                    t.x() + Math.cos(ang) * rad, groundY + 0.45 + (i % 4) * 0.55,
                    t.z() + Math.sin(ang) * rad,
                    Math.cos(ang) * 0.025, 0.045, Math.sin(ang) * 0.025,
                    (i % 2 == 0) ? primary : secondary,
                    0.22F, 0.04F, 16, (float) ang, 0.14F, 0.90F, 0.96F));
        }
    }

    // ------------------------------------------------------------------ Module C: 6★ Escalation

    private static void addCasterRoyalSeal(List<Cue> out, double cx, double cy, double cz, int primary) {
        double groundY = cy + 0.10;
        for (int i = 0; i < 8; i++) {
            double ang = (Math.PI * i) / 4.0;
            double r = 1.65;
            out.add(new Cue(0, (i % 2 == 0) ? CELL_STAR4 : CELL_DIAMOND,
                    cx + Math.cos(ang) * r, groundY + 0.08, cz + Math.sin(ang) * r,
                    Math.cos(ang) * 0.03, 0.035, Math.sin(ang) * 0.03,
                    (i % 2 == 0) ? ROYAL_GOLD : blend(primary, ROYAL_IVORY, 0.5F),
                    0.20F, 0.04F, 13, (float) ang, 0.10F, 0.86F, 0.95F));
        }
    }

    private static void addEnhancedAftershock(List<Cue> out, UbVfxPayload.Target t,
            int primary, int secondary, boolean support) {
        double y = support ? (t.y() + 1.6) : t.chestY();
        int beat = 8;
        for (int i = 0; i < 8; i++) {
            double ang = (Math.PI * i) / 4.0 + 0.25;
            double r = support ? 1.55 : 0.95;
            out.add(new Cue(beat + 1, CELL_STAR4,
                    t.x() + Math.cos(ang) * r, y + (i % 2) * 0.30, t.z() + Math.sin(ang) * r,
                    Math.cos(ang) * 0.08, 0.045, Math.sin(ang) * 0.08,
                    (i % 2 == 0) ? ROYAL_GOLD : blend(secondary, ROYAL_IVORY, 0.45F),
                    0.24F, 0.04F, 12, (float) ang, 0.14F, 0.90F, 0.92F));
        }
    }

    /** Linearly blends two 24-bit RGB colours. */
    public static int blend(int c1, int c2, float t) {
        float k = Math.max(0.0F, Math.min(1.0F, t));
        int r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        int r2 = (c2 >> 16) & 0xFF, g2 = (c2 >> 8) & 0xFF, b2 = c2 & 0xFF;
        int r = Math.round(r1 + (r2 - r1) * k);
        int g = Math.round(g1 + (g2 - g1) * k);
        int b = Math.round(b1 + (b2 - b1) * k);
        return (r << 16) | (g << 8) | b;
    }
}

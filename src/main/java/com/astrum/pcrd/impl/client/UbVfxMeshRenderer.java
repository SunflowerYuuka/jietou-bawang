package com.astrum.pcrd.impl.client;

import com.astrum.pcrd.api.v1.UbVfxDef;
import com.astrum.pcrd.impl.network.UbVfxPayload;
import com.astrum.pcrd.impl.ub.UbVfxChoreography;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.ApiStatus;
import org.joml.Matrix4f;

/**
 * True 3D world-space anime light geometry renderer for Union Bursts (rendered at
 * {@code RenderLevelStageEvent.Stage.AFTER_PARTICLES} with full frame-rate {@code partialTick}
 * interpolation).
 *
 * <h2>Two-pass daylight + night readability</h2>
 * Every active cast is drawn in two batched passes (two GPU draw calls total across all active casts):
 * <ol>
 *   <li><b>Pass 1 (Translucent Color Silhouette, {@code SRC_ALPHA, ONE_MINUS_SRC_ALPHA})</b>: rich,
 *       vivid theme colours so sword crescents, wings, beams, lances, tornadoes, aurora curtains, and
 *       spotlights remain unmistakably sharp even against bright daytime sky or snow.</li>
 *   <li><b>Pass 2 (Additive Radiant Core, {@code SRC_ALPHA, ONE})</b>: pure white-tinted inner cores
 *       and luminous edge bloom for crisp, translucent Japanese anime glow.</li>
 * </ol>
 *
 * <p>Each of the 12 UB styles renders its own distinct 3D geometry silhouette rather than sharing
 * generic circles/rings.
 */
@ApiStatus.Internal
@OnlyIn(Dist.CLIENT)
final class UbVfxMeshRenderer {

    /** Active 3D cast duration in client ticks (~1.35 seconds). */
    static final int MESH_DURATION_TICKS = 27;

    private static final int WHITE = 0xFFFFFF;
    private static final int ROYAL_GOLD = UbVfxChoreography.ROYAL_GOLD;
    private static final int ROYAL_IVORY = UbVfxChoreography.ROYAL_IVORY;

    record ActiveMesh(UbVfxPayload payload, int elapsedTick) {
    }

    private UbVfxMeshRenderer() {
    }

    static void renderAll(List<ActiveMesh> meshes, Matrix4f pose, Vec3 cam, float partialTick) {
        if (meshes.isEmpty()) {
            return;
        }
        Tesselator tess = Tesselator.getInstance();
        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        try {
            // Pass 1: Vivid translucent colour silhouettes (daylight clarity)
            RenderSystem.defaultBlendFunc();
            BufferBuilder baseBuf = tess.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            MeshBuilder base = new MeshBuilder(baseBuf, pose, cam.x, cam.y, cam.z, false);
            for (ActiveMesh m : meshes) {
                emitCast(base, m.payload(), (m.elapsedTick() + partialTick) / (float) MESH_DURATION_TICKS);
            }
            if (base.hasGeometry()) {
                MeshData data = baseBuf.build();
                if (data != null) {
                    BufferUploader.drawWithShader(data);
                }
            }

            // Pass 2: Additive luminous white-tinted energy cores (anime glow)
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            BufferBuilder glowBuf = tess.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            MeshBuilder glow = new MeshBuilder(glowBuf, pose, cam.x, cam.y, cam.z, true);
            for (ActiveMesh m : meshes) {
                emitCast(glow, m.payload(), (m.elapsedTick() + partialTick) / (float) MESH_DURATION_TICKS);
            }
            if (glow.hasGeometry()) {
                MeshData data = glowBuf.build();
                if (data != null) {
                    BufferUploader.drawWithShader(data);
                }
            }
        } finally {
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    private static void emitCast(MeshBuilder mb, UbVfxPayload p, float t) {
        if (t < 0.0F || t > 1.0F) {
            return;
        }
        String style = p.style();
        int primary = p.primaryColor();
        int secondary = p.secondaryColor();
        boolean enhanced = p.enhanced();
        int hits = p.hits();

        double cx = p.casterX();
        double cy = p.casterY();
        double cz = p.casterZ();
        double yawRad = Math.toRadians(p.casterYaw());
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);

        // 6★ Royal Golden Octagram Ground Seal under caster (distinct geometric 8-point star, flat on ground)
        if (enhanced && t < 0.72F) {
            float sealAlpha = envelope(t / 0.72F, 0.12F, 0.50F) * 0.78F;
            float sealR = 1.4F + easeOut(Math.min(1.0F, t * 3.5F)) * 1.15F;
            drawGeometricSeal(mb, cx, cy + 0.06, cz, sealR, t * 1.6F, 8, ROYAL_GOLD, ROYAL_IVORY, sealAlpha);
        }

        List<UbVfxPayload.Target> targets = p.targets();
        if (targets.isEmpty()) {
            boolean support = isSupportStyle(style);
            targets = support
                    ? List.of(new UbVfxPayload.Target(cx, cy, cz, 1.8F))
                    : List.of(new UbVfxPayload.Target(cx + fwdX * 3.8, cy, cz + fwdZ * 3.8, 1.8F));
        }

        int maxTargets = Math.min(targets.size(), 6);
        for (int idx = 0; idx < maxTargets; idx++) {
            UbVfxPayload.Target target = targets.get(idx);
            double dx = target.x() - cx;
            double dz = target.z() - cz;
            double len = Math.hypot(dx, dz);
            double dirX = len > 1e-4 ? dx / len : fwdX;
            double dirZ = len > 1e-4 ? dz / len : fwdZ;
            double rightX = -dirZ;
            double rightZ = dirX;

            switch (style) {
                case UbVfxDef.STYLE_FLAME_WING ->
                        drawFlameWing(mb, target, dirX, dirZ, rightX, rightZ, primary, secondary, enhanced, t);
                case UbVfxDef.STYLE_MAGIC_SIGIL ->
                        drawMagicSigil(mb, target, primary, secondary, enhanced, t);
                case UbVfxDef.STYLE_STAR_BEAM ->
                        drawStarBeam(mb, cx, cy, cz, target, dirX, dirZ, rightX, rightZ, primary, secondary, enhanced, t);
                case UbVfxDef.STYLE_SKY_BARRAGE ->
                        drawSkyBarrage(mb, target, dirX, dirZ, primary, secondary, enhanced, t);
                case UbVfxDef.STYLE_FROST_HELIX ->
                        drawFrostHelix(mb, target, dirX, dirZ, rightX, rightZ, primary, secondary, enhanced, t);
                case UbVfxDef.STYLE_CYCLONE ->
                        drawCyclone(mb, target, primary, secondary, enhanced, t);
                case UbVfxDef.STYLE_BOMB_BURST ->
                        drawBombBurst(mb, target, primary, secondary, enhanced, t);
                case UbVfxDef.STYLE_SHOCKWAVE ->
                        drawShockwave(mb, target, primary, secondary, enhanced, t);
                case UbVfxDef.STYLE_THREAD_BIND ->
                        drawThreadBind(mb, target, primary, secondary, enhanced, t);
                case UbVfxDef.STYLE_AURORA_HEAL ->
                        drawAuroraHeal(mb, target, primary, secondary, enhanced, t);
                case UbVfxDef.STYLE_STAGE_ENCORE ->
                        drawStageEncore(mb, target, primary, secondary, enhanced, t);
                default ->
                        drawSlashArc(mb, target, dirX, dirZ, rightX, rightZ, hits, primary, secondary, enhanced, t);
            }

            // 6★ Delayed Royal Gold Cross-Star Finisher (distinct 3D 4-point star flare, no generic ring!)
            if (enhanced && idx < 3 && t > 0.42F) {
                float lt = (t - 0.42F) / 0.58F;
                float a = envelope(lt, 0.14F, 0.45F) * 0.90F;
                double sy = isSupportStyle(style) ? target.y() + 2.4 : target.chestY() + 0.35;
                drawCrossStar3D(mb, target.x(), sy, target.z(),
                        1.4F + easeOut(lt) * 1.4F, lt * 0.9F, ROYAL_GOLD, ROYAL_IVORY, a);
            }
        }
    }

    private static boolean isSupportStyle(String style) {
        return UbVfxDef.STYLE_AURORA_HEAL.equals(style) || UbVfxDef.STYLE_STAGE_ENCORE.equals(style);
    }

    // ================================================================== 1. SLASH ARC (3D Sword Crescents)

    private static void drawSlashArc(MeshBuilder mb, UbVfxPayload.Target target,
            double dirX, double dirZ, double rightX, double rightZ,
            int hits, int primary, int secondary, boolean enhanced, float t) {
        int slashCount = Math.min(4, Math.max(hits > 1 ? hits : (enhanced ? 3 : 2), 2));
        double[] tilts = {0.42, -0.46, 0.10, -0.78};
        double[] yOffsets = {0.15, -0.10, 0.35, 0.0};
        double baseR = enhanced ? 2.85 : 2.35;

        for (int s = 0; s < slashCount; s++) {
            float startT = s * 0.14F;
            float dur = 0.52F;
            if (t < startT || t > startT + dur) {
                continue;
            }
            float lt = (t - startT) / dur;
            float alpha = envelope(lt, 0.12F, 0.42F);
            boolean rev = (s % 2 == 1);
            double tilt = tilts[s % tilts.length];
            double cy = target.chestY() + yOffsets[s % yOffsets.length];
            double r = baseR + (s == slashCount - 1 && enhanced ? 0.55 : s * 0.16);
            double width = (enhanced ? 0.95 : 0.78) * (1.0 - lt * 0.38);

            // Sweeping arc angle animated smoothly from -100° to +100°
            double head = -1.65 + easeOut(Math.min(1.0F, lt * 1.9F)) * 3.30;
            double tail = head - (1.85 + 0.55 * (1.0 - lt));
            if (tail < -1.75) {
                tail = -1.75;
            }
            int col = (s == slashCount - 1 && enhanced) ? ROYAL_GOLD
                    : (s % 2 == 0 ? primary : blend(primary, secondary, 0.45F));
            drawSweepingCrescent(mb, target.x(), cy, target.z(),
                    dirX, dirZ, rightX, rightZ, r, width, tilt,
                    rev ? -head : tail, rev ? -tail : head, col, secondary, alpha);
        }

        // Sharp anime X-shaped slash flash at impact intersection (ZERO rings!)
        if (t > 0.06F && t < 0.72F) {
            float lt = (t - 0.06F) / 0.66F;
            float a = envelope(lt, 0.10F, 0.40F);
            drawCrossStar3D(mb, target.x(), target.chestY(), target.z(),
                    (enhanced ? 2.6F : 2.1F) * (0.45F + easeOut(lt) * 0.75F),
                    0.42F, primary, secondary, a);
        }
    }

    // ================================================================== 2. FLAME WING (3D Layered Phoenix Wings)

    private static void drawFlameWing(MeshBuilder mb, UbVfxPayload.Target target,
            double dirX, double dirZ, double rightX, double rightZ,
            int primary, int secondary, boolean enhanced, float t) {
        float open = easeOut(Math.min(1.0F, t * 2.4F));
        float alpha = envelope(t, 0.10F, 0.52F);
        double cy = target.chestY() + 0.25;
        int layers = enhanced ? 6 : 5;
        double maxSpan = (enhanced ? 4.1 : 3.35) * (0.35 + 0.65 * open);

        for (int side : new int[]{-1, 1}) {
            for (int f = 0; f < layers; f++) {
                double u = (double) f / (layers - 1);
                double span = maxSpan * (0.52 + 0.48 * u);
                double rise = (0.30 + u * 2.25) * (0.55 + 0.45 * open);
                double sweepBack = -0.35 - u * 0.95;
                double bladeW = (0.52 - u * 0.14) * (enhanced ? 1.15 : 1.0);
                int col = u > 0.55 ? blend(primary, secondary, (float) ((u - 0.55) * 1.8)) : primary;

                drawWingFeatherBlade(mb, target.x(), cy - 0.2 + u * 0.35, target.z(),
                        dirX, dirZ, rightX, rightZ, side, span, rise, sweepBack, bladeW,
                        col, secondary, alpha * (float) (0.95 - u * 0.15));
            }
        }

        // Central rising solar flare spire (no circular ring!)
        float spireA = envelope(t, 0.08F, 0.45F);
        drawTaperedSpire(mb, target.x(), target.y() + 0.15, target.z(),
                0.75 * (1.0 - t * 0.35), (enhanced ? 4.8 : 3.8) * (0.4 + 0.6 * open),
                primary, secondary, spireA * 0.85F);
    }

    // ================================================================== 3. MAGIC SIGIL (Flat Hexagram + Sky Pillar)

    private static void drawMagicSigil(MeshBuilder mb, UbVfxPayload.Target target,
            int primary, int secondary, boolean enhanced, float t) {
        double groundY = target.y() + 0.08;
        float sigilScale = easeOut(Math.min(1.0F, t * 3.8F));
        float sigilAlpha = envelope(t, 0.08F, 0.62F);
        double outerR = (enhanced ? 3.2 : 2.65) * (0.35 + 0.65 * sigilScale);

        // True horizontal XZ-plane rotating 6-pointed Magic Circle
        drawGeometricSeal(mb, target.x(), groundY, target.z(),
                outerR, t * 2.1F, 6, primary, secondary, sigilAlpha * 0.92F);

        // Descending sky-to-ground pillar (beats 0.16..0.92)
        if (t > 0.14F) {
            float pt = (t - 0.14F) / 0.86F;
            float pAlpha = envelope(pt, 0.10F, 0.48F);
            double pillarR = (enhanced ? 0.95 : 0.72) * (1.15 - pt * 0.45);
            double topY = groundY + 11.5;
            double botY = groundY + Math.max(0.0, (1.0 - pt * 5.0)) * 9.0;
            drawBeamCylinder(mb, target.x(), topY, target.z(),
                    target.x(), botY, target.z(), pillarR, primary, secondary, pAlpha * 0.90F);

            // Twin glowing helical ribbons wrapping the pillar
            for (int arm = 0; arm < 2; arm++) {
                drawHelixRibbon(mb, target.x(), groundY + 0.1, target.z(),
                        9.5, outerR * 0.48, outerR * 0.32, 2.2,
                        arm * Math.PI + pt * 5.5, 0.34, Math.min(1.0F, pt * 2.0F),
                        arm == 0 ? primary : secondary, secondary, pAlpha * 0.82F);
            }
        }
    }

    // ================================================================== 4. STAR BEAM (Horizontal Laser Cannon)

    private static void drawStarBeam(MeshBuilder mb, double cx, double cy, double cz,
            UbVfxPayload.Target target, double dirX, double dirZ, double rightX, double rightZ,
            int primary, int secondary, boolean enhanced, float t) {
        double sx = cx + dirX * 1.15;
        double sy = cy + 1.35;
        double sz = cz + dirZ * 1.15;
        double ex = target.x();
        double ey = target.chestY();
        double ez = target.z();

        // Extend beam slightly past target for dramatic piercing look
        double bx = ex - sx;
        double by = ey - sy;
        double bz = ez - sz;
        double dist = Math.max(1.2, Math.sqrt(bx * bx + by * by + bz * bz));
        double ux = bx / dist, uy = by / dist, uz = bz / dist;
        double beamProgress = easeOut(Math.min(1.0F, t * 4.5F));
        double reach = (dist + 1.6) * beamProgress;
        double tipX = sx + ux * reach;
        double tipY = sy + uy * reach;
        double tipZ = sz + uz * reach;

        float beamAlpha = envelope(t, 0.08F, 0.55F);
        double beamR = (enhanced ? 0.52 : 0.38) * (1.15 - t * 0.45);

        // Vertical muzzle star reticle in front of caster
        drawCrossStar3D(mb, sx, sy, sz, 1.15F * (1.0F - t * 0.4F), t * 3.0F,
                primary, secondary, beamAlpha * 0.85F);

        // Continuous piercing 3D laser beam
        drawBeamCylinder(mb, sx, sy, sz, tipX, tipY, tipZ, beamR, primary, secondary, beamAlpha * 0.94F);

        // Helical energy ribbon spiralling along the beam axis
        drawBeamHelix(mb, sx, sy, sz, tipX, tipY, tipZ, rightX, rightZ,
                beamR * 1.85, 2.5, t * 8.0, 0.18, primary, secondary, beamAlpha * 0.80F);

        // Impact 8-ray starburst spikes at target
        if (t > 0.12F) {
            float it = (t - 0.12F) / 0.88F;
            float ia = envelope(it, 0.10F, 0.45F);
            drawCrossStar3D(mb, ex, ey, ez, (enhanced ? 2.8F : 2.2F) * (0.4F + easeOut(it) * 0.8F),
                    it * 1.8F, primary, secondary, ia);
        }
    }

    // ================================================================== 5a. SKY BARRAGE (Raining 3D Light Lances)

    private static void drawSkyBarrage(MeshBuilder mb, UbVfxPayload.Target target,
            double dirX, double dirZ, int primary, int secondary, boolean enhanced, float t) {
        int lances = enhanced ? 14 : 10;
        double spread = enhanced ? 2.75 : 2.20;
        for (int i = 0; i < lances; i++) {
            float startT = (i / (float) lances) * 0.42F;
            float flyDur = 0.24F;
            float stickDur = 0.34F;
            if (t < startT || t > startT + flyDur + stickDur) {
                continue;
            }
            double ang = i * 2.399963;
            double rad = 0.35 + ((i % 5) / 4.0) * spread;
            double lx = target.x() + Math.cos(ang) * rad;
            double ly = target.y() + 0.10;
            double lz = target.z() + Math.sin(ang) * rad;

            // Slanted incoming trajectory
            double vx = dirX * 2.4 + Math.cos(ang) * 0.4;
            double vy = -8.2;
            double vz = dirZ * 2.4 + Math.sin(ang) * 0.4;
            double vLen = Math.sqrt(vx * vx + vy * vy + vz * vz);
            double dx = vx / vLen, dy = vy / vLen, dz = vz / vLen;

            int col = (i % 2 == 0) ? primary : secondary;
            if (t < startT + flyDur) {
                float ft = (t - startT) / flyDur;
                double distLeft = (1.0 - ft) * 8.5;
                double headX = lx - dx * distLeft;
                double headY = ly - dy * distLeft;
                double headZ = lz - dz * distLeft;
                drawLightLance(mb, headX, headY, headZ, dx, dy, dz,
                        3.4, 0.16, col, secondary, Math.min(1.0F, ft * 3.0F) * 0.92F);
            } else {
                // Planted lance glowing & fading with sharp angled impact spire (no flat circle!)
                float st = (t - startT - flyDur) / stickDur;
                float a = (1.0F - st) * 0.88F;
                drawLightLance(mb, lx, ly, lz, dx, dy, dz,
                        2.6 * (1.0 - st * 0.3), 0.14 * (1.0 - st * 0.4), col, secondary, a);
                drawCrossStar3D(mb, lx, ly + 0.25, lz, 0.85F * (0.5F + st * 0.8F),
                        (float) ang, col, secondary, a * 0.85F);
            }
        }
    }

    // ================================================================== 5b. FROST HELIX (Ice Ribbons + Prisms + Moon)

    private static void drawFrostHelix(MeshBuilder mb, UbVfxPayload.Target target,
            double dirX, double dirZ, double rightX, double rightZ,
            int primary, int secondary, boolean enhanced, float t) {
        double groundY = target.y() + 0.10;
        float progress = easeOut(Math.min(1.0F, t * 2.2F));
        float alpha = envelope(t, 0.10F, 0.55F);
        double height = enhanced ? 5.8 : 4.6;
        double rBase = enhanced ? 2.15 : 1.75;

        // Twin wide flowing ice-blue & moonlight-white 3D helical ribbons
        for (int arm = 0; arm < 2; arm++) {
            drawHelixRibbon(mb, target.x(), groundY, target.z(),
                    height, rBase, rBase * 0.55, 2.0,
                    arm * Math.PI + t * 4.5, 0.46, progress,
                    arm == 0 ? primary : secondary, WHITE, alpha * 0.90F);
        }

        // 6 floating 3D faceted ice crystal prisms orbiting upward
        int crystals = enhanced ? 8 : 6;
        for (int i = 0; i < crystals; i++) {
            double ang = (2.0 * Math.PI * i) / crystals + t * 2.4;
            double r = rBase * 0.88;
            double cy = groundY + 0.8 + ((i % 3) * 0.9 + t * 1.4);
            drawIceCrystal3D(mb, target.x() + Math.cos(ang) * r, cy, target.z() + Math.sin(ang) * r,
                    0.26, 0.95, ang, (i % 2 == 0) ? primary : secondary, alpha * 0.92F);
        }

        // Giant luminous moonlight crescent arc at the apex!
        if (t > 0.25F) {
            float mt = (t - 0.25F) / 0.75F;
            float ma = envelope(mt, 0.14F, 0.48F);
            drawSweepingCrescent(mb, target.x(), groundY + height * 0.72, target.z(),
                    dirX, dirZ, rightX, rightZ, enhanced ? 2.45 : 1.95, 0.68, 0.35,
                    -1.45, 1.45, secondary, WHITE, ma * 0.94F);
        }
    }

    // ================================================================== 5c. CYCLONE (3D Funnel Tornado Ribbons)

    private static void drawCyclone(MeshBuilder mb, UbVfxPayload.Target target,
            int primary, int secondary, boolean enhanced, float t) {
        double groundY = target.y() + 0.10;
        float progress = easeOut(Math.min(1.0F, t * 2.6F));
        float alpha = envelope(t, 0.08F, 0.56F);
        double height = enhanced ? 6.4 : 5.2;

        // 3 funnel-shaped 3D wind ribbons expanding wider toward the sky!
        int arms = 3;
        for (int arm = 0; arm < arms; arm++) {
            double phase = (2.0 * Math.PI * arm) / arms + t * 7.2;
            drawHelixRibbon(mb, target.x(), groundY, target.z(),
                    height, 0.65, enhanced ? 3.2 : 2.55, 2.6,
                    phase, 0.52, progress,
                    arm % 2 == 0 ? primary : secondary, WHITE, alpha * 0.86F);
        }
        // Central translucent wind core spire
        drawTaperedSpire(mb, target.x(), groundY, target.z(),
                0.55, height * 0.85 * progress, primary, secondary, alpha * 0.45F);
    }

    // ================================================================== 6a. BOMB BURST (3D Starburst Explosion Spikes)

    private static void drawBombBurst(MeshBuilder mb, UbVfxPayload.Target target,
            int primary, int secondary, boolean enhanced, float t) {
        double cy = target.chestY();
        if (t < 0.16F) {
            // Brief bright implosion core flash
            float pt = t / 0.16F;
            drawCrossStar3D(mb, target.x(), cy, target.z(), 1.4F * (1.2F - pt * 0.6F),
                    pt * 4.0F, secondary, WHITE, 0.95F);
            return;
        }
        float bt = (t - 0.16F) / 0.84F;
        float alpha = envelope(bt, 0.08F, 0.42F);
        float expand = easeOut(bt);

        // 14 sharp 3D radial explosion spikes shooting out in a full sphere!
        int spikes = enhanced ? 16 : 12;
        double maxLen = (enhanced ? 4.2 : 3.4) * (0.25 + 0.75 * expand);
        for (int i = 0; i < spikes; i++) {
            double phi = Math.acos(1.0 - 2.0 * ((i + 0.5) / spikes));
            double theta = i * 2.399963 + 0.3;
            double dx = Math.sin(phi) * Math.cos(theta);
            double dy = Math.cos(phi) * 0.85;
            double dz = Math.sin(phi) * Math.sin(theta);
            double dLen = Math.sqrt(dx * dx + dy * dy + dz * dz);
            dx /= dLen;
            dy /= dLen;
            dz /= dLen;
            double spikeLen = maxLen * (0.65 + (i % 3) * 0.20);
            int col = (i % 2 == 0) ? primary : secondary;
            drawLightLance(mb,
                    target.x() + dx * spikeLen, cy + dy * spikeLen, target.z() + dz * spikeLen,
                    dx, dy, dz, spikeLen * 0.92, 0.26 * (1.0 - bt * 0.55), col, secondary, alpha * 0.90F);
        }

        // 3 tilted intersecting energy blast arcs (NOT flat circles!)
        double arcR = (enhanced ? 2.8 : 2.2) * (0.35 + 0.65 * expand);
        drawTiltedEnergyRing(mb, target.x(), cy, target.z(), arcR, 0.28 * (1.0 - bt * 0.5),
                0.65, 0.35, primary, secondary, alpha * 0.78F);
        drawTiltedEnergyRing(mb, target.x(), cy, target.z(), arcR * 0.88, 0.24 * (1.0 - bt * 0.5),
                -0.75, 0.50, secondary, WHITE, alpha * 0.75F);
    }

    // ================================================================== 6b. SHOCKWAVE (Seismic Slam + Ground Cracks)

    private static void drawShockwave(MeshBuilder mb, UbVfxPayload.Target target,
            int primary, int secondary, boolean enhanced, float t) {
        double groundY = target.y() + 0.08;
        // Vertical hammer slam pulse
        if (t < 0.42F) {
            float st = t / 0.42F;
            float sa = envelope(st, 0.08F, 0.35F);
            drawBeamCylinder(mb, target.x(), groundY + 6.5, target.z(),
                    target.x(), groundY, target.z(), 0.85 * (1.0 - st * 0.4),
                    primary, secondary, sa * 0.85F);
        }
        // 8 radial glowing ground fracture lines shooting out along the floor!
        float crackA = envelope(t, 0.08F, 0.58F);
        double crackLen = (enhanced ? 5.2 : 4.2) * easeOut(Math.min(1.0F, t * 2.5F));
        for (int i = 0; i < 8; i++) {
            double ang = (Math.PI * i) / 4.0 + 0.2;
            drawGroundRay(mb, target.x(), groundY + 0.02, target.z(),
                    Math.cos(ang), Math.sin(ang), crackLen, 0.32 * (1.0 - t * 0.4),
                    i % 2 == 0 ? primary : secondary, WHITE, crackA * 0.90F);
        }
        // Signature triple horizontal seismic shockwave rings expanding cleanly across the floor
        int waves = enhanced ? 3 : 2;
        for (int w = 0; w < waves; w++) {
            float wt = (t - w * 0.14F) / 0.62F;
            if (wt < 0.0F || wt > 1.0F) {
                continue;
            }
            float wa = envelope(wt, 0.08F, 0.40F);
            double r = 0.6 + easeOut(wt) * ((enhanced ? 5.2 : 4.2) + w * 0.45);
            drawFlatRing(mb, target.x(), groundY + 0.04 + w * 0.05, target.z(),
                    Math.max(0.1, r - 0.52), r, 32,
                    w % 2 == 0 ? primary : secondary, WHITE, wa * 0.88F);
        }
    }

    // ================================================================== 7. THREAD BIND (3D Criss-Cross Light Cage)

    private static void drawThreadBind(MeshBuilder mb, UbVfxPayload.Target target,
            int primary, int secondary, boolean enhanced, float t) {
        double cy = target.chestY();
        int threads = enhanced ? 14 : 10;
        float tighten = easeOut(Math.min(1.0F, t * 2.0F));
        float alpha = envelope(t, 0.08F, 0.58F);
        double outerR = 3.2 - tighten * 1.15;

        // Sharp criss-crossing 3D luminous threads weaving an inescapable diamond light cage!
        for (int i = 0; i < threads; i++) {
            double ang1 = (2.0 * Math.PI * i) / threads + t * 0.55;
            double ang2 = ang1 + Math.PI * (0.68 + (i % 3) * 0.16);
            double y1 = cy + ((i % 2 == 0) ? 1.85 : -1.15);
            double y2 = cy + ((i % 2 == 0) ? -1.05 : 1.95);
            double x1 = target.x() + Math.cos(ang1) * outerR;
            double z1 = target.z() + Math.sin(ang1) * outerR;
            double x2 = target.x() + Math.cos(ang2) * outerR;
            double z2 = target.z() + Math.sin(ang2) * outerR;

            drawBeamCylinder(mb, x1, y1, z1, x2, y2, z2, 0.055,
                    (i % 2 == 0) ? primary : secondary, WHITE, alpha * 0.92F);
        }

        // Snap-lock prism crystal flash in center
        if (t > 0.30F) {
            float lt = (t - 0.30F) / 0.70F;
            float la = envelope(lt, 0.10F, 0.45F);
            drawIceCrystal3D(mb, target.x(), cy, target.z(), 0.75 * (1.2 - lt * 0.4),
                    1.65 * (1.2 - lt * 0.4), lt * 2.8, secondary, la * 0.70F);
            drawCrossStar3D(mb, target.x(), cy, target.z(), 2.2F * (0.4F + easeOut(lt) * 0.7F),
                    0.785F, primary, WHITE, la * 0.90F);
        }
    }

    // ================================================================== 8a. AURORA HEAL (Waving Vertical Aurora Curtains)

    private static void drawAuroraHeal(MeshBuilder mb, UbVfxPayload.Target target,
            int primary, int secondary, boolean enhanced, float t) {
        double groundY = target.y() + 0.08;
        float alpha = envelope(t, 0.12F, 0.58F);
        double r = (enhanced ? 2.25 : 1.85) * (0.85 + 0.15 * easeOut(Math.min(1.0F, t * 2.5F)));

        // 8 tall, translucent waving vertical aurora light curtains surrounding the target
        // (keeps first-person center view completely clear while glowing around the perimeter!)
        int panels = enhanced ? 10 : 8;
        for (int i = 0; i < panels; i++) {
            double a0 = (2.0 * Math.PI * i) / panels + t * 0.55;
            double a1 = a0 + (2.0 * Math.PI) / panels * 0.78;
            double waveH = (enhanced ? 3.8 : 3.1) + Math.sin(t * 6.0 + i * 1.4) * 0.65;
            double lift = Math.sin(t * 3.0 + i) * 0.15;
            int col = (i % 2 == 0) ? primary : secondary;
            drawAuroraCurtainPanel(mb, target.x(), groundY + lift, target.z(),
                    r, a0, a1, waveH, col, secondary, alpha * 0.62F);
        }
        // Gentle geometric sanctuary star flat on the floor
        drawGeometricSeal(mb, target.x(), groundY, target.z(), r * 0.95, -t * 0.9F, 6,
                primary, secondary, alpha * 0.65F);
    }

    // ================================================================== 8b. STAGE ENCORE (Converging 3D Spotlight Cones)

    private static void drawStageEncore(MeshBuilder mb, UbVfxPayload.Target target,
            int primary, int secondary, boolean enhanced, float t) {
        double groundY = target.y() + 0.08;
        float alpha = envelope(t, 0.10F, 0.58F);

        // 4 dramatic tilted concert spotlight cones sweeping down from the sky onto the idol stage!
        int lights = enhanced ? 5 : 4;
        for (int i = 0; i < lights; i++) {
            double baseAng = (2.0 * Math.PI * i) / lights + 0.35;
            double sway = Math.sin(t * 4.5 + i * 1.7) * 0.45;
            double topX = target.x() + Math.cos(baseAng + sway) * 3.6;
            double topY = groundY + 7.2;
            double topZ = target.z() + Math.sin(baseAng + sway) * 3.6;

            double botX = target.x() + Math.cos(baseAng) * 0.65;
            double botZ = target.z() + Math.sin(baseAng) * 0.65;
            int col = (i % 2 == 0) ? primary : secondary;
            drawSpotlightCone(mb, topX, topY, topZ, botX, groundY, botZ,
                    0.22, 1.35, col, WHITE, alpha * 0.52F);
        }
        // Overhead idol crown star
        drawCrossStar3D(mb, target.x(), groundY + 3.4, target.z(),
                1.45F, t * 2.2F, secondary, WHITE, alpha * 0.85F);
    }

    // ================================================================== 3D PRIMITIVES

    private static void drawSweepingCrescent(MeshBuilder mb, double cx, double cy, double cz,
            double dirX, double dirZ, double rightX, double rightZ,
            double radius, double maxWidth, double tilt, double startAng, double endAng,
            int primary, int secondary, float alpha) {
        int segs = 22;
        double cosT = Math.cos(tilt);
        double sinT = Math.sin(tilt);
        double span = endAng - startAng;
        if (Math.abs(span) < 0.05) {
            return;
        }
        double[][] outer = new double[segs + 1][3];
        double[][] mid = new double[segs + 1][3];
        double[][] inner = new double[segs + 1][3];

        for (int i = 0; i <= segs; i++) {
            double u = (double) i / segs;
            double a = startAng + span * u;
            // Razor-sharp taper at both tips, bold belly in the middle
            double profile = Math.sin(u * Math.PI);
            double w = maxWidth * Math.pow(profile, 0.72);
            double sinA = Math.sin(a);
            double cosA = Math.cos(a);

            double rx = rightX * sinA + dirX * (cosA - 0.35) * 0.82;
            double rz = rightZ * sinA + dirZ * (cosA - 0.35) * 0.82;
            double ry = sinA * sinT * 0.85;

            double rOut = radius;
            double rMid = radius - w * 0.35;
            double rIn = Math.max(0.15, radius - w);

            outer[i][0] = cx + rx * rOut;
            outer[i][1] = cy + ry * rOut * cosT + (cosA * 0.12);
            outer[i][2] = cz + rz * rOut;

            mid[i][0] = cx + rx * rMid;
            mid[i][1] = cy + ry * rMid * cosT + (cosA * 0.12);
            mid[i][2] = cz + rz * rMid;

            inner[i][0] = cx + rx * rIn;
            inner[i][1] = cy + ry * rIn * cosT + (cosA * 0.12);
            inner[i][2] = cz + rz * rIn;
        }

        int coreCol = mb.additive ? WHITE : blend(secondary, WHITE, 0.65F);
        int trailCol = mb.additive ? primary : primary;
        float coreA = alpha * (mb.additive ? 0.92F : 0.78F);
        float trailA = alpha * (mb.additive ? 0.35F : 0.52F);

        for (int i = 0; i < segs; i++) {
            float tip0 = (float) Math.sin(((double) i / segs) * Math.PI);
            float tip1 = (float) Math.sin(((double) (i + 1) / segs) * Math.PI);
            // Outer razor-bright leading blade (outer -> mid)
            mb.quad(outer[i], outer[i + 1], mid[i + 1], mid[i],
                    coreCol, coreA * tip0, coreCol, coreA * tip1,
                    trailCol, coreA * 0.85F * tip1, trailCol, coreA * 0.85F * tip0);
            // Inner fading wake (mid -> inner)
            mb.quad(mid[i], mid[i + 1], inner[i + 1], inner[i],
                    trailCol, trailA * tip0, trailCol, trailA * tip1,
                    trailCol, 0.0F, trailCol, 0.0F);
        }
    }

    private static void drawWingFeatherBlade(MeshBuilder mb, double cx, double cy, double cz,
            double dirX, double dirZ, double rightX, double rightZ, int side,
            double span, double rise, double sweepBack, double width,
            int primary, int secondary, float alpha) {
        int segs = 10;
        double[][] top = new double[segs + 1][3];
        double[][] bot = new double[segs + 1][3];
        for (int i = 0; i <= segs; i++) {
            double u = (double) i / segs;
            double sx = side * span * u;
            double sy = Math.sin(u * Math.PI * 0.78) * rise + u * 0.25;
            double sf = sweepBack * u * u;
            double halfW = width * Math.sin(Math.pow(u, 0.65) * Math.PI);

            double px = cx + rightX * sx + dirX * sf;
            double py = cy + sy;
            double pz = cz + rightZ * sx + dirZ * sf;

            top[i][0] = px;
            top[i][1] = py + halfW;
            top[i][2] = pz;
            bot[i][0] = px;
            bot[i][1] = py - halfW;
            bot[i][2] = pz;
        }
        int cRoot = mb.additive ? secondary : primary;
        int cTip = mb.additive ? WHITE : secondary;
        float aScale = mb.additive ? 0.68F : 0.62F;
        for (int i = 0; i < segs; i++) {
            float u0 = (float) i / segs;
            float u1 = (float) (i + 1) / segs;
            float f0 = (float) Math.sin(u0 * Math.PI) * alpha * aScale;
            float f1 = (float) Math.sin(u1 * Math.PI) * alpha * aScale;
            int c0 = blend(cRoot, cTip, u0);
            int c1 = blend(cRoot, cTip, u1);
            mb.quad(top[i], top[i + 1], bot[i + 1], bot[i],
                    c0, f0, c1, f1, c1, f1 * 0.45F, c0, f0 * 0.45F);
        }
    }

    /** True horizontal XZ-plane geometric magic circle (outer double rings + N-pointed star polygon). */
    private static void drawGeometricSeal(MeshBuilder mb, double cx, double y, double cz,
            double radius, float rot, int points, int primary, int secondary, float alpha) {
        // Outer & inner concentric crisp ground rings
        drawFlatRing(mb, cx, y, cz, radius * 0.90, radius, 36, primary, secondary, alpha);
        drawFlatRing(mb, cx, y + 0.01, cz, radius * 0.68, radius * 0.74, 32, secondary, WHITE, alpha * 0.85F);

        // Inscribed rotating star polygon (2 overlapping triangles for 6-pt hexagram, 2 squares for 8-pt octagram)
        int step = points == 8 ? 2 : 2;
        double starR = radius * 0.90;
        double lineW = Math.max(0.06, radius * 0.045);
        int col = mb.additive ? WHITE : secondary;
        float lineA = alpha * (mb.additive ? 0.85F : 0.78F);

        for (int i = 0; i < points; i++) {
            double a1 = rot + (2.0 * Math.PI * i) / points;
            double a2 = rot + (2.0 * Math.PI * ((i + step) % points)) / points;
            double x1 = cx + Math.cos(a1) * starR;
            double z1 = cz + Math.sin(a1) * starR;
            double x2 = cx + Math.cos(a2) * starR;
            double z2 = cz + Math.sin(a2) * starR;
            drawFlatLine(mb, x1, y + 0.015, z1, x2, y + 0.015, z2, lineW, col, lineA);
        }
    }

    private static void drawFlatRing(MeshBuilder mb, double cx, double y, double cz,
            double innerR, double outerR, int segs, int primary, int secondary, float alpha) {
        int colIn = mb.additive ? WHITE : secondary;
        int colOut = mb.additive ? primary : primary;
        float aMid = alpha * (mb.additive ? 0.78F : 0.68F);
        double midR = (innerR + outerR) * 0.5;
        for (int i = 0; i < segs; i++) {
            double a0 = (2.0 * Math.PI * i) / segs;
            double a1 = (2.0 * Math.PI * (i + 1)) / segs;
            double c0 = Math.cos(a0), s0 = Math.sin(a0);
            double c1 = Math.cos(a1), s1 = Math.sin(a1);
            double[] pIn0 = {cx + c0 * innerR, y, cz + s0 * innerR};
            double[] pIn1 = {cx + c1 * innerR, y, cz + s1 * innerR};
            double[] pMid0 = {cx + c0 * midR, y, cz + s0 * midR};
            double[] pMid1 = {cx + c1 * midR, y, cz + s1 * midR};
            double[] pOut0 = {cx + c0 * outerR, y, cz + s0 * outerR};
            double[] pOut1 = {cx + c1 * outerR, y, cz + s1 * outerR};
            mb.quad(pIn0, pIn1, pMid1, pMid0, colIn, 0.0F, colIn, 0.0F, colIn, aMid, colIn, aMid);
            mb.quad(pMid0, pMid1, pOut1, pOut0, colIn, aMid, colIn, aMid, colOut, 0.0F, colOut, 0.0F);
        }
    }

    private static void drawFlatLine(MeshBuilder mb, double x1, double y, double z1,
            double x2, double y2, double z2, double halfW, int color, float alpha) {
        double dx = x2 - x1, dz = z2 - z1;
        double len = Math.hypot(dx, dz);
        if (len < 1e-4) {
            return;
        }
        double nx = (-dz / len) * halfW;
        double nz = (dx / len) * halfW;
        mb.quad(
                new double[]{x1 + nx, y, z1 + nz},
                new double[]{x2 + nx, y2, z2 + nz},
                new double[]{x2 - nx, y2, z2 - nz},
                new double[]{x1 - nx, y, z1 - nz},
                color, alpha, color, alpha, color, alpha, color, alpha);
    }

    private static void drawGroundRay(MeshBuilder mb, double cx, double y, double cz,
            double dirX, double dirZ, double length, double baseHalfW, int primary, int secondary, float alpha) {
        double nx = -dirZ * baseHalfW;
        double nz = dirX * baseHalfW;
        int col = mb.additive ? secondary : primary;
        float a = alpha * (mb.additive ? 0.85F : 0.72F);
        double[] tip = {cx + dirX * length, y, cz + dirZ * length};
        double[] left = {cx + nx, y, cz + nz};
        double[] right = {cx - nx, y, cz - nz};
        mb.tri(left, right, tip, col, a, col, a, col, 0.0F);
    }

    private static void drawBeamCylinder(MeshBuilder mb, double sx, double sy, double sz,
            double ex, double ey, double ez, double radius, int primary, int secondary, float alpha) {
        double dx = ex - sx, dy = ey - sy, dz = ez - sz;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4) {
            return;
        }
        double ux = dx / len, uy = dy / len, uz = dz / len;
        // Orthonormal basis perpendicular to beam axis
        double ax = Math.abs(uy) < 0.9 ? 0.0 : 1.0;
        double ay = Math.abs(uy) < 0.9 ? 1.0 : 0.0;
        double px = uy * 0.0 - uz * ay;
        double py = uz * ax - ux * 0.0;
        double pz = ux * ay - uy * ax;
        double plen = Math.sqrt(px * px + py * py + pz * pz);
        px /= plen;
        py /= plen;
        pz /= plen;
        double qx = uy * pz - uz * py;
        double qy = uz * px - ux * pz;
        double qz = ux * py - uy * px;

        int sides = 8;
        // In additive pass draw hot white inner core; in translucent pass draw vivid outer shell
        double r = mb.additive ? radius * 0.56 : radius;
        int col = mb.additive ? WHITE : primary;
        float a = alpha * (mb.additive ? 0.92F : 0.56F);
        drawCylinderShell(mb, sx, sy, sz, ex, ey, ez, px, py, pz, qx, qy, qz, r, sides, col, a);
        if (mb.additive) {
            drawCylinderShell(mb, sx, sy, sz, ex, ey, ez, px, py, pz, qx, qy, qz,
                    radius * 1.18, sides, secondary, alpha * 0.34F);
        }
    }

    private static void drawCylinderShell(MeshBuilder mb, double sx, double sy, double sz,
            double ex, double ey, double ez,
            double px, double py, double pz, double qx, double qy, double qz,
            double r, int sides, int color, float alpha) {
        for (int i = 0; i < sides; i++) {
            double a0 = (2.0 * Math.PI * i) / sides;
            double a1 = (2.0 * Math.PI * (i + 1)) / sides;
            double ox0 = (px * Math.cos(a0) + qx * Math.sin(a0)) * r;
            double oy0 = (py * Math.cos(a0) + qy * Math.sin(a0)) * r;
            double oz0 = (pz * Math.cos(a0) + qz * Math.sin(a0)) * r;
            double ox1 = (px * Math.cos(a1) + qx * Math.sin(a1)) * r;
            double oy1 = (py * Math.cos(a1) + qy * Math.sin(a1)) * r;
            double oz1 = (pz * Math.cos(a1) + qz * Math.sin(a1)) * r;

            mb.quad(
                    new double[]{sx + ox0, sy + oy0, sz + oz0},
                    new double[]{sx + ox1, sy + oy1, sz + oz1},
                    new double[]{ex + ox1, ey + oy1, ez + oz1},
                    new double[]{ex + ox0, ey + oy0, ez + oz0},
                    color, alpha, color, alpha, color, alpha * 0.85F, color, alpha * 0.85F);
        }
    }

    private static void drawLightLance(MeshBuilder mb, double headX, double headY, double headZ,
            double dx, double dy, double dz, double length, double radius,
            int primary, int secondary, float alpha) {
        double tailX = headX - dx * length;
        double tailY = headY - dy * length;
        double tailZ = headZ - dz * length;
        double midX = headX - dx * (length * 0.22);
        double midY = headY - dy * (length * 0.22);
        double midZ = headZ - dz * (length * 0.22);

        double ax = Math.abs(dy) < 0.9 ? 0.0 : 1.0;
        double ay = Math.abs(dy) < 0.9 ? 1.0 : 0.0;
        double px = dy * 0.0 - dz * ay;
        double py = dz * ax - dx * 0.0;
        double pz = dx * ay - dy * ax;
        double plen = Math.sqrt(px * px + py * py + pz * pz);
        px /= plen;
        py /= plen;
        pz /= plen;
        double qx = dy * pz - dz * py;
        double qy = dz * px - dx * pz;
        double qz = dx * py - dy * px;

        int sides = 4;
        double r = mb.additive ? radius * 0.65 : radius;
        int colHead = mb.additive ? WHITE : secondary;
        int colTail = mb.additive ? primary : primary;
        float aHead = alpha * (mb.additive ? 0.95F : 0.82F);
        double[] head = {headX, headY, headZ};
        double[] tail = {tailX, tailY, tailZ};

        for (int i = 0; i < sides; i++) {
            double a0 = (2.0 * Math.PI * i) / sides;
            double a1 = (2.0 * Math.PI * (i + 1)) / sides;
            double[] m0 = {
                    midX + (px * Math.cos(a0) + qx * Math.sin(a0)) * r,
                    midY + (py * Math.cos(a0) + qy * Math.sin(a0)) * r,
                    midZ + (pz * Math.cos(a0) + qz * Math.sin(a0)) * r};
            double[] m1 = {
                    midX + (px * Math.cos(a1) + qx * Math.sin(a1)) * r,
                    midY + (py * Math.cos(a1) + qy * Math.sin(a1)) * r,
                    midZ + (pz * Math.cos(a1) + qz * Math.sin(a1)) * r};
            mb.tri(head, m0, m1, colHead, aHead, colHead, aHead, colHead, aHead);
            mb.tri(tail, m1, m0, colTail, 0.0F, colHead, aHead * 0.85F, colHead, aHead * 0.85F);
        }
    }

    private static void drawHelixRibbon(MeshBuilder mb, double cx, double baseY, double cz,
            double height, double rBot, double rTop, double turns, double phase,
            double ribbonWidth, float progress, int primary, int secondary, float alpha) {
        int segs = 28;
        int activeSegs = Math.max(2, Math.round(segs * Math.min(1.0F, progress)));
        double[][] top = new double[activeSegs + 1][3];
        double[][] bot = new double[activeSegs + 1][3];
        for (int i = 0; i <= activeSegs; i++) {
            double u = (double) i / segs;
            double ang = phase + u * turns * Math.PI * 2.0;
            double r = rBot + (rTop - rBot) * u;
            double y = baseY + height * u;
            double px = cx + Math.cos(ang) * r;
            double pz = cz + Math.sin(ang) * r;
            double halfH = ribbonWidth * 0.5 * Math.sin(Math.min(1.0, (double) i / activeSegs) * Math.PI);
            top[i][0] = px;
            top[i][1] = y + halfH;
            top[i][2] = pz;
            bot[i][0] = px;
            bot[i][1] = y - halfH;
            bot[i][2] = pz;
        }
        int cBot = mb.additive ? primary : primary;
        int cTop = mb.additive ? WHITE : secondary;
        float aScale = mb.additive ? 0.72F : 0.65F;
        for (int i = 0; i < activeSegs; i++) {
            float u0 = (float) i / activeSegs;
            float u1 = (float) (i + 1) / activeSegs;
            float f0 = (float) Math.sin(u0 * Math.PI) * alpha * aScale;
            float f1 = (float) Math.sin(u1 * Math.PI) * alpha * aScale;
            int c0 = blend(cBot, cTop, u0);
            int c1 = blend(cBot, cTop, u1);
            mb.quad(top[i], top[i + 1], bot[i + 1], bot[i],
                    c0, f0, c1, f1, c1, f1 * 0.75F, c0, f0 * 0.75F);
        }
    }

    private static void drawBeamHelix(MeshBuilder mb, double sx, double sy, double sz,
            double ex, double ey, double ez, double rightX, double rightZ,
            double radius, double turns, double phase, double width,
            int primary, int secondary, float alpha) {
        int segs = 24;
        double dx = ex - sx, dy = ey - sy, dz = ez - sz;
        double[][] pA = new double[segs + 1][3];
        double[][] pB = new double[segs + 1][3];
        for (int i = 0; i <= segs; i++) {
            double u = (double) i / segs;
            double ang = phase + u * turns * Math.PI * 2.0;
            double bx = sx + dx * u;
            double by = sy + dy * u;
            double bz = sz + dz * u;
            double ox = rightX * Math.cos(ang) * radius;
            double oy = Math.sin(ang) * radius;
            double oz = rightZ * Math.cos(ang) * radius;
            double halfW = width * 0.5 * Math.sin(u * Math.PI);
            pA[i][0] = bx + ox;
            pA[i][1] = by + oy + halfW;
            pA[i][2] = bz + oz;
            pB[i][0] = bx + ox;
            pB[i][1] = by + oy - halfW;
            pB[i][2] = bz + oz;
        }
        int col = mb.additive ? WHITE : secondary;
        float a = alpha * (mb.additive ? 0.85F : 0.70F);
        for (int i = 0; i < segs; i++) {
            float f0 = (float) Math.sin(((double) i / segs) * Math.PI) * a;
            float f1 = (float) Math.sin(((double) (i + 1) / segs) * Math.PI) * a;
            mb.quad(pA[i], pA[i + 1], pB[i + 1], pB[i], col, f0, col, f1, col, f1, col, f0);
        }
    }

    /** Crisp 3D 4-point anime impact cross-star rendered on two orthogonal vertical planes + horizontal plane. */
    private static void drawCrossStar3D(MeshBuilder mb, double cx, double cy, double cz,
            float radius, float rot, int primary, int secondary, float alpha) {
        int col = mb.additive ? WHITE : blend(primary, secondary, 0.5F);
        float a = alpha * (mb.additive ? 0.92F : 0.72F);
        double w = radius * (mb.additive ? 0.14 : 0.19);
        double c = Math.cos(rot), s = Math.sin(rot);
        // Three crossing elongated diamonds along orthogonal 3D axes
        drawDiamondBlade(mb, cx, cy, cz, c * radius, s * radius, 0, -s * w, c * w, 0, 0, 0, w, col, a);
        drawDiamondBlade(mb, cx, cy, cz, -s * radius, c * radius, 0, c * w, s * w, 0, 0, 0, w, col, a);
        drawDiamondBlade(mb, cx, cy, cz, 0, 0, radius, c * w, s * w, 0, -s * w, c * w, 0, col, a * 0.85F);
    }

    private static void drawDiamondBlade(MeshBuilder mb, double cx, double cy, double cz,
            double ax, double ay, double az,
            double bx, double by, double bz,
            double dx, double dy, double dz,
            int col, float alpha) {
        double[] pPos = {cx + ax, cy + ay, cz + az};
        double[] pNeg = {cx - ax, cy - ay, cz - az};
        double[] bPos = {cx + bx, cy + by, cz + bz};
        double[] bNeg = {cx - bx, cy - by, cz - bz};
        double[] dPos = {cx + dx, cy + dy, cz + dz};
        double[] dNeg = {cx - dx, cy - dy, cz - dz};
        mb.tri(pPos, bPos, bNeg, col, 0.0F, col, alpha, col, alpha);
        mb.tri(pNeg, bNeg, bPos, col, 0.0F, col, alpha, col, alpha);
        mb.tri(pPos, dPos, dNeg, col, 0.0F, col, alpha, col, alpha);
        mb.tri(pNeg, dNeg, dPos, col, 0.0F, col, alpha, col, alpha);
    }

    private static void drawIceCrystal3D(MeshBuilder mb, double cx, double cy, double cz,
            double radius, double halfHeight, double rot, int color, float alpha) {
        int sides = 4;
        int col = mb.additive ? WHITE : color;
        float a = alpha * (mb.additive ? 0.65F : 0.72F);
        double[] top = {cx, cy + halfHeight, cz};
        double[] bot = {cx, cy - halfHeight, cz};
        for (int i = 0; i < sides; i++) {
            double a0 = rot + (2.0 * Math.PI * i) / sides;
            double a1 = rot + (2.0 * Math.PI * (i + 1)) / sides;
            double[] m0 = {cx + Math.cos(a0) * radius, cy, cz + Math.sin(a0) * radius};
            double[] m1 = {cx + Math.cos(a1) * radius, cy, cz + Math.sin(a1) * radius};
            mb.tri(top, m0, m1, col, a * 0.45F, col, a, col, a);
            mb.tri(bot, m1, m0, col, a * 0.35F, col, a, col, a);
        }
    }

    private static void drawTaperedSpire(MeshBuilder mb, double cx, double baseY, double cz,
            double baseR, double height, int primary, int secondary, float alpha) {
        int sides = 6;
        double r = mb.additive ? baseR * 0.65 : baseR;
        int col = mb.additive ? WHITE : primary;
        float a = alpha * (mb.additive ? 0.85F : 0.58F);
        double[] tip = {cx, baseY + height, cz};
        for (int i = 0; i < sides; i++) {
            double a0 = (2.0 * Math.PI * i) / sides;
            double a1 = (2.0 * Math.PI * (i + 1)) / sides;
            double[] b0 = {cx + Math.cos(a0) * r, baseY, cz + Math.sin(a0) * r};
            double[] b1 = {cx + Math.cos(a1) * r, baseY, cz + Math.sin(a1) * r};
            mb.tri(tip, b0, b1, col, 0.0F, col, a, col, a);
        }
    }

    private static void drawTiltedEnergyRing(MeshBuilder mb, double cx, double cy, double cz,
            double radius, double halfWidth, double tiltX, double tiltZ,
            int primary, int secondary, float alpha) {
        int segs = 24;
        double cosX = Math.cos(tiltX), sinX = Math.sin(tiltX);
        double cosZ = Math.cos(tiltZ), sinZ = Math.sin(tiltZ);
        int col = mb.additive ? secondary : primary;
        float a = alpha * (mb.additive ? 0.82F : 0.64F);
        for (int i = 0; i < segs; i++) {
            double a0 = (2.0 * Math.PI * i) / segs;
            double a1 = (2.0 * Math.PI * (i + 1)) / segs;
            double[] in0 = tiltedPt(cx, cy, cz, a0, radius - halfWidth, cosX, sinX, cosZ, sinZ);
            double[] in1 = tiltedPt(cx, cy, cz, a1, radius - halfWidth, cosX, sinX, cosZ, sinZ);
            double[] out0 = tiltedPt(cx, cy, cz, a0, radius + halfWidth, cosX, sinX, cosZ, sinZ);
            double[] out1 = tiltedPt(cx, cy, cz, a1, radius + halfWidth, cosX, sinX, cosZ, sinZ);
            mb.quad(in0, in1, out1, out0, col, 0.0F, col, 0.0F, col, a, col, a);
        }
    }

    private static double[] tiltedPt(double cx, double cy, double cz, double ang, double r,
            double cosX, double sinX, double cosZ, double sinZ) {
        double x0 = Math.cos(ang) * r;
        double z0 = Math.sin(ang) * r;
        // Rotate around X then Z
        double y1 = -z0 * sinX;
        double z1 = z0 * cosX;
        double x2 = x0 * cosZ - y1 * sinZ;
        double y2 = x0 * sinZ + y1 * cosZ;
        return new double[]{cx + x2, cy + y2, cz + z1};
    }

    private static void drawAuroraCurtainPanel(MeshBuilder mb, double cx, double baseY, double cz,
            double radius, double a0, double a1, double height,
            int primary, int secondary, float alpha) {
        int segs = 4;
        int colBot = mb.additive ? secondary : primary;
        int colTop = mb.additive ? WHITE : secondary;
        float aBot = alpha * (mb.additive ? 0.65F : 0.56F);
        for (int i = 0; i < segs; i++) {
            double u0 = (double) i / segs;
            double u1 = (double) (i + 1) / segs;
            double ang0 = a0 + (a1 - a0) * u0;
            double ang1 = a0 + (a1 - a0) * u1;
            float e0 = (float) Math.sin(u0 * Math.PI);
            float e1 = (float) Math.sin(u1 * Math.PI);
            double x0 = cx + Math.cos(ang0) * radius;
            double z0 = cz + Math.sin(ang0) * radius;
            double x1 = cx + Math.cos(ang1) * radius;
            double z1 = cz + Math.sin(ang1) * radius;
            mb.quad(
                    new double[]{x0, baseY, z0},
                    new double[]{x1, baseY, z1},
                    new double[]{x1, baseY + height, z1},
                    new double[]{x0, baseY + height, z0},
                    colBot, aBot * e0, colBot, aBot * e1, colTop, 0.0F, colTop, 0.0F);
        }
    }

    private static void drawSpotlightCone(MeshBuilder mb, double topX, double topY, double topZ,
            double botX, double botY, double botZ, double topR, double botR,
            int primary, int secondary, float alpha) {
        int sides = 10;
        int colTop = mb.additive ? WHITE : secondary;
        int colBot = mb.additive ? primary : primary;
        float aTop = alpha * (mb.additive ? 0.72F : 0.45F);
        float aBot = alpha * (mb.additive ? 0.14F : 0.18F);
        for (int i = 0; i < sides; i++) {
            double a0 = (2.0 * Math.PI * i) / sides;
            double a1 = (2.0 * Math.PI * (i + 1)) / sides;
            double c0 = Math.cos(a0), s0 = Math.sin(a0);
            double c1 = Math.cos(a1), s1 = Math.sin(a1);
            mb.quad(
                    new double[]{topX + c0 * topR, topY, topZ + s0 * topR},
                    new double[]{topX + c1 * topR, topY, topZ + s1 * topR},
                    new double[]{botX + c1 * botR, botY, botZ + s1 * botR},
                    new double[]{botX + c0 * botR, botY, botZ + s0 * botR},
                    colTop, aTop, colTop, aTop, colBot, aBot, colBot, aBot);
        }
    }

    // ================================================================== MATH & BUFFER HELPERS

    static float easeOut(float t) {
        float x = Math.max(0.0F, Math.min(1.0F, t));
        float inv = 1.0F - x;
        return 1.0F - inv * inv * inv;
    }

    static float envelope(float t, float inEnd, float outStart) {
        if (t <= 0.0F || t >= 1.0F) {
            return 0.0F;
        }
        if (t < inEnd) {
            return t / inEnd;
        }
        if (t > outStart) {
            return (1.0F - t) / (1.0F - outStart);
        }
        return 1.0F;
    }

    private static int blend(int c1, int c2, float t) {
        return UbVfxChoreography.blend(c1, c2, t);
    }

    private static final class MeshBuilder {
        final BufferBuilder buf;
        final Matrix4f pose;
        final double camX, camY, camZ;
        final boolean additive;
        private boolean any;

        MeshBuilder(BufferBuilder buf, Matrix4f pose, double camX, double camY, double camZ, boolean additive) {
            this.buf = buf;
            this.pose = pose;
            this.camX = camX;
            this.camY = camY;
            this.camZ = camZ;
            this.additive = additive;
        }

        boolean hasGeometry() {
            return any;
        }

        void tri(double[] p0, double[] p1, double[] p2,
                int c0, float a0, int c1, float a1, int c2, float a2) {
            if (a0 <= 0.005F && a1 <= 0.005F && a2 <= 0.005F) {
                return;
            }
            v(p0, c0, a0);
            v(p1, c1, a1);
            v(p2, c2, a2);
            any = true;
        }

        void quad(double[] p0, double[] p1, double[] p2, double[] p3,
                int c0, float a0, int c1, float a1, int c2, float a2, int c3, float a3) {
            if (a0 <= 0.005F && a1 <= 0.005F && a2 <= 0.005F && a3 <= 0.005F) {
                return;
            }
            v(p0, c0, a0);
            v(p1, c1, a1);
            v(p2, c2, a2);
            v(p0, c0, a0);
            v(p2, c2, a2);
            v(p3, c3, a3);
            any = true;
        }

        private void v(double[] p, int rgb, float alpha) {
            int r = (rgb >> 16) & 0xFF;
            int g = (rgb >> 8) & 0xFF;
            int b = rgb & 0xFF;
            int a = Math.max(0, Math.min(255, Math.round(alpha * 255.0F)));
            buf.addVertex(pose, (float) (p[0] - camX), (float) (p[1] - camY), (float) (p[2] - camZ))
                    .setColor(r, g, b, a);
        }
    }
}

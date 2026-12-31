package com.astrum.pcrd.impl.client;

import com.astrum.pcrd.impl.config.ClientConfig;
import com.astrum.pcrd.impl.network.UbVfxPayload;
import com.astrum.pcrd.impl.ub.UbVfxChoreography;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SpriteSet;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.ApiStatus;

/**
 * Client-side multi-stage UB VFX timeline scheduler combining:
 * <ul>
 *   <li>true 3D world-space anime light geometry rendered at full frame rate via {@link UbVfxMeshRenderer};</li>
 *   <li>choreographed additive {@link UbLightParticle} sparkles, petals, crystals, and embers via
 *       {@link UbVfxChoreography};</li>
 *   <li>the slim 0.8 s right-edge UB skill banner ({@link UbBannerState}) for the local caster.</li>
 * </ul>
 */
@ApiStatus.Internal
@OnlyIn(Dist.CLIENT)
public final class UbVfxEngine {

    private static final int MAX_ACTIVE_CASTS = 16;

    private static final List<ActiveCast> ACTIVE = new ArrayList<>();

    private static final class ActiveCast {
        final UbVfxPayload payload;
        final List<UbVfxChoreography.Cue> cues;
        final int maxTick;
        int elapsedTick;

        ActiveCast(UbVfxPayload payload, List<UbVfxChoreography.Cue> cues) {
            this.payload = payload;
            this.cues = cues;
            int max = UbVfxMeshRenderer.MESH_DURATION_TICKS;
            for (UbVfxChoreography.Cue c : cues) {
                if (c.delayTick() > max) {
                    max = c.delayTick();
                }
            }
            this.maxTick = max;
            this.elapsedTick = 0;
        }
    }

    private UbVfxEngine() {
    }

    /** Advances active VFX timelines and ingests any newly arrived UB cast payloads. */
    public static void tick(Minecraft minecraft) {
        List<UbVfxPayload> incoming = ClientUbVfxQueue.drain();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null) {
            ACTIVE.clear();
            return;
        }

        boolean drawVfx = ClientConfig.EFFECT.enableUbCastEffect.get();
        boolean drawBanner = ClientConfig.EFFECT.enableUbBanner.get();

        for (UbVfxPayload payload : incoming) {
            if (drawBanner && payload.casterId().equals(minecraft.player.getUUID())) {
                UbBannerState.show(payload, System.nanoTime());
            }
            if (drawVfx) {
                List<UbVfxChoreography.Cue> cues = UbVfxChoreography.build(payload);
                while (ACTIVE.size() >= MAX_ACTIVE_CASTS) {
                    ACTIVE.remove(0);
                }
                ACTIVE.add(new ActiveCast(payload, cues));
            }
        }

        if (ACTIVE.isEmpty()) {
            return;
        }
        if (!drawVfx) {
            ACTIVE.clear();
            return;
        }
        SpriteSet lightSprites = UbParticleProviders.lightSprites();

        Iterator<ActiveCast> it = ACTIVE.iterator();
        while (it.hasNext()) {
            ActiveCast cast = it.next();
            int beat = cast.elapsedTick;
            if (lightSprites != null) {
                for (UbVfxChoreography.Cue cue : cast.cues) {
                    if (cue.delayTick() == beat) {
                        minecraft.particleEngine.add(new UbLightParticle(level, lightSprites, cue));
                    }
                }
            }
            cast.elapsedTick++;
            if (cast.elapsedTick > cast.maxTick) {
                it.remove();
            }
        }
    }

    /** Renders all active 3D UB light meshes after the particle pass. */
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        if (ACTIVE.isEmpty() || !ClientConfig.EFFECT.enableUbCastEffect.get()) {
            return;
        }
        List<UbVfxMeshRenderer.ActiveMesh> meshes = new ArrayList<>(ACTIVE.size());
        for (ActiveCast cast : ACTIVE) {
            if (cast.elapsedTick <= UbVfxMeshRenderer.MESH_DURATION_TICKS) {
                meshes.add(new UbVfxMeshRenderer.ActiveMesh(cast.payload, cast.elapsedTick));
            }
        }
        if (!meshes.isEmpty()) {
            float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            UbVfxMeshRenderer.renderAll(meshes, event.getPoseStack().last().pose(),
                    event.getCamera().getPosition(), partialTick);
        }
    }

    /** Clears all active VFX timelines on logout / world switch. */
    public static void clear() {
        ACTIVE.clear();
    }
}

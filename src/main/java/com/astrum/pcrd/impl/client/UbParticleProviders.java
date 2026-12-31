package com.astrum.pcrd.impl.client;

import com.astrum.pcrd.Astrum;
import com.astrum.pcrd.impl.config.ClientConfig;
import com.astrum.pcrd.impl.ub.UbParticles;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.particle.SpriteSet;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Binds the registered UB particle types to their sprites and particle implementations.
 */
@ApiStatus.Internal
@OnlyIn(Dist.CLIENT)
public final class UbParticleProviders {

    /** Captured {@code ub_light} sprite set used by {@link UbVfxEngine} to emit choreographed light cues. */
    private static volatile SpriteSet lightSprites;

    private UbParticleProviders() {
    }

    /**
     * Adds the provider-registration listener to the mod bus. Called from {@code ClientEvents}'s
     * {@code Dist.CLIENT} wiring, so no client class is ever loaded on a dedicated server.
     *
     * @param modBus the mod-specific event bus
     */
    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterParticleProvidersEvent.class,
                UbParticleProviders::onRegisterParticleProviders);
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, UbParticleProviders::onRenderStage);
    }

    /** Restores vanilla's blend function and renders 3D UB light meshes after the particle pass. */
    private static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            RenderSystem.defaultBlendFunc();
            UbVfxEngine.render(event);
        }
    }

    /** {@return the stitched {@code ub_light} sprite set, or {@code null} before client startup finishes} */
    static @Nullable SpriteSet lightSprites() {
        return lightSprites;
    }

    static void onRegisterParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(UbParticles.SPARK.get(), sprites ->
                (type, level, x, y, z, vx, vy, vz) -> enabled()
                        ? new UbSparkParticle(level, x, y, z, vx, vy, vz, sprites)
                        : null);
        event.registerSpriteSet(UbParticles.MOTE.get(), sprites ->
                (type, level, x, y, z, vx, vy, vz) -> enabled()
                        ? new UbMoteParticle(level, x, y, z, vx, vy, vz, sprites)
                        : null);
        event.registerSpriteSet(UbParticles.LIGHT.get(), sprites -> {
            lightSprites = sprites;
            return (type, level, x, y, z, vx, vy, vz) -> enabled()
                    ? new UbLightParticle(level, x, y, z, vx, vy, vz, sprites)
                    : null;
        });
        Astrum.LOGGER.info("astrum: particle providers registered for {}, {} and {}",
                UbParticles.SPARK_ID, UbParticles.MOTE_ID, UbParticles.LIGHT_ID);
    }

    /** {@return whether the client may draw the UB burst right now — a lazy client-config read} */
    private static boolean enabled() {
        return ClientConfig.EFFECT.enableUbCastEffect.get();
    }
}
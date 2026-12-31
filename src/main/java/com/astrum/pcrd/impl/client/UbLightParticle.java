package com.astrum.pcrd.impl.client;

import com.astrum.pcrd.impl.ub.UbVfxChoreography;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.ApiStatus;

/**
 * Clean, full-bright, RGB-tinted Japanese anime light particle backed by {@code ub_light.png}.
 *
 * <p>Uses pure-white anti-aliased sprite cells (orb, 4-point star, streak, crescent, ring, diamond,
 * petal, starburst flare) rendered at {@link LightTexture#FULL_BRIGHT} so every character's light
 * palette stays crisp, luminous, and uncluttered day or night.
 */
@ApiStatus.Internal
@OnlyIn(Dist.CLIENT)
final class UbLightParticle extends TextureSheetParticle {

    /** Number of 64x64 cells in {@code assets/astrum/textures/particle/ub_light.png}. */
    static final int TILES = 8;

    /**
     * Additive "glow" sheet: {@code SRC_ALPHA, ONE} so overlapping light cells bloom brighter instead of
     * averaging into a grey film, and no depth writes so the glow never punches holes in other translucency.
     * NeoForge sorts non-vanilla sheets after the vanilla ones, and {@link UbParticleProviders} restores the
     * default blend function right after the particle pass.
     */
    private static final ResourceLocation PARTICLES_ATLAS =
            ResourceLocation.withDefaultNamespace("textures/atlas/particles.png");

    static final ParticleRenderType GLOW_SHEET = new ParticleRenderType() {
        @Override
        public BufferBuilder begin(Tesselator tesselator, TextureManager textureManager) {
            RenderSystem.depthMask(false);
            RenderSystem.setShaderTexture(0, PARTICLES_ATLAS);
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            return tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        }

        @Override
        public String toString() {
            return "astrum:ub_light_glow";
        }
    };

    private final int tile;
    private final float sizeStart;
    private final float sizeEnd;
    private final float rollSpeed;
    private final float alphaPeak;
    private final float drag;

    /** Default constructor for standard provider registration (white orb fallback). */
    UbLightParticle(ClientLevel level, double x, double y, double z,
            double vx, double vy, double vz, SpriteSet sprites) {
        this(level, sprites, new UbVfxChoreography.Cue(
                0, UbVfxChoreography.CELL_ORB, x, y, z, vx, vy, vz,
                0xFFFFFF, 0.22F, 0.05F, 10, 0.0F, 0.0F, 0.85F, 0.94F));
    }

    /** Choreographed constructor driven directly by {@link UbVfxEngine}. */
    UbLightParticle(ClientLevel level, SpriteSet sprites, UbVfxChoreography.Cue cue) {
        super(level, cue.x(), cue.y(), cue.z());
        this.pickSprite(sprites);
        this.tile = Math.floorMod(cue.cell(), TILES);
        this.sizeStart = Math.max(0.02F, cue.sizeStart());
        this.sizeEnd = Math.max(0.01F, cue.sizeEnd());
        this.rollSpeed = cue.rollSpeed();
        this.alphaPeak = Math.max(0.05F, Math.min(1.0F, cue.alphaPeak()));
        this.drag = Math.max(0.75F, Math.min(1.0F, cue.drag()));

        this.lifetime = Math.max(3, cue.lifetime());
        this.quadSize = this.sizeStart;
        this.gravity = 0.0F;
        this.friction = 1.0F;
        this.hasPhysics = false;
        this.roll = cue.roll();
        this.oRoll = cue.roll();
        this.xd = cue.vx();
        this.yd = cue.vy();
        this.zd = cue.vz();

        int rgb = cue.colorRgb();
        this.rCol = ((rgb >> 16) & 0xFF) / 255.0F;
        this.gCol = ((rgb >> 8) & 0xFF) / 255.0F;
        this.bCol = (rgb & 0xFF) / 255.0F;
        this.setAlpha(this.alphaPeak * 0.35F);
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        this.oRoll = this.roll;
        if (this.age++ >= this.lifetime) {
            this.remove();
            return;
        }
        this.move(this.xd, this.yd, this.zd);
        this.xd *= this.drag;
        this.yd *= this.drag;
        this.zd *= this.drag;
        this.roll += this.rollSpeed;

        float life = (float) this.age / (float) Math.max(1, this.lifetime);
        this.quadSize = this.sizeStart + (this.sizeEnd - this.sizeStart) * life;

        // Crisp 15% snap-in, steady radiant hold, silky 45% fade-out
        float env = life < 0.15F
                ? (life / 0.15F)
                : (life > 0.55F ? (1.0F - life) / 0.45F : 1.0F);
        this.setAlpha(Math.max(0.0F, Math.min(1.0F, env * this.alphaPeak)));
    }

    @Override
    protected int getLightColor(float partialTick) {
        return LightTexture.FULL_BRIGHT;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return GLOW_SHEET;
    }

    /** Large light quads must not be frustum-culled by the tiny default 0.2-block box. */
    @Override
    public AABB getRenderBoundingBox(float partialTicks) {
        double r = Math.max(this.sizeStart, this.sizeEnd) + 0.25;
        return new AABB(this.x - r, this.y - r, this.z - r, this.x + r, this.y + r, this.z + r);
    }

    private float tileSpanU() {
        return (this.sprite.getU1() - this.sprite.getU0()) / TILES;
    }

    @Override
    protected float getU0() {
        return this.sprite.getU0() + tileSpanU() * this.tile;
    }

    @Override
    protected float getU1() {
        return this.sprite.getU0() + tileSpanU() * (this.tile + 1);
    }

    @Override
    protected float getV0() {
        return this.sprite.getV0();
    }

    @Override
    protected float getV1() {
        return this.sprite.getV1();
    }
}

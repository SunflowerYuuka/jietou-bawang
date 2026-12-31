package com.astrum.pcrd.impl.client;

import com.astrum.pcrd.api.v1.AstrumApi;
import com.astrum.pcrd.api.v1.CharacterDef;
import com.astrum.pcrd.impl.InternalIds;
import com.astrum.pcrd.impl.config.ClientConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Optional;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.ApiStatus;

/**
 * Slim 0.8s right-edge translucent UB skill banner (Module D2).
 *
 * <p>Slides in smoothly along the right screen edge (~34% screen height), keeping the crosshair, hotbar,
 * and top-right status icons completely clear. Shows the character's tier avatar, a luminous theme-tinted
 * accent trim (royal gold double-trim for 6★ enhanced UBs), and the skill title.
 */
@ApiStatus.Internal
@OnlyIn(Dist.CLIENT)
public final class UbBannerOverlay {

    public static final ResourceLocation LAYER_ID = InternalIds.id("ub_banner");

    private static final int BANNER_HEIGHT = 34;
    private static final int MIN_WIDTH = 152;
    private static final int RIGHT_MARGIN = 8;
    private static final int PORTRAIT_SIZE = 26;
    private static final int GOLD_ACCENT = 0xFFE066;

    private UbBannerOverlay() {
    }

    public static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.options.hideGui) {
            return;
        }
        if (!ClientConfig.EFFECT.enableUbBanner.get()) {
            return;
        }
        Optional<UbBannerState.Frame> maybe = UbBannerState.sample(System.nanoTime());
        if (maybe.isEmpty()) {
            return;
        }
        UbBannerState.Frame frame = maybe.get();
        float alpha = frame.alpha();
        if (alpha <= 0.02F) {
            return;
        }

        Font font = minecraft.font;
        String title = "「" + frame.ubName() + "」";
        String subLabel = frame.enhanced() ? "★ 6★ UNION BURST" : "UNION BURST";

        int textW = Math.max(font.width(title), font.width(subLabel));
        int width = Math.max(MIN_WIDTH, 10 + PORTRAIT_SIZE + 10 + textW + 14);
        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();

        int slidePx = Math.round(frame.slideFactor() * (width + 18));
        int x = screenW - width - RIGHT_MARGIN + slidePx;
        int y = Math.max(36, Math.round(screenH * 0.34F));

        int accent = frame.enhanced() ? GOLD_ACCENT : frame.primaryColor();
        int secondary = frame.secondaryColor();

        // Clean translucent glass backing (dark indigo-navy so light text & theme trim glow cleanly)
        int bgTop = withAlpha(0x162238, alpha * 0.78F);
        int bgBot = withAlpha(0x0D1424, alpha * 0.72F);
        graphics.fillGradient(x, y, x + width, y + BANNER_HEIGHT, bgTop, bgBot);

        // Subtle luminous theme wash on the left half
        int wash = withAlpha(accent, alpha * (frame.enhanced() ? 0.24F : 0.18F));
        graphics.fill(x + 3, y + 1, x + 46, y + BANNER_HEIGHT - 1, wash);

        // Crisp 3px left glowing accent stripe
        graphics.fill(x, y, x + 3, y + BANNER_HEIGHT, withAlpha(accent, alpha * 0.96F));

        // Razor-thin luminous top & bottom hairlines
        int hairline = withAlpha(frame.enhanced() ? GOLD_ACCENT : secondary, alpha * 0.85F);
        graphics.fill(x, y, x + width, y + 1, hairline);
        graphics.fill(x, y + BANNER_HEIGHT - 1, x + width, y + BANNER_HEIGHT,
                withAlpha(accent, alpha * 0.65F));
        if (frame.enhanced()) {
            // Secondary inner golden glint line for 6★ prestige
            graphics.fill(x + 3, y + 2, x + width, y + 3, withAlpha(0xFFF6C4, alpha * 0.45F));
        }

        // Subtle sliding shimmer glint along the top edge
        if (frame.shimmerProgress() > 0.01F && frame.shimmerProgress() < 0.99F) {
            int glintW = 34;
            int gx = x + Math.round((width - glintW) * frame.shimmerProgress());
            graphics.fill(gx, y, gx + glintW, y + 2, withAlpha(0xFFFFFF, alpha * 0.72F));
        }

        // Portrait frame + character avatar
        int px = x + 7;
        int py = y + (BANNER_HEIGHT - PORTRAIT_SIZE) / 2;
        graphics.fill(px - 1, py - 1, px + PORTRAIT_SIZE + 1, py + PORTRAIT_SIZE + 1,
                withAlpha(accent, alpha * 0.90F));

        ResourceLocation face = resolvePortrait(frame.characterId());
        if (face != null) {
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
            graphics.blit(ArtFallback.resolve(face), px, py,
                    PORTRAIT_SIZE, PORTRAIT_SIZE,
                    0.0F, 0.0F, PORTRAIT_SIZE, PORTRAIT_SIZE, PORTRAIT_SIZE, PORTRAIT_SIZE);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        } else {
            graphics.fill(px, py, px + PORTRAIT_SIZE, py + PORTRAIT_SIZE, withAlpha(accent, alpha * 0.6F));
        }

        // Text block
        int tx = px + PORTRAIT_SIZE + 8;
        int subColor = withAlpha(frame.enhanced() ? GOLD_ACCENT : blendWhite(accent, 0.35F), alpha);
        int titleColor = withAlpha(0xFFFFFF, alpha);
        graphics.drawString(font, subLabel, tx, y + 6, subColor, true);
        graphics.drawString(font, title, tx, y + 18, titleColor, true);
    }

    private static ResourceLocation resolvePortrait(ResourceLocation characterId) {
        if (characterId == null) {
            return null;
        }
        Optional<CharacterDef> def = AstrumApi.characters()
                .map(reg -> reg.get(characterId));
        return def.flatMap(d -> TierAvatar.forPartySlot(d, characterId)).orElse(null);
    }

    private static int withAlpha(int rgb, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255.0F)));
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    private static int blendWhite(int rgb, float t) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        r = Math.min(255, Math.round(r + (255 - r) * t));
        g = Math.min(255, Math.round(g + (255 - g) * t));
        b = Math.min(255, Math.round(b + (255 - b) * t));
        return (r << 16) | (g << 8) | b;
    }
}

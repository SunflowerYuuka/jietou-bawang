package com.astrum.pcrd.impl.client;

import com.astrum.pcrd.impl.client.BookLayout.Box;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.ApiStatus;

/**
 * Authentic Princess Connect! Re:Dive (Landsol bright ivory & sky-blue) drawing primitives for
 * Minecraft's {@link GuiGraphics}.
 *
 * <p>Every border, glossy button, card, and progress bar is drawn procedurally with crisp 1px edges
 * and smooth vertical gradients so the UI stays razor-sharp at every GUI scale (1–4) with zero
 * stretched low-res nine-slice artifacts.
 */
@ApiStatus.Internal
@OnlyIn(Dist.CLIENT)
final class PcrBookUi {

    // Window & Ivory Surfaces
    static final int WINDOW_TOP = 0xFFFCFAF4;
    static final int WINDOW_BOTTOM = 0xFFF4EDE0;
    static final int WINDOW_OUTER_BORDER = 0xFFC5B699;
    static final int WINDOW_INNER_WHITE = 0xFFFFFFFF;
    static final int WINDOW_SHADOW = 0x55121B2B;

    // Sky-Blue Header Ribbon
    static final int HEADER_TOP = 0xFF62B1F2;
    static final int HEADER_BOTTOM = 0xFF2F75C9;
    static final int HEADER_HIGHLIGHT = 0x88FFFFFF;
    static final int HEADER_SHADOW = 0xFF225CA5;

    // Tab Strip & Cards
    static final int TAB_STRIP_BG = 0xFFF2EBDC;
    static final int TAB_STRIP_BORDER = 0xFFE2D6C0;
    static final int CARD_BG = 0xFFFFFFFF;
    static final int CARD_BORDER = 0xFFE2D7C3;
    static final int SUBCARD_BG = 0xFFF7F2E6;
    static final int SUBCARD_BORDER = 0xFFE4DAC7;

    // Interactive Slots
    static final int SLOT_TOP = 0xFFFFFFFF;
    static final int SLOT_BOTTOM = 0xFFF3ECE0;
    static final int SLOT_BORDER = 0xFFD9CCB4;
    static final int SLOT_HOVER_BORDER = 0xFF5EAEF0;
    static final int SLOT_ACTIVE_TOP = 0xFFFFFDF6;
    static final int SLOT_ACTIVE_BOTTOM = 0xFFFFF0C4;
    static final int SLOT_ACTIVE_BORDER = 0xFFF0A828;

    // Tabs
    static final int TAB_IDLE_TOP = 0xFFEEF4FB;
    static final int TAB_IDLE_BOTTOM = 0xFFDCE7F5;
    static final int TAB_IDLE_BORDER = 0xFFB9CDE6;
    static final int TAB_IDLE_TEXT = 0xFF46658A;
    static final int TAB_ACTIVE_BG = 0xFFFFFFFF;
    static final int TAB_ACTIVE_BORDER = 0xFFF0A828;
    static final int TAB_ACTIVE_TEXT = 0xFFC7760A;
    static final int TAB_PINK_BG = 0xFFFFF0F7;
    static final int TAB_PINK_BORDER = 0xFFEF5A99;
    static final int TAB_PINK_TEXT = 0xFFC93373;

    // Text Inks (high contrast on bright ivory/white)
    static final int INK_PRIMARY = 0xFF4A3B2C;
    static final int INK_SECONDARY = 0xFF8A7763;
    static final int INK_LOCKED = 0xFFA29686;
    static final int INK_WHITE = 0xFFFFFFFF;
    static final int INK_BLUE = 0xFF2B76CC;
    static final int INK_PINK = 0xFFD93E82;
    static final int INK_GOLD = 0xFFC26E06;
    static final int INK_GREEN = 0xFF218049;

    // Progress Bars
    static final int EXP_BG = 0xFFE6EDF5;
    static final int EXP_BORDER = 0xFFCBD9EA;
    static final int EXP_FILL_TOP = 0xFF7ED2FF;
    static final int EXP_FILL_BOTTOM = 0xFF3E95EE;

    static final int AFF_BG = 0xFFF7E7EF;
    static final int AFF_BORDER = 0xFFECC8D9;
    static final int AFF_FILL_TOP = 0xFFFF98C4;
    static final int AFF_FILL_BOTTOM = 0xFFEB5797;
    static final int AFF_PREVIEW_FILL = 0xFFFFCF54;
    static final int AFF_MILESTONE = 0xFFE69A1A;

    // Status Badges
    static final int BADGE_FEEDABLE = 0xFFF05A9A;
    static final int BADGE_FED = 0xFF3EC477;
    static final int BADGE_MAX = 0xFFF5B42E;

    enum ButtonTone {
        BLUE(0xFF6AC0FF, 0xFF2C7CD4, 0xFF1F5CA3, INK_WHITE),
        PINK(0xFFFF8FC1, 0xFFDC4384, 0xFF9F2559, INK_WHITE),
        GOLD(0xFFFFD96E, 0xFFE19918, 0xFFA36708, INK_WHITE),
        IVORY(0xFFFFFFFF, 0xFFF0E7D7, 0xFFC7B79B, INK_PRIMARY);

        final int top;
        final int bottom;
        final int border;
        final int text;

        ButtonTone(int top, int bottom, int border, int text) {
            this.top = top;
            this.bottom = bottom;
            this.border = border;
            this.text = text;
        }
    }

    private PcrBookUi() {
    }

    /** Draws the complete bright Landsol ivory double-bevel window, sky-blue header, and tab strip. */
    static void drawWindowShell(GuiGraphics g, PcrBookLayout layout) {
        Box p = layout.panel();
        // Soft drop shadow
        g.fill(p.x() + 3, p.y() + 3, p.right() + 3, p.bottom() + 3, WINDOW_SHADOW);
        // Outer champagne outline
        g.fill(p.x(), p.y(), p.right(), p.bottom(), WINDOW_OUTER_BORDER);
        // Crisp 1px white inner bevel
        g.fill(p.x() + 1, p.y() + 1, p.right() - 1, p.bottom() - 1, WINDOW_INNER_WHITE);
        // Warm ivory gradient body
        g.fillGradient(p.x() + 2, p.y() + 2, p.right() - 2, p.bottom() - 2, WINDOW_TOP, WINDOW_BOTTOM);

        // Sky-blue top ribbon
        Box h = layout.header();
        g.fillGradient(h.x(), h.y(), h.right(), h.bottom(), HEADER_TOP, HEADER_BOTTOM);
        g.fill(h.x(), h.y(), h.right(), h.y() + 1, HEADER_HIGHLIGHT);
        g.fill(h.x(), h.bottom() - 1, h.right(), h.bottom(), HEADER_SHADOW);

        // Soft bookmark tab strip
        Box ts = layout.tabStrip();
        g.fill(ts.x(), ts.y(), ts.right(), ts.bottom(), TAB_STRIP_BG);
        g.fill(ts.x(), ts.bottom() - 1, ts.right(), ts.bottom(), TAB_STRIP_BORDER);
    }

    /** Draws a pure-white PCR info card with warm sand border and subtle bottom shade. */
    static void drawCard(GuiGraphics g, Box b) {
        g.fill(b.x(), b.y() + 1, b.right(), b.bottom() + 1, 0x165E4A30);
        g.fill(b.x(), b.y(), b.right(), b.bottom(), CARD_BORDER);
        g.fill(b.x() + 1, b.y() + 1, b.right() - 1, b.bottom() - 1, CARD_BG);
    }

    /** Draws a warm ivory sub-panel container. */
    static void drawSubCard(GuiGraphics g, Box b) {
        g.fill(b.x(), b.y(), b.right(), b.bottom(), SUBCARD_BORDER);
        g.fill(b.x() + 1, b.y() + 1, b.right() - 1, b.bottom() - 1, SUBCARD_BG);
    }

    /** Draws a clickable character/dish slot with active gold highlight or sky-blue hover highlight. */
    static void drawSlot(GuiGraphics g, Box b, boolean active, boolean hovered) {
        int border = active ? SLOT_ACTIVE_BORDER : hovered ? SLOT_HOVER_BORDER : SLOT_BORDER;
        int top = active ? SLOT_ACTIVE_TOP : SLOT_TOP;
        int bottom = active ? SLOT_ACTIVE_BOTTOM : SLOT_BOTTOM;
        g.fill(b.x(), b.y(), b.right(), b.bottom() + 1, border);
        int inset = active ? 2 : 1;
        g.fillGradient(b.x() + inset, b.y() + inset, b.right() - inset, b.bottom() - inset, top, bottom);
    }

    /** Draws a glossy PCR pill button. */
    static void drawButton(GuiGraphics g, Font font, Box b, String label, ButtonTone tone, boolean hovered) {
        int top = hovered ? brighten(tone.top) : tone.top;
        int bottom = hovered ? brighten(tone.bottom) : tone.bottom;
        // Bottom lip + outer border
        g.fill(b.x(), b.y() + 1, b.right(), b.bottom() + 1, tone.border);
        g.fill(b.x(), b.y(), b.right(), b.bottom(), tone.border);
        // Glossy inner bevel
        g.fill(b.x() + 1, b.y() + 1, b.right() - 1, b.bottom() - 1, 0xCCFFFFFF);
        g.fillGradient(b.x() + 2, b.y() + 2, b.right() - 2, b.bottom() - 2, top, bottom);
        // Subtle top specular gleam
        g.fill(b.x() + 3, b.y() + 2, b.right() - 3, b.y() + 3, 0x44FFFFFF);

        boolean dropShadow = tone != ButtonTone.IVORY;
        int tw = font.width(label);
        int tx = b.x() + (b.width() - tw) / 2;
        int ty = b.y() + (b.height() - font.lineHeight) / 2 + 1;
        g.drawString(font, label, tx, ty, tone.text, dropShadow);
    }

    /** Draws one bookmark tab in the top navigation bar. */
    static void drawTab(GuiGraphics g, Font font, Box b, String label, boolean active, boolean pinkTab,
                        boolean hovered) {
        int border = active ? (pinkTab ? TAB_PINK_BORDER : TAB_ACTIVE_BORDER)
                : hovered ? SLOT_HOVER_BORDER : TAB_IDLE_BORDER;
        int top = active ? (pinkTab ? TAB_PINK_BG : TAB_ACTIVE_BG) : TAB_IDLE_TOP;
        int bottom = active ? (pinkTab ? 0xFFFFE4F0 : 0xFFFFFBF0) : TAB_IDLE_BOTTOM;
        int textCol = active ? (pinkTab ? TAB_PINK_TEXT : TAB_ACTIVE_TEXT) : TAB_IDLE_TEXT;

        g.fill(b.x(), b.y(), b.right(), b.bottom(), border);
        g.fillGradient(b.x() + 1, b.y() + 1, b.right() - 1, b.bottom() - 1, top, bottom);
        int tw = font.width(label);
        int tx = b.x() + (b.width() - tw) / 2;
        int ty = b.y() + (b.height() - font.lineHeight) / 2 + 1;
        g.drawString(font, label, tx, ty, textCol, false);
    }

    /** Draws a small rounded pill tag (e.g., daily cooldown status or dish tier badge). */
    static void drawPill(GuiGraphics g, Font font, int x, int y, String text, int bg, int border, int textCol) {
        int padX = 4;
        int w = font.width(text) + padX * 2;
        int h = font.lineHeight + 3;
        g.fill(x, y, x + w, y + h, border);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, bg);
        g.drawString(font, text, x + padX, y + 2, textCol, false);
    }

    /** Draws a right-aligned pill tag ending at {@code rightX}. */
    static void drawPillRight(GuiGraphics g, Font font, int rightX, int y, String text,
                              int bg, int border, int textCol) {
        int w = font.width(text) + 8;
        drawPill(g, font, rightX - w, y, text, bg, border, textCol);
    }

    /** Draws a sky-blue EXP progress bar. */
    static void drawExpBar(GuiGraphics g, Box b, double fraction) {
        g.fill(b.x(), b.y(), b.right(), b.bottom(), EXP_BORDER);
        g.fill(b.x() + 1, b.y() + 1, b.right() - 1, b.bottom() - 1, EXP_BG);
        int innerW = Math.max(0, b.width() - 2);
        int filled = (int) Math.round(innerW * clamp01(fraction));
        if (filled > 0) {
            g.fillGradient(b.x() + 1, b.y() + 1, b.x() + 1 + filled, b.bottom() - 1,
                    EXP_FILL_TOP, EXP_FILL_BOTTOM);
        }
    }

    /** Draws a sakura-pink Affection progress bar with optional gold preview segment and tier-2 tick. */
    static void drawAffectionBar(GuiGraphics g, Box b, double fraction, double previewFraction,
                                 double tier2Fraction) {
        g.fill(b.x(), b.y(), b.right(), b.bottom(), AFF_BORDER);
        g.fill(b.x() + 1, b.y() + 1, b.right() - 1, b.bottom() - 1, AFF_BG);
        int innerW = Math.max(0, b.width() - 2);
        int previewW = (int) Math.round(innerW * clamp01(previewFraction));
        int filledW = (int) Math.round(innerW * clamp01(fraction));
        if (previewW > filledW) {
            g.fill(b.x() + 1 + filledW, b.y() + 1, b.x() + 1 + previewW, b.bottom() - 1, AFF_PREVIEW_FILL);
        }
        if (filledW > 0) {
            g.fillGradient(b.x() + 1, b.y() + 1, b.x() + 1 + filledW, b.bottom() - 1,
                    AFF_FILL_TOP, AFF_FILL_BOTTOM);
        }
        if (tier2Fraction > 0.0 && tier2Fraction < 1.0) {
            int tickX = b.x() + 1 + (int) Math.round(innerW * tier2Fraction);
            g.fill(tickX, b.y() + 1, tickX + 1, b.bottom() - 1, AFF_MILESTONE);
        }
    }

    /** Draws a crisp corner status dot (♥ feedable / ✓ fed today / ★ maxed) on a character portrait. */
    static void drawDailyStatusBadge(GuiGraphics g, Font font, int rightX, int topY, boolean maxed,
                                     boolean fedToday) {
        int bg = maxed ? BADGE_MAX : fedToday ? BADGE_FED : BADGE_FEEDABLE;
        String glyph = maxed ? "★" : fedToday ? "✓" : "♥";
        int size = 10;
        int x = rightX - size + 2;
        int y = topY - 2;
        g.fill(x - 1, y - 1, x + size + 1, y + size + 1, INK_WHITE);
        g.fill(x, y, x + size, y + size, bg);
        int gw = font.width(glyph);
        g.drawString(font, glyph, x + (size - gw) / 2, y + 1, INK_WHITE, false);
    }

    static String clip(Font font, String text, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        int ellW = font.width("…");
        return font.plainSubstrByWidth(text, Math.max(0, maxWidth - ellW)) + "…";
    }

    private static double clamp01(double v) {
        if (!Double.isFinite(v) || v < 0.0) {
            return 0.0;
        }
        return Math.min(1.0, v);
    }

    private static int brighten(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, ((argb >>> 16) & 0xFF) + 14);
        int g = Math.min(255, ((argb >>> 8) & 0xFF) + 14);
        int b = Math.min(255, (argb & 0xFF) + 14);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}

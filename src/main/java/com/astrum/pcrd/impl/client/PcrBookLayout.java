package com.astrum.pcrd.impl.client;

import com.astrum.pcrd.impl.attach.Party;
import com.astrum.pcrd.impl.client.BookLayout.Box;
import org.jetbrains.annotations.ApiStatus;

/**
 * Pure arithmetic layout for the redesigned Princess Connect! Re:Dive style Character Book UI.
 *
 * <p>Zero Minecraft client rendering calls so every rectangle, margin, and hit-test can be unit-tested
 * offline across both {@code COMFORTABLE} and {@code COMPACT} window tiers.
 */
@ApiStatus.Internal
public final class PcrBookLayout {

    public static final int TAB_COUNT = 5;
    public static final int ROSTER_COLS = 2;
    public static final int ROSTER_ROWS_COMFORTABLE = 4;
    public static final int ROSTER_ROWS_COMPACT = 3;
    public static final int FEED_VISIBLE_DISHES_COMFORTABLE = 5;
    public static final int FEED_VISIBLE_DISHES_COMPACT = 4;
    public static final int FEED_VISIBLE_CHARS_COMFORTABLE = 5;
    public static final int FEED_VISIBLE_CHARS_COMPACT = 4;

    private final boolean compact;
    private final Box panel;
    private final Box header;
    private final Box closeButton;
    private final Box tabStrip;
    private final Box body;
    private final Box footer;

    private PcrBookLayout(boolean compact, Box panel) {
        this.compact = compact;
        this.panel = panel;
        int headerH = compact ? 20 : 24;
        int tabH = compact ? 20 : 22;
        int footerH = 14;
        int pad = compact ? 6 : 8;

        this.header = new Box(panel.x() + 2, panel.y() + 2, panel.width() - 4, headerH);
        int closeSide = compact ? 14 : 16;
        this.closeButton = new Box(
                header.right() - closeSide - 4,
                header.y() + (header.height() - closeSide) / 2,
                closeSide, closeSide);
        this.tabStrip = new Box(panel.x() + 2, header.bottom(), panel.width() - 4, tabH);
        this.footer = new Box(panel.x() + pad, panel.bottom() - footerH - 2, panel.width() - pad * 2, footerH);
        int bodyTop = tabStrip.bottom() + pad;
        int bodyHeight = Math.max(40, footer.y() - bodyTop - 4);
        this.body = new Box(panel.x() + pad, bodyTop, panel.width() - pad * 2, bodyHeight);
    }

    /** Computes the centred PCR Character Book layout for a screen of {@code width x height} GUI pixels. */
    public static PcrBookLayout at(int screenWidth, int screenHeight) {
        boolean fitsComfortable = screenWidth >= 420 + 16 && screenHeight >= 286 + 16;
        int w = fitsComfortable ? 420 : Math.min(324, Math.max(240, screenWidth - 8));
        int h = fitsComfortable ? 286 : Math.min(232, Math.max(190, screenHeight - 8));
        int x = Math.max(4, (screenWidth - w) / 2);
        int y = Math.max(4, (screenHeight - h) / 2);
        return new PcrBookLayout(!fitsComfortable, new Box(x, y, w, h));
    }

    public boolean compact() {
        return compact;
    }

    public Box panel() {
        return panel;
    }

    public Box header() {
        return header;
    }

    public Box closeButton() {
        return closeButton;
    }

    public Box tabStrip() {
        return tabStrip;
    }

    public Box body() {
        return body;
    }

    public Box footer() {
        return footer;
    }

    /** Top bookmark tab rectangle for tab index {@code 0..4} (BOARD, ROSTER, FEED, SKILL_DETAIL, FORGE). */
    public Box tabBox(int index) {
        int gap = compact ? 2 : 3;
        int tabW = compact ? 56 : 62;
        int tabH = compact ? 15 : 16;
        int startX = tabStrip.x() + (compact ? 6 : 8);
        int y = tabStrip.y() + (tabStrip.height() - tabH) / 2;
        return new Box(startX + index * (tabW + gap), y, tabW, tabH);
    }

    /** Inline toast banner floating neatly at the top of the body area. */
    public Box toastBox() {
        return new Box(body.x(), body.y(), body.width(), compact ? 16 : 18);
    }

    // ------------------------------------------------------------------ BOARD (主页总览)

    public Box boardPartyStrip() {
        int h = compact ? 54 : 68;
        return new Box(body.x(), body.y(), body.width(), h);
    }

    public Box boardPartySlot(int slot) {
        Box strip = boardPartyStrip();
        int innerPad = compact ? 4 : 6;
        int headerBand = compact ? 11 : 13;
        int gap = compact ? 4 : 6;
        int availW = strip.width() - innerPad * 2 - gap * (Party.SLOTS - 1);
        int slotW = availW / Party.SLOTS;
        int slotH = strip.height() - headerBand - innerPad;
        int x = strip.x() + innerPad + slot * (slotW + gap);
        int y = strip.y() + headerBand;
        return new Box(x, y, slotW, slotH);
    }

    public Box boardCgBox() {
        Box strip = boardPartyStrip();
        int top = strip.bottom() + (compact ? 5 : 7);
        int h = Math.max(60, body.bottom() - top);
        int w = (int) Math.round(body.width() * 0.43);
        return new Box(body.x(), top, w, h);
    }

    public Box boardGrowthBox() {
        Box cg = boardCgBox();
        int gap = compact ? 5 : 7;
        int x = cg.right() + gap;
        return new Box(x, cg.y(), Math.max(80, body.right() - x), cg.height());
    }

    // ------------------------------------------------------------------ ROSTER (角色编队)

    public int rosterRows() {
        return compact ? ROSTER_ROWS_COMPACT : ROSTER_ROWS_COMFORTABLE;
    }

    public int rosterPageSize() {
        return ROSTER_COLS * rosterRows();
    }

    public Box rosterGridBox() {
        int w = (int) Math.round(body.width() * 0.55);
        return new Box(body.x(), body.y(), w, body.height());
    }

    public Box rosterCellBox(int cellIndex) {
        Box grid = rosterGridBox();
        int titleBand = 13;
        int gap = compact ? 3 : 4;
        int rows = rosterRows();
        int cellW = (grid.width() - gap * (ROSTER_COLS - 1)) / ROSTER_COLS;
        int cellH = (grid.height() - titleBand - gap * (rows - 1)) / rows;
        int col = cellIndex % ROSTER_COLS;
        int row = cellIndex / ROSTER_COLS;
        return new Box(
                grid.x() + col * (cellW + gap),
                grid.y() + titleBand + row * (cellH + gap),
                cellW, cellH);
    }

    public Box rosterPartyBox() {
        Box grid = rosterGridBox();
        int gap = compact ? 5 : 7;
        int x = grid.right() + gap;
        int w = Math.max(80, body.right() - x);
        int h = compact ? 42 : 52;
        return new Box(x, body.y(), w, h);
    }

    public Box rosterPartySlot(int slot) {
        Box box = rosterPartyBox();
        int pad = 4;
        int titleBand = 13;
        int gap = 3;
        int availW = box.width() - pad * 2 - gap * (Party.SLOTS - 1);
        int side = Math.min(availW / Party.SLOTS, box.height() - titleBand - pad);
        int totalW = side * Party.SLOTS + gap * (Party.SLOTS - 1);
        int startX = box.x() + (box.width() - totalW) / 2;
        return new Box(startX + slot * (side + gap), box.y() + titleBand, side, side);
    }

    public Box rosterGrowthBox() {
        Box party = rosterPartyBox();
        int top = party.bottom() + (compact ? 4 : 6);
        return new Box(party.x(), top, party.width(), Math.max(60, body.bottom() - top));
    }

    // ------------------------------------------------------------------ FEED (投喂料理)

    public int feedVisibleChars() {
        return compact ? FEED_VISIBLE_CHARS_COMPACT : FEED_VISIBLE_CHARS_COMFORTABLE;
    }

    public int feedVisibleDishes() {
        return compact ? FEED_VISIBLE_DISHES_COMPACT : FEED_VISIBLE_DISHES_COMFORTABLE;
    }

    public Box feedCharStripBox() {
        int h = compact ? 42 : 48;
        return new Box(body.x(), body.y(), body.width(), h);
    }

    public Box feedCharChipBox(int visibleIndex) {
        Box strip = feedCharStripBox();
        int titleBand = 12;
        int pad = 4;
        int gap = 4;
        int count = feedVisibleChars();
        int chipW = (strip.width() - pad * 2 - gap * (count - 1)) / count;
        int chipH = strip.height() - titleBand - pad;
        return new Box(
                strip.x() + pad + visibleIndex * (chipW + gap),
                strip.y() + titleBand,
                chipW, chipH);
    }

    public Box feedGrowthBox() {
        Box strip = feedCharStripBox();
        int top = strip.bottom() + (compact ? 5 : 6);
        int h = Math.max(60, body.bottom() - top);
        int w = (int) Math.round(body.width() * 0.44);
        return new Box(body.x(), top, w, h);
    }

    public Box feedPantryBox() {
        Box left = feedGrowthBox();
        int gap = compact ? 5 : 7;
        int x = left.right() + gap;
        return new Box(x, left.y(), Math.max(90, body.right() - x), left.height());
    }

    public Box feedDishRowBox(int visibleIndex) {
        Box pantry = feedPantryBox();
        int pad = compact ? 4 : 6;
        int headerBand = compact ? 15 : 17;
        int gap = compact ? 3 : 4;
        int rows = feedVisibleDishes();
        int rowH = (pantry.height() - headerBand - pad - gap * (rows - 1)) / rows;
        return new Box(
                pantry.x() + pad,
                pantry.y() + headerBand + visibleIndex * (rowH + gap),
                pantry.width() - pad * 2,
                rowH);
    }

    // ------------------------------------------------------------------ Shared Growth Card Buttons

    /** Left action button inside a growth card (「♥ 投喂料理」). */
    public Box growthFeedButton(Box growthCard) {
        int pad = compact ? 5 : 7;
        int btnH = compact ? 16 : 18;
        int gap = 5;
        int btnW = (growthCard.width() - pad * 2 - gap) / 2;
        return new Box(growthCard.x() + pad, growthCard.bottom() - pad - btnH, btnW, btnH);
    }

    /** Right action button inside a growth card (「✦ 技能详情」). */
    public Box growthSkillButton(Box growthCard) {
        Box left = growthFeedButton(growthCard);
        return new Box(left.right() + 5, left.y(), growthCard.right() - (compact ? 5 : 7) - (left.right() + 5),
                left.height());
    }

    // ------------------------------------------------------------------ SKILL_DETAIL (技能详情)

    public Box skillSubHeaderBox() {
        return new Box(body.x(), body.y(), body.width(), compact ? 22 : 26);
    }

    public Box skillFeedJumpButton() {
        Box sub = skillSubHeaderBox();
        int w = compact ? 64 : 74;
        int h = compact ? 15 : 17;
        return new Box(sub.right() - w - 5, sub.y() + (sub.height() - h) / 2, w, h);
    }

    public Box skillDetailArea() {
        Box sub = skillSubHeaderBox();
        int top = sub.bottom() + 4;
        return new Box(body.x(), top, body.width(), Math.max(40, body.bottom() - top));
    }

    // ------------------------------------------------------------------ FORGE (专属武器)

    public Box forgeCharStripBox() {
        return feedCharStripBox();
    }

    public Box forgeCharChipBox(int visibleIndex) {
        return feedCharChipBox(visibleIndex);
    }

    public Box forgeWeaponCardBox() {
        Box strip = forgeCharStripBox();
        int top = strip.bottom() + (compact ? 5 : 6);
        int h = Math.max(60, body.bottom() - top);
        int w = (int) Math.round(body.width() * 0.50);
        return new Box(body.x(), top, w, h);
    }

    public Box forgeRecipeCardBox() {
        Box left = forgeWeaponCardBox();
        int gap = compact ? 5 : 7;
        int x = left.right() + gap;
        return new Box(x, left.y(), Math.max(90, body.right() - x), left.height());
    }

    public Box forgeMaterialRowBox(int index) {
        Box card = forgeRecipeCardBox();
        int pad = compact ? 5 : 7;
        int headerBand = compact ? 22 : 25;
        int rowH = compact ? 18 : 21;
        int gap = compact ? 3 : 4;
        return new Box(card.x() + pad, card.y() + headerBand + index * (rowH + gap),
                card.width() - pad * 2, rowH);
    }

    public Box forgeActionButton() {
        Box card = forgeRecipeCardBox();
        int pad = compact ? 5 : 7;
        int btnH = compact ? 18 : 22;
        return new Box(card.x() + pad, card.bottom() - pad - btnH, card.width() - pad * 2, btnH);
    }
}

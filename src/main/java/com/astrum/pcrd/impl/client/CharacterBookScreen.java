package com.astrum.pcrd.impl.client;

import com.astrum.pcrd.Astrum;
import com.astrum.pcrd.api.v1.AstrumApi;
import com.astrum.pcrd.api.v1.CharacterDef;
import com.astrum.pcrd.api.v1.WeaponDef;
import com.astrum.pcrd.impl.attach.Party;
import com.astrum.pcrd.impl.client.BookLayout.Box;
import com.astrum.pcrd.impl.growth.DishFeed;
import com.astrum.pcrd.impl.growth.Dishes;
import com.astrum.pcrd.impl.growth.GrowthFacts;
import com.astrum.pcrd.impl.item.CharacterWeaponItem;
import com.astrum.pcrd.impl.network.FeedDishPayload;
import com.astrum.pcrd.impl.network.ForgeWeaponPayload;
import com.astrum.pcrd.impl.network.PartyEditPayload;
import com.astrum.pcrd.impl.network.RosterSyncPayload;
import com.astrum.pcrd.impl.party.BookText;
import com.astrum.pcrd.impl.party.PartyRules;
import com.astrum.pcrd.impl.weapon.WeaponForge;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Princess Connect! Re:Dive style Character Book screen (兰德索尔角色册).
 *
 * <p>Four direct top bookmark tabs inside a bright Landsol ivory + sky-blue window:
 * <ol>
 *   <li>{@link Mode#BOARD} — 5-slot party strip + bright unwashed official CG showcase + ivory growth card;</li>
 *   <li>{@link Mode#ROSTER} — full owned-character grid (including bench characters) + 5-slot party editor;</li>
 *   <li>{@link Mode#FEED} — in-book dish feeding with backpack dish pantry, hover affection preview, and
 *       per-character daily shared cooldown badges;</li>
 *   <li>{@link Mode#SKILL_DETAIL} — full skill ladder & paginated numbers inspector.</li>
 * </ol>
 */
@ApiStatus.Internal
@OnlyIn(Dist.CLIENT)
public final class CharacterBookScreen extends Screen {

    private static final int COLOR_DIM_TOP = 0x380E1624;
    private static final int COLOR_DIM_BOTTOM = 0x520E1624;
    private static final int COLOR_LOCK_VEIL = 0x80F2ECE0;

    enum Mode {
        BOARD,
        ROSTER,
        FEED,
        SKILL_DETAIL,
        FORGE;

        @Nullable Mode back() {
            return switch (this) {
                case SKILL_DETAIL, FEED, ROSTER, FORGE -> BOARD;
                case BOARD -> null;
            };
        }
    }

    private record DishSlot(int inventorySlot, ItemStack stack, int gain, String displayName) {
    }

    private PcrBookLayout layout;
    private Mode mode = Mode.BOARD;
    private @Nullable ResourceLocation selected;
    private int rosterFirstIndex;
    private int feedCharOffset;
    private int feedDishOffset;
    private int hoveredDishRow = -1;

    // Skill-detail view state (reuses SkillDetailModel & SkillDetailLayout cleanly)
    private SkillDetailModel detailModel = SkillDetailModel.EMPTY;
    private int detailScroll;
    private int detailSelected = -1;
    private int numbersPage;

    private CharacterBookScreen() {
        super(Component.translatable(BookText.KEY_TITLE));
    }

    /** Opens the Character Book on the client, if a world is loaded and the screen is not already open. */
    public static void open() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        if (minecraft.screen instanceof CharacterBookScreen) {
            return;
        }
        minecraft.setScreen(new CharacterBookScreen());
    }

    @Override
    protected void init() {
        layout = PcrBookLayout.at(width, height);
        if (selected != null && !ClientRosterCache.owns(selected)) {
            selected = null;
        }
        if (selected == null) {
            selected = TierAvatar.defaultSelection().orElse(null);
        }
        clampScrolls();
        if (mode == Mode.SKILL_DETAIL) {
            refreshSkillDetail();
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fillGradient(0, 0, width, height, COLOR_DIM_TOP, COLOR_DIM_BOTTOM);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        ensureValidSelection();
        clampScrolls();

        // 1. Bright Landsol ivory shell + sky-blue header ribbon + bookmark strip
        PcrBookUi.drawWindowShell(graphics, layout);
        drawHeader(graphics, mouseX, mouseY);
        drawTabs(graphics, mouseX, mouseY);

        // 2. Main page content
        if (ClientRosterCache.quarantined()) {
            drawQuarantined(graphics);
        } else {
            switch (mode) {
                case BOARD -> drawBoard(graphics, mouseX, mouseY);
                case ROSTER -> drawRoster(graphics, mouseX, mouseY);
                case FEED -> drawFeed(graphics, mouseX, mouseY);
                case SKILL_DETAIL -> drawSkillDetail(graphics, mouseX, mouseY);
                case FORGE -> drawForge(graphics, mouseX, mouseY);
            }
        }

        // 3. Inline feedback toast banner (feed success/refusal or party refusal)
        drawToast(graphics);
        drawFooter(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    // ------------------------------------------------------------------ Header, Tabs, Footer, Toast

    private void drawHeader(GuiGraphics g, int mouseX, int mouseY) {
        Box h = layout.header();
        int ty = h.y() + (h.height() - font.lineHeight) / 2 + 1;
        String title = Component.translatable(BookText.KEY_TITLE).getString();
        g.drawString(font, "★ " + title, h.x() + 8, ty, PcrBookUi.INK_WHITE, true);

        RosterSyncPayload.Entry entry = selectedEntry();
        if (entry != null) {
            String badge = nameOf(definitionOf(entry.id()), entry.id()) + " · Lv." + entry.level();
            int bx = h.x() + 14 + font.width("★ " + title);
            if (bx + font.width(badge) + 12 < layout.closeButton().x()) {
                PcrBookUi.drawPill(g, font, bx, h.y() + (h.height() - (font.lineHeight + 3)) / 2,
                        badge, 0x33FFFFFF, 0x77FFFFFF, PcrBookUi.INK_WHITE);
            }
        }

        Box close = layout.closeButton();
        boolean hoverClose = close.contains(mouseX, mouseY);
        g.fill(close.x(), close.y(), close.right(), close.bottom(), hoverClose ? 0x66FFFFFF : 0x33FFFFFF);
        g.renderOutline(close.x(), close.y(), close.width(), close.height(), 0xAAFFFFFF);
        int cw = font.width("✕");
        g.drawString(font, "✕", close.x() + (close.width() - cw) / 2,
                close.y() + (close.height() - font.lineHeight) / 2 + 1, PcrBookUi.INK_WHITE, false);
    }

    private void drawTabs(GuiGraphics g, int mouseX, int mouseY) {
        String[] labels = {
                Component.translatable(BookText.KEY_TAB_BOARD).getString(),
                Component.translatable(BookText.KEY_TAB_ROSTER).getString(),
                Component.translatable(BookText.KEY_TAB_FEED).getString(),
                Component.translatable(BookText.KEY_TAB_SKILLS).getString(),
                Component.translatable(BookText.KEY_TAB_FORGE).getString()
        };
        Mode[] modes = Mode.values();
        for (int i = 0; i < PcrBookLayout.TAB_COUNT; i++) {
            Box tb = layout.tabBox(i);
            boolean active = mode == modes[i];
            boolean pink = modes[i] == Mode.FEED;
            boolean hovered = !active && tb.contains(mouseX, mouseY);
            PcrBookUi.drawTab(g, font, tb, labels[i], active, pink, hovered);
        }
        if (!layout.compact()) {
            String legend = Component.translatable(BookText.KEY_FEED_LEGEND).getString();
            int lw = font.width(legend);
            Box ts = layout.tabStrip();
            int lx = ts.right() - lw - 8;
            if (lx > layout.tabBox(PcrBookLayout.TAB_COUNT - 1).right() + 6) {
                g.drawString(font, legend, lx, ts.y() + (ts.height() - font.lineHeight) / 2 + 1,
                        PcrBookUi.INK_SECONDARY, false);
            }
        }
    }

    private void drawToast(GuiGraphics g) {
        long now = gameTime();
        Optional<ClientBookFeedback.ForgeNotice> forgeOpt = ClientBookFeedback.activeForge(now);
        if (forgeOpt.isPresent()) {
            ClientBookFeedback.ForgeNotice n = forgeOpt.get();
            Box tb = layout.toastBox();
            int bg = n.success() ? 0xF2E8FAEF : 0xF2FFF6DF;
            int border = n.success() ? 0xFF6BD495 : 0xFFF0C05A;
            int ink = n.success() ? PcrBookUi.INK_GREEN : PcrBookUi.INK_GOLD;
            g.fill(tb.x(), tb.y(), tb.right(), tb.bottom(), border);
            g.fill(tb.x() + 1, tb.y() + 1, tb.right() - 1, tb.bottom() - 1, bg);
            String text = formatForgeNotice(n);
            String clipped = PcrBookUi.clip(font, text, tb.width() - 10);
            g.drawString(font, clipped, tb.x() + 5, tb.y() + (tb.height() - font.lineHeight) / 2 + 1, ink, false);
            return;
        }
        Optional<ClientBookFeedback.FeedNotice> feedOpt = ClientBookFeedback.activeFeed(now);
        if (feedOpt.isPresent()) {
            ClientBookFeedback.FeedNotice n = feedOpt.get();
            Box tb = layout.toastBox();
            int bg = n.success() ? 0xF2E8FAEF : 0xF2FFF6DF;
            int border = n.success() ? 0xFF6BD495 : 0xFFF0C05A;
            int ink = n.success() ? PcrBookUi.INK_GREEN : PcrBookUi.INK_GOLD;
            g.fill(tb.x(), tb.y(), tb.right(), tb.bottom(), border);
            g.fill(tb.x() + 1, tb.y() + 1, tb.right() - 1, tb.bottom() - 1, bg);
            String text = formatFeedNotice(n);
            String clipped = PcrBookUi.clip(font, text, tb.width() - 10);
            g.drawString(font, clipped, tb.x() + 5, tb.y() + (tb.height() - font.lineHeight) / 2 + 1, ink, false);
            return;
        }
        Optional<ClientBookFeedback.Refusal> refOpt = ClientBookFeedback.active(now);
        if (refOpt.isPresent()) {
            Box tb = layout.toastBox();
            g.fill(tb.x(), tb.y(), tb.right(), tb.bottom(), 0xFFF08A8A);
            g.fill(tb.x() + 1, tb.y() + 1, tb.right() - 1, tb.bottom() - 1, 0xF2FFF0F0);
            String text = Component.translatable(BookText.KEY_REFUSED,
                    Component.translatable(PartyRules.reasonKey(refOpt.get().reason()))).getString();
            String clipped = PcrBookUi.clip(font, text, tb.width() - 10);
            g.drawString(font, clipped, tb.x() + 5, tb.y() + (tb.height() - font.lineHeight) / 2 + 1,
                    0xFFC03030, false);
        }
    }

    private void drawFooter(GuiGraphics g) {
        Box f = layout.footer();
        g.fill(f.x(), f.y() - 2, f.right(), f.y() - 1, PcrBookUi.TAB_STRIP_BORDER);
        String hint = switch (mode) {
            case BOARD -> Component.translatable(BookText.KEY_BOARD_HINT).getString();
            case ROSTER -> Component.translatable(BookText.KEY_PARTY_HINT).getString();
            case FEED -> Component.translatable(BookText.KEY_FEED_HINT).getString();
            case SKILL_DETAIL -> Component.translatable(detailSelected >= 0
                    ? BookText.KEY_SKILL_DETAIL_NUMBERS_HINT
                    : BookText.KEY_SKILL_DETAIL_HINT).getString();
            case FORGE -> Component.translatable(BookText.KEY_FORGE_HINT).getString();
        };
        g.drawString(font, PcrBookUi.clip(font, hint, f.width()), f.x(), f.y() + 2,
                PcrBookUi.INK_SECONDARY, false);
    }

    private void drawQuarantined(GuiGraphics g) {
        Box b = layout.body();
        PcrBookUi.drawCard(g, b);
        String msg = Component.translatable(BookText.KEY_QUARANTINED).getString();
        g.drawWordWrap(font, Component.literal(msg), b.x() + 12, b.y() + 16, b.width() - 24, 0xFFC03030);
    }

    // ------------------------------------------------------------------ Page 1: BOARD (主页总览)

    private void drawBoard(GuiGraphics g, int mouseX, int mouseY) {
        Box strip = layout.boardPartyStrip();
        PcrBookUi.drawSubCard(g, strip);
        g.drawString(font, Component.translatable(BookText.KEY_SECTION_PARTY).getString(),
                strip.x() + 6, strip.y() + 3, PcrBookUi.INK_PRIMARY, false);

        for (int slot = 0; slot < Party.SLOTS; slot++) {
            Box sb = layout.boardPartySlot(slot);
            Optional<ResourceLocation> charOpt = ClientPartyCache.slot(slot);
            boolean active = charOpt.isPresent() && charOpt.get().equals(selected);
            boolean hovered = !active && sb.contains(mouseX, mouseY);
            PcrBookUi.drawSlot(g, sb, active, hovered);

            g.drawString(font, "#" + (slot + 1), sb.x() + 3, sb.y() + 2, PcrBookUi.INK_SECONDARY, false);
            if (charOpt.isEmpty()) {
                String empty = "+";
                g.drawString(font, empty, sb.x() + (sb.width() - font.width(empty)) / 2,
                        sb.y() + (sb.height() - font.lineHeight) / 2 + 1, PcrBookUi.INK_LOCKED, false);
                continue;
            }
            ResourceLocation id = charOpt.get();
            RosterSyncPayload.Entry entry = ClientRosterCache.entry(id).orElse(null);
            CharacterDef def = definitionOf(id);

            int side = Math.max(18, Math.min(sb.width() - 14, sb.height() - (layout.compact() ? 15 : 22)));
            int px = sb.x() + (sb.width() - side) / 2;
            int py = sb.y() + (layout.compact() ? 6 : 10);
            drawPortraitBox(g, new Box(px, py, side, side), id, def, entry, true);

            String name = PcrBookUi.clip(font, nameOf(def, id), sb.width() - 6);
            int nw = font.width(name);
            g.drawString(font, name, sb.x() + (sb.width() - nw) / 2, sb.bottom() - font.lineHeight - 1,
                    active ? PcrBookUi.INK_GOLD : PcrBookUi.INK_PRIMARY, false);
        }

        // Bottom Left: Bright Unwashed CG Showcase
        drawCgShowcase(g, layout.boardCgBox());

        // Bottom Right: Crisp White PCR Growth Card
        drawGrowthCard(g, layout.boardGrowthBox(), selectedEntry(), true, -1, mouseX, mouseY);
    }

    private void drawCgShowcase(GuiGraphics g, Box box) {
        PcrBookUi.drawCard(g, box);
        Box inner = new Box(box.x() + 2, box.y() + 2, box.width() - 4, box.height() - 4);
        ResourceLocation charId = BookSelection.background(selected).orElse(null);
        CharacterDef def = charId == null ? null : definitionOf(charId);
        RosterSyncPayload.Entry entry = charId == null ? null : ClientRosterCache.entry(charId).orElse(null);

        // Warm pastel background behind the CG (so even characters without a still look bright & clean)
        g.fillGradient(inner.x(), inner.y(), inner.right(), inner.bottom(), 0xFFFFF5DF, 0xFFFFDDB0);

        Optional<ResourceLocation> stillOpt = charId == null
                ? Optional.empty()
                : TierAvatar.stillOf(def, charId).map(ArtFallback::resolve);
        if (stillOpt.isPresent()) {
            ResourceLocation tex = stillOpt.get();
            if (ArtFallback.PLACEHOLDER.equals(tex)) {
                int side = Math.min(inner.width(), inner.height()) - 16;
                if (side > 16) {
                    int sx = inner.x() + (inner.width() - side) / 2;
                    int sy = inner.y() + (inner.height() - side) / 2;
                    drawSquarePicture(g, new Box(sx, sy, side, side), tex);
                }
            } else {
                // Cover-crop the official 16:9 still cleanly into inner WITHOUT any 62% dark wash!
                StillCover.Crop crop = StillCover.of(
                        StillCover.STILL_WIDTH, StillCover.STILL_HEIGHT, inner.width(), inner.height());
                g.enableScissor(inner.x(), inner.y(), inner.right(), inner.bottom());
                g.blit(tex, inner.x(), inner.y(), inner.width(), inner.height(),
                        (float) crop.x(), (float) crop.y(), crop.width(), crop.height(),
                        StillCover.STILL_WIDTH, StillCover.STILL_HEIGHT);
                g.disableScissor();
            }
        }

        if (charId != null && entry != null) {
            int tier = Math.max(1, Math.min(3, entry.tier()));
            String stars = "★".repeat(tier) + "☆".repeat(3 - tier);
            PcrBookUi.drawPill(g, font, inner.x() + 4, inner.y() + 4, stars,
                    0xEBFFFFFF, 0xFFE6C982, PcrBookUi.INK_GOLD);
            PcrBookUi.drawPillRight(g, font, inner.right() - 4, inner.y() + 4, "Lv." + entry.level(),
                    0xE63D89DB, 0xFFFFFFFF, PcrBookUi.INK_WHITE);

            // Clean soft-ivory bottom ribbon with character name
            int ribbonH = layout.compact() ? 18 : 22;
            Box ribbon = new Box(inner.x() + 4, inner.bottom() - ribbonH - 4, inner.width() - 8, ribbonH);
            g.fill(ribbon.x(), ribbon.y(), ribbon.right(), ribbon.bottom(), 0xE8FFFFFF);
            g.renderOutline(ribbon.x(), ribbon.y(), ribbon.width(), ribbon.height(), PcrBookUi.CARD_BORDER);
            String cname = PcrBookUi.clip(font, nameOf(def, charId), ribbon.width() - 10);
            g.drawString(font, cname, ribbon.x() + 5,
                    ribbon.y() + (ribbon.height() - font.lineHeight) / 2 + 1, PcrBookUi.INK_PRIMARY, false);
        }
    }

    // ------------------------------------------------------------------ Page 2: ROSTER (角色编队)

    private void drawRoster(GuiGraphics g, int mouseX, int mouseY) {
        Box grid = layout.rosterGridBox();
        List<RosterSyncPayload.Entry> entries = ClientRosterCache.entries();
        String heading = Component.translatable(BookText.KEY_SECTION_ROSTER).getString()
                + " (" + entries.size() + ")";
        g.drawString(font, heading, grid.x() + 2, grid.y() + 2, PcrBookUi.INK_PRIMARY, false);

        if (entries.isEmpty()) {
            Box emptyBox = new Box(grid.x(), grid.y() + 13, grid.width(), grid.height() - 13);
            PcrBookUi.drawCard(g, emptyBox);
            g.drawWordWrap(font, Component.translatable(BookText.KEY_ROSTER_EMPTY),
                    emptyBox.x() + 8, emptyBox.y() + 10, emptyBox.width() - 16, PcrBookUi.INK_SECONDARY);
        } else {
            int page = layout.rosterPageSize();
            for (int i = 0; i < page && rosterFirstIndex + i < entries.size(); i++) {
                RosterSyncPayload.Entry entry = entries.get(rosterFirstIndex + i);
                Box cell = layout.rosterCellBox(i);
                boolean active = entry.id().equals(selected);
                boolean hovered = !active && cell.contains(mouseX, mouseY);
                PcrBookUi.drawSlot(g, cell, active, hovered);

                CharacterDef def = definitionOf(entry.id());
                int iconSide = Math.max(18, cell.height() - 8);
                drawPortraitBox(g, new Box(cell.x() + 4, cell.y() + 4, iconSide, iconSide),
                        entry.id(), def, entry, true);

                int tx = cell.x() + 8 + iconSide;
                int tw = Math.max(16, cell.right() - tx - 4);
                String name = PcrBookUi.clip(font, nameOf(def, entry.id()), tw);
                g.drawString(font, name, tx, cell.y() + 5,
                        active ? PcrBookUi.INK_GOLD : PcrBookUi.INK_PRIMARY, false);

                OptionalInt pSlot = partySlotOf(entry.id());
                String sub = "Lv." + entry.level() + (pSlot.isPresent() ? " · 队" + (pSlot.getAsInt() + 1) : " · 后备");
                g.drawString(font, PcrBookUi.clip(font, sub, tw), tx, cell.y() + 16,
                        pSlot.isPresent() ? PcrBookUi.INK_BLUE : PcrBookUi.INK_SECONDARY, false);

                if (cell.height() >= 36) {
                    int cap = def == null ? 8 : Math.max(1, def.affection().tier3Threshold());
                    g.drawString(font, "♥ " + entry.affection() + "/" + cap, tx, cell.y() + 27,
                            PcrBookUi.INK_PINK, false);
                }
            }
        }

        // Right top: 5-slot Party Editor
        Box partyBox = layout.rosterPartyBox();
        PcrBookUi.drawCard(g, partyBox);
        g.drawString(font, Component.translatable(BookText.KEY_SECTION_PARTY).getString(),
                partyBox.x() + 5, partyBox.y() + 3, PcrBookUi.INK_PRIMARY, false);
        for (int slot = 0; slot < Party.SLOTS; slot++) {
            Box sb = layout.rosterPartySlot(slot);
            Optional<ResourceLocation> charOpt = ClientPartyCache.slot(slot);
            boolean active = charOpt.isPresent() && charOpt.get().equals(selected);
            boolean hovered = !active && sb.contains(mouseX, mouseY);
            PcrBookUi.drawSlot(g, sb, active, hovered);
            if (charOpt.isPresent()) {
                ResourceLocation id = charOpt.get();
                drawPortraitBox(g, new Box(sb.x() + 2, sb.y() + 2, sb.width() - 4, sb.height() - 4),
                        id, definitionOf(id), ClientRosterCache.entry(id).orElse(null), false);
            } else {
                String label = String.valueOf(slot + 1);
                g.drawString(font, label, sb.x() + (sb.width() - font.width(label)) / 2,
                        sb.y() + (sb.height() - font.lineHeight) / 2 + 1, PcrBookUi.INK_LOCKED, false);
            }
        }

        // Right bottom: Growth Card
        drawGrowthCard(g, layout.rosterGrowthBox(), selectedEntry(), true, -1, mouseX, mouseY);
    }

    // ------------------------------------------------------------------ Page 3: FEED (投喂料理)

    private void drawFeed(GuiGraphics g, int mouseX, int mouseY) {
        List<RosterSyncPayload.Entry> entries = ClientRosterCache.entries();
        Box strip = layout.feedCharStripBox();
        PcrBookUi.drawSubCard(g, strip);
        g.drawString(font, Component.translatable(BookText.KEY_FEED_PICK_CHAR).getString(),
                strip.x() + 6, strip.y() + 2, PcrBookUi.INK_PRIMARY, false);

        int visChars = layout.feedVisibleChars();
        for (int i = 0; i < visChars && feedCharOffset + i < entries.size(); i++) {
            RosterSyncPayload.Entry e = entries.get(feedCharOffset + i);
            Box chip = layout.feedCharChipBox(i);
            boolean active = e.id().equals(selected);
            boolean hovered = !active && chip.contains(mouseX, mouseY);
            PcrBookUi.drawSlot(g, chip, active, hovered);

            CharacterDef def = definitionOf(e.id());
            int iconSide = Math.max(16, chip.height() - 6);
            drawPortraitBox(g, new Box(chip.x() + 3, chip.y() + 3, iconSide, iconSide),
                    e.id(), def, e, true);
            int tx = chip.x() + 6 + iconSide;
            int tw = Math.max(12, chip.right() - tx - 3);
            g.drawString(font, PcrBookUi.clip(font, nameOf(def, e.id()), tw), tx, chip.y() + 4,
                    active ? PcrBookUi.INK_GOLD : PcrBookUi.INK_PRIMARY, false);
            int cap = def == null ? 8 : Math.max(1, def.affection().tier3Threshold());
            g.drawString(font, "♥" + e.affection() + "/" + cap, tx, chip.y() + 15, PcrBookUi.INK_PINK, false);
        }

        // Scan backpack dishes live & track hover for affection bar preview
        List<DishSlot> dishes = scanInventoryDishes();
        int maxDishOffset = Math.max(0, dishes.size() - layout.feedVisibleDishes());
        feedDishOffset = Math.max(0, Math.min(feedDishOffset, maxDishOffset));

        hoveredDishRow = -1;
        int previewGain = -1;
        for (int i = 0; i < layout.feedVisibleDishes() && feedDishOffset + i < dishes.size(); i++) {
            if (layout.feedDishRowBox(i).contains(mouseX, mouseY)) {
                hoveredDishRow = i;
                previewGain = dishes.get(feedDishOffset + i).gain();
                break;
            }
        }

        // Left: Target Character Growth Card (with live gold affection preview bar!)
        drawGrowthCard(g, layout.feedGrowthBox(), selectedEntry(), false, previewGain, mouseX, mouseY);

        // Right: Backpack Dish Pantry
        Box pantry = layout.feedPantryBox();
        PcrBookUi.drawCard(g, pantry);
        String pantryTitle = Component.translatable(BookText.KEY_FEED_PANTRY).getString();
        g.drawString(font, pantryTitle, pantry.x() + 6, pantry.y() + 4, PcrBookUi.INK_PRIMARY, false);

        RosterSyncPayload.Entry sel = selectedEntry();
        boolean selBlocked = sel == null || sel.fedToday() || isMaxed(sel, definitionOf(sel.id()));

        if (dishes.isEmpty()) {
            g.drawWordWrap(font, Component.translatable(BookText.KEY_FEED_NO_DISHES),
                    pantry.x() + 8, pantry.y() + 22, pantry.width() - 16, PcrBookUi.INK_SECONDARY);
            return;
        }
        int totalCount = dishes.stream().mapToInt(d -> d.stack().getCount()).sum();
        String countStr = "×" + totalCount;
        g.drawString(font, countStr, pantry.right() - font.width(countStr) - 6, pantry.y() + 4,
                PcrBookUi.INK_SECONDARY, false);

        for (int i = 0; i < layout.feedVisibleDishes() && feedDishOffset + i < dishes.size(); i++) {
            DishSlot dish = dishes.get(feedDishOffset + i);
            Box row = layout.feedDishRowBox(i);
            boolean hovered = !selBlocked && i == hoveredDishRow;
            PcrBookUi.drawSlot(g, row, hovered, hovered);

            // Real Minecraft 16x16 item icon
            int iy = row.y() + (row.height() - 16) / 2;
            g.renderItem(dish.stack(), row.x() + 4, iy);

            // Tier badge on the right
            String badgeText = dish.gain() >= 3 ? "♥♥♥ +3" : dish.gain() == 2 ? "♥♥ +2" : "♥ +1";
            int bBg = dish.gain() >= 3 ? 0xFFFFF3D1 : dish.gain() == 2 ? 0xFFFFE8F2 : 0xFFE6F4FF;
            int bBd = dish.gain() >= 3 ? 0xFFF0BD4D : dish.gain() == 2 ? 0xFFF39AC1 : 0xFF96CAF7;
            int bInk = dish.gain() >= 3 ? PcrBookUi.INK_GOLD : dish.gain() == 2 ? PcrBookUi.INK_PINK : PcrBookUi.INK_BLUE;
            int badgeW = font.width(badgeText) + 8;
            PcrBookUi.drawPillRight(g, font, row.right() - 4, row.y() + (row.height() - (font.lineHeight + 3)) / 2,
                    badgeText, bBg, bBd, bInk);

            // Dish name & count
            int tx = row.x() + 24;
            int maxW = Math.max(20, row.right() - badgeW - 8 - tx);
            String label = dish.displayName() + " ×" + dish.stack().getCount();
            g.drawString(font, PcrBookUi.clip(font, label, maxW), tx,
                    row.y() + (row.height() - font.lineHeight) / 2 + 1,
                    selBlocked ? PcrBookUi.INK_LOCKED : PcrBookUi.INK_PRIMARY, false);
        }
    }

    // ------------------------------------------------------------------ Shared Growth Card

    private void drawGrowthCard(GuiGraphics g, Box card, @Nullable RosterSyncPayload.Entry entry,
                                boolean showButtons, int previewGain, int mouseX, int mouseY) {
        PcrBookUi.drawCard(g, card);
        int pad = layout.compact() ? 5 : 7;
        if (entry == null) {
            g.drawWordWrap(font, Component.translatable(BookText.KEY_GROWTH_NONE),
                    card.x() + pad, card.y() + pad, card.width() - pad * 2, PcrBookUi.INK_SECONDARY);
            return;
        }
        CharacterDef def = definitionOf(entry.id());
        boolean maxed = isMaxed(entry, def);

        // Card header + daily CD status pill
        int y = card.y() + pad;
        String header = nameOf(def, entry.id()) + " · Lv." + entry.level();
        g.drawString(font, PcrBookUi.clip(font, header, card.width() - pad * 2 - 58),
                card.x() + pad, y + 2, PcrBookUi.INK_PRIMARY, false);

        if (maxed) {
            PcrBookUi.drawPillRight(g, font, card.right() - pad, y,
                    Component.translatable(BookText.KEY_FEED_STATUS_MAX).getString(),
                    0xFFFFF4D6, 0xFFF2C45A, PcrBookUi.INK_GOLD);
        } else if (entry.fedToday()) {
            PcrBookUi.drawPillRight(g, font, card.right() - pad, y,
                    Component.translatable(BookText.KEY_FEED_STATUS_DONE).getString(),
                    0xFFE7FAEF, 0xFF7AD9A2, PcrBookUi.INK_GREEN);
        } else {
            PcrBookUi.drawPillRight(g, font, card.right() - pad, y,
                    Component.translatable(BookText.KEY_FEED_STATUS_READY).getString(),
                    0xFFFFEAF4, 0xFFF79CC4, PcrBookUi.INK_PINK);
        }
        y += font.lineHeight + (layout.compact() ? 5 : 7);
        g.fill(card.x() + pad, y - 2, card.right() - pad, y - 1, 0xFFEFE7D8);

        // EXP row + sky-blue bar
        String expLabel = Component.translatable(BookText.KEY_GROWTH_EXP, entry.exp(), entry.expToNext()).getString();
        g.drawString(font, PcrBookUi.clip(font, expLabel, card.width() - pad * 2),
                card.x() + pad, y + 1, PcrBookUi.INK_BLUE, false);
        y += font.lineHeight + 2;
        int barH = layout.compact() ? 6 : 8;
        PcrBookUi.drawExpBar(g, new Box(card.x() + pad, y, card.width() - pad * 2, barH),
                GrowthFacts.expFraction(entry.exp(), entry.expToNext()));
        y += barH + (layout.compact() ? 5 : 7);

        // Affection row + sakura-pink bar (with hover preview when previewGain > 0)
        int cap = def == null ? 8 : Math.max(1, def.affection().tier3Threshold());
        int tier2 = def == null ? 3 : def.affection().tier2Threshold();
        boolean showPreview = previewGain > 0 && !entry.fedToday() && !maxed;
        int previewAff = showPreview ? Math.min(cap, entry.affection() + previewGain) : entry.affection();
        String affText = showPreview
                ? "♥ " + entry.affection() + " → " + previewAff + " / " + cap
                : Component.translatable(BookText.KEY_GROWTH_AFFECTION, entry.affection(), entry.tier()).getString()
                  + " (" + entry.affection() + "/" + cap + ")";
        g.drawString(font, PcrBookUi.clip(font, affText, card.width() - pad * 2),
                card.x() + pad, y, showPreview ? PcrBookUi.INK_GOLD : PcrBookUi.INK_PINK, false);
        y += font.lineHeight + 2;

        double affFrac = def == null ? 0.0 : GrowthFacts.affectionFraction(entry.affection(), def.affection());
        double prevFrac = def == null ? affFrac : GrowthFacts.affectionFraction(previewAff, def.affection());
        double tier2Frac = (tier2 > 0 && cap > 0) ? (double) tier2 / cap : 0.0;
        PcrBookUi.drawAffectionBar(g, new Box(card.x() + pad, y, card.width() - pad * 2, barH + 1),
                affFrac, prevFrac, tier2Frac);
        y += barH + (layout.compact() ? 5 : 7);

        // Next milestone hint
        OptionalInt next = def == null ? OptionalInt.empty()
                : GrowthFacts.nextTierThreshold(entry.affection(), def.affection());
        String milestone = next.isPresent()
                ? Component.translatable(BookText.KEY_GROWTH_NEXT, next.getAsInt()).getString()
                : Component.translatable(BookText.KEY_GROWTH_MAX).getString();
        g.drawString(font, PcrBookUi.clip(font, milestone, card.width() - pad * 2),
                card.x() + pad, y, PcrBookUi.INK_GOLD, false);
        y += font.lineHeight + 4;

        // Contextual tip on FEED mode when buttons are hidden
        if (!showButtons) {
            if (y + 18 <= card.bottom() - pad) {
                Box tipBox = new Box(card.x() + pad, y, card.width() - pad * 2, card.bottom() - pad - y);
                PcrBookUi.drawSubCard(g, tipBox);
                String tipKey = maxed ? BookText.KEY_FEED_TIP_MAX
                        : entry.fedToday() ? BookText.KEY_FEED_TIP_DONE : BookText.KEY_FEED_TIP_READY;
                g.drawWordWrap(font, Component.translatable(tipKey),
                        tipBox.x() + 5, tipBox.y() + 4, tipBox.width() - 10, PcrBookUi.INK_SECONDARY);
            }
            return;
        }

        // Action buttons: Sakura-Pink「♥ 投喂料理」+ Warm-Gold「✦ 技能详情」
        Box feedBtn = layout.growthFeedButton(card);
        Box skillBtn = layout.growthSkillButton(card);
        PcrBookUi.drawButton(g, font, feedBtn,
                Component.translatable(BookText.KEY_TAB_FEED).getString(),
                PcrBookUi.ButtonTone.PINK, feedBtn.contains(mouseX, mouseY));
        PcrBookUi.drawButton(g, font, skillBtn,
                Component.translatable(BookText.KEY_BOARD_SKILLS).getString(),
                PcrBookUi.ButtonTone.GOLD, skillBtn.contains(mouseX, mouseY));
    }

    // ------------------------------------------------------------------ Page 4: SKILL_DETAIL (技能详情)

    private void drawSkillDetail(GuiGraphics g, int mouseX, int mouseY) {
        Box sub = layout.skillSubHeaderBox();
        PcrBookUi.drawSubCard(g, sub);
        RosterSyncPayload.Entry entry = selectedEntry();
        CharacterDef def = entry == null ? null : definitionOf(entry.id());
        if (entry != null) {
            int side = sub.height() - 6;
            drawPortraitBox(g, new Box(sub.x() + 4, sub.y() + 3, side, side), entry.id(), def, entry, false);
            String title = nameOf(def, entry.id()) + " · "
                    + Component.translatable(BookText.KEY_SKILL_DETAIL_TITLE).getString();
            g.drawString(font, PcrBookUi.clip(font, title, sub.width() - side - 88),
                    sub.x() + 8 + side, sub.y() + (sub.height() - font.lineHeight) / 2 + 1,
                    PcrBookUi.INK_PRIMARY, false);
        }
        Box feedJump = layout.skillFeedJumpButton();
        PcrBookUi.drawButton(g, font, feedJump, Component.translatable(BookText.KEY_TAB_FEED).getString(),
                PcrBookUi.ButtonTone.PINK, feedJump.contains(mouseX, mouseY));

        Box area = layout.skillDetailArea();
        if (detailModel.isEmpty()) {
            PcrBookUi.drawCard(g, area);
            g.drawString(font, Component.translatable(BookText.KEY_SKILLS_EMPTY).getString(),
                    area.x() + 8, area.y() + 8, PcrBookUi.INK_SECONDARY, false);
            return;
        }
        SkillDetailLayout.Metrics metrics = layout.compact()
                ? SkillDetailLayout.Metrics.COMPACT
                : SkillDetailLayout.Metrics.COMFORTABLE;
        SkillDetailLayout.Grid baseGrid = SkillDetailLayout.grid(area, metrics, detailModel.columns());
        detailScroll = SkillDetailLayout.clampScroll(baseGrid.contentHeight(), area.height(), detailScroll);
        SkillDetailLayout.Grid view = baseGrid.scrolled(detailScroll);

        if (detailSelected >= 0) {
            drawSkillNumbers(g, area, metrics);
            return;
        }

        g.enableScissor(area.x(), area.y(), area.right(), area.bottom());
        for (int i = 0; i < detailModel.size(); i++) {
            Box cell = view.cell(i);
            SkillDetailModel.Entry se = detailModel.entry(i);
            if (cell == null || se == null) {
                continue;
            }
            boolean hovered = area.contains(mouseX, mouseY) && cell.contains(mouseX, mouseY);
            if (se.locked()) {
                PcrBookUi.drawSubCard(g, cell);
            } else {
                PcrBookUi.drawSlot(g, cell, false, hovered);
            }
            int ink = se.locked() ? PcrBookUi.INK_LOCKED
                    : se.ultimate() ? PcrBookUi.INK_GOLD : PcrBookUi.INK_PRIMARY;

            Box iconBox = view.nameIcon(i);
            if (iconBox.width() > 0) {
                drawSquarePicture(g, iconBox, SkillArt.drawable(SkillArt.pictureFor(se, portraitOf(selected))));
                if (se.locked()) {
                    g.fill(iconBox.x(), iconBox.y(), iconBox.right(), iconBox.bottom(), COLOR_LOCK_VEIL);
                }
            }
            Box nameBox = view.nameBox(i);
            String marker = se.markerKey().isEmpty() ? "" : Component.translatable(se.markerKey()).getString();
            int mw = marker.isEmpty() ? 0 : font.width(marker);
            boolean showMarker = mw > 0 && mw + 2 < nameBox.width();
            g.drawString(font, PcrBookUi.clip(font, se.name(),
                            showMarker ? nameBox.width() - mw - 2 : nameBox.width()),
                    nameBox.x(), nameBox.y(), ink, false);
            if (showMarker) {
                g.drawString(font, marker, nameBox.right() - mw, nameBox.y(),
                        se.locked() ? PcrBookUi.INK_LOCKED : PcrBookUi.INK_GREEN, false);
            }
            for (int row = 0; row < se.rows().size(); row++) {
                SkillDetailModel.Row content = se.rows().get(row);
                Box lb = view.effectLabel(i, row);
                Box tb = view.effectTier(i, row);
                if (lb == null || tb == null) {
                    break;
                }
                g.drawString(font, PcrBookUi.clip(font,
                                Component.translatable(content.labelKey()).getString(), lb.width()),
                        lb.x(), lb.y(), se.locked() ? PcrBookUi.INK_LOCKED : PcrBookUi.INK_PRIMARY, false);
                String tStr = content.tierText();
                if (!tStr.isEmpty() && font.width(tStr) < tb.width()) {
                    g.drawString(font, tStr, tb.right() - font.width(tStr), tb.y(),
                            se.locked() ? PcrBookUi.INK_LOCKED : PcrBookUi.INK_SECONDARY, false);
                }
            }
        }
        g.disableScissor();
    }

    private void drawSkillNumbers(GuiGraphics g, Box area, SkillDetailLayout.Metrics metrics) {
        SkillDetailModel.Entry entry = detailModel.entry(detailSelected);
        if (entry == null) {
            detailSelected = -1;
            return;
        }
        PcrBookUi.drawCard(g, area);
        g.enableScissor(area.x() + 2, area.y() + 2, area.right() - 2, area.bottom() - 2);
        int textW = Math.max(20, area.width() - 2 * metrics.popupPadding());
        List<SkillDetailModel.Line> lines = entry.wrappedPanel(textW, font::width, this::translated);
        int capacity = Math.max(1, SkillDetailLayout.visibleLines(area, metrics));
        int rowsPerPage = Math.max(1, capacity - 1);
        int pages = Math.max(1, (lines.size() + rowsPerPage - 1) / rowsPerPage);
        boolean paged = pages > 1;
        int rows = paged ? rowsPerPage : capacity;
        numbersPage = Math.max(0, Math.min(numbersPage, pages - 1));
        int from = numbersPage * rows;
        for (int line = 0; line < rows && from + line < lines.size(); line++) {
            SkillDetailModel.Line content = lines.get(from + line);
            Box lb = SkillDetailLayout.popupLine(area, metrics, line);
            int color = switch (content.kind()) {
                case NAME -> PcrBookUi.INK_GOLD;
                case EFFECT -> PcrBookUi.INK_BLUE;
                case NUMBER -> PcrBookUi.INK_PRIMARY;
            };
            g.drawString(font, PcrBookUi.clip(font, content.displayText(this::translated), lb.width()),
                    lb.x(), lb.y(), color, false);
        }
        if (paged) {
            Box pb = SkillDetailLayout.popupLine(area, metrics, rows);
            g.drawString(font, (numbersPage + 1) + " / " + pages, pb.x(), pb.y(), PcrBookUi.INK_SECONDARY, false);
        }
        g.disableScissor();
    }

    // ------------------------------------------------------------------ Page 5: FORGE (专属武器锻造)

    private void drawForge(GuiGraphics g, int mouseX, int mouseY) {
        Box strip = layout.forgeCharStripBox();
        PcrBookUi.drawSubCard(g, strip);
        g.drawString(font, Component.translatable(BookText.KEY_FORGE_PICK_CHAR).getString(),
                strip.x() + 6, strip.y() + 2, PcrBookUi.INK_SECONDARY, false);

        List<RosterSyncPayload.Entry> entries = ClientRosterCache.entries();
        int visible = layout.feedVisibleChars();
        for (int i = 0; i < visible && feedCharOffset + i < entries.size(); i++) {
            RosterSyncPayload.Entry e = entries.get(feedCharOffset + i);
            CharacterDef def = definitionOf(e.id());
            Box chip = layout.forgeCharChipBox(i);
            boolean isSel = e.id().equals(selected);
            boolean hover = chip.contains(mouseX, mouseY);
            PcrBookUi.drawSlot(g, chip, isSel, hover);

            int side = Math.min(chip.height() - 6, layout.compact() ? 18 : 22);
            Box faceBox = new Box(chip.x() + 3, chip.y() + (chip.height() - side) / 2, side, side);
            drawPortraitBox(g, faceBox, e.id(), def, e, false);

            int tx = faceBox.right() + 4;
            int tw = Math.max(10, chip.right() - tx - 3);
            g.drawString(font, PcrBookUi.clip(font, nameOf(def, e.id()), tw),
                    tx, chip.y() + 4, PcrBookUi.INK_PRIMARY, false);
            boolean unlocked = isMaxed(e, def);
            int cap = def == null ? 8 : Math.max(1, def.affection().tier3Threshold());
            String badge = unlocked ? "★ MAX" : "♥ " + e.affection() + "/" + cap;
            g.drawString(font, PcrBookUi.clip(font, badge, tw),
                    tx, chip.y() + 14, unlocked ? PcrBookUi.INK_GOLD : PcrBookUi.INK_SECONDARY, false);
        }

        Box left = layout.forgeWeaponCardBox();
        Box right = layout.forgeRecipeCardBox();
        PcrBookUi.drawCard(g, left);
        PcrBookUi.drawCard(g, right);

        RosterSyncPayload.Entry entry = selectedEntry();
        CharacterDef charDef = entry == null ? null : definitionOf(entry.id());
        Optional<WeaponDef> weaponOpt = entry == null ? Optional.empty() : AstrumApi.weaponForCharacter(entry.id());
        int pad = layout.compact() ? 5 : 7;

        if (entry == null || weaponOpt.isEmpty()) {
            g.drawWordWrap(font, Component.translatable(entry == null
                            ? BookText.KEY_GROWTH_NONE : BookText.KEY_FORGE_NO_WEAPON),
                    left.x() + pad, left.y() + pad, left.width() - pad * 2, PcrBookUi.INK_SECONDARY);
            return;
        }

        WeaponDef weapon = weaponOpt.get();
        boolean maxed = isMaxed(entry, charDef);

        int y = left.y() + pad;
        ItemStack previewStack = CharacterWeaponItem.createFor(entry.id());
        Box iconSlot = new Box(left.x() + pad, y, 24, 24);
        PcrBookUi.drawSlot(g, iconSlot, maxed, false);
        g.renderItem(previewStack, iconSlot.x() + 4, iconSlot.y() + 4);

        int textX = iconSlot.right() + 6;
        int textW = left.right() - pad - textX;
        g.drawString(font, PcrBookUi.clip(font, weapon.displayName(), textW),
                textX, y + 2, PcrBookUi.INK_PRIMARY, false);
        String styleKey = switch (weapon.style()) {
            case MAGIC -> CharacterWeaponItem.KEY_STYLE_MAGIC;
            case BOW -> CharacterWeaponItem.KEY_STYLE_BOW;
            case MELEE -> CharacterWeaponItem.KEY_STYLE_MELEE;
        };
        g.drawString(font, PcrBookUi.clip(font, Component.translatable(styleKey).getString(), textW),
                textX, y + 13, PcrBookUi.INK_BLUE, false);

        y = iconSlot.bottom() + 6;
        g.fill(left.x() + pad, y - 2, left.right() - pad, y - 1, 0xFFEFE7D8);

        WeaponDef.Stats st = weapon.stats();
        StringBuilder statLine = new StringBuilder();
        if (weapon.style() == WeaponDef.Style.MAGIC) {
            statLine.append("主动魔弹 ").append(String.format("%.1f", st.magicCastDamage()));
            if (st.magicAttack() > 0) {
                statLine.append(" · 魔攻 +").append(String.format("%.0f", st.magicAttack()));
            }
        } else {
            double passiveAtk = com.astrum.pcrd.impl.weapon.WeaponAttributeSync.passiveAttackBonus(st);
            statLine.append("物攻 +").append(String.format("%.1f", passiveAtk));
            if (weapon.style() == WeaponDef.Style.BOW) {
                statLine.append(" · 主动炎矢");
            }
        }
        if (st.critChance() > 0) {
            statLine.append(" · 暴击 +").append((int) Math.round(st.critChance() * 100)).append("%");
        }
        g.drawString(font, PcrBookUi.clip(font, statLine.toString(), left.width() - pad * 2),
                left.x() + pad, y + 1, PcrBookUi.INK_GOLD, false);
        y += font.lineHeight + 5;

        Box resBox = new Box(left.x() + pad, y, left.width() - pad * 2, Math.max(28, left.bottom() - pad - y));
        PcrBookUi.drawSubCard(g, resBox);
        g.drawString(font, Component.translatable(BookText.KEY_FORGE_RESONANCE).getString(),
                resBox.x() + 5, resBox.y() + 4, PcrBookUi.INK_GREEN, false);
        g.drawWordWrap(font, Component.literal(weapon.resonance().summary()),
                resBox.x() + 5, resBox.y() + 4 + font.lineHeight + 2,
                resBox.width() - 10, PcrBookUi.INK_PRIMARY);

        g.drawString(font, Component.translatable(BookText.KEY_FORGE_MATERIALS).getString(),
                right.x() + pad, right.y() + pad + 2, PcrBookUi.INK_PRIMARY, false);
        if (maxed) {
            PcrBookUi.drawPillRight(g, font, right.right() - pad, right.y() + pad,
                    Component.translatable(BookText.KEY_FORGE_UNLOCKED).getString(),
                    0xFFE7FAEF, 0xFF7AD9A2, PcrBookUi.INK_GREEN);
        } else {
            PcrBookUi.drawPillRight(g, font, right.right() - pad, right.y() + pad,
                    Component.translatable(BookText.KEY_FORGE_LOCKED).getString(),
                    0xFFFFF4D6, 0xFFF2C45A, PcrBookUi.INK_GOLD);
        }

        Minecraft mc = Minecraft.getInstance();
        Inventory inv = mc.player == null ? null : mc.player.getInventory();
        boolean creative = mc.player != null && mc.player.getAbilities().instabuild;
        boolean allMaterials = creative;
        if (!creative && inv != null) {
            allMaterials = WeaponForge.hasAllMaterials(weapon.recipe(),
                    id -> WeaponForge.countInInventory(inv, id));
        }

        List<WeaponDef.IngredientCost> recipe = weapon.recipe();
        for (int i = 0; i < recipe.size() && i < 4; i++) {
            WeaponDef.IngredientCost cost = recipe.get(i);
            Box row = layout.forgeMaterialRowBox(i);
            PcrBookUi.drawSubCard(g, row);
            Item item = BuiltInRegistries.ITEM.get(cost.item());
            ItemStack iconStack = item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
            if (!iconStack.isEmpty()) {
                g.renderItem(iconStack, row.x() + 2, row.y() + (row.height() - 16) / 2);
            }
            int have = inv == null ? 0 : WeaponForge.countInInventory(inv, cost.item());
            boolean enough = creative || have >= cost.count();
            String countStr = (creative ? "∞" : String.valueOf(have)) + "/" + cost.count();
            int cw = font.width(countStr);
            int nameX = row.x() + 21;
            int nameW = Math.max(10, row.right() - cw - 6 - nameX);
            String itemName = iconStack.isEmpty() ? cost.item().toString() : iconStack.getHoverName().getString();
            g.drawString(font, PcrBookUi.clip(font, itemName, nameW),
                    nameX, row.y() + (row.height() - font.lineHeight) / 2 + 1, PcrBookUi.INK_PRIMARY, false);
            g.drawString(font, countStr, row.right() - cw - 4,
                    row.y() + (row.height() - font.lineHeight) / 2 + 1,
                    enough ? PcrBookUi.INK_GREEN : 0xFFC03030, false);
        }

        Box forgeBtn = layout.forgeActionButton();
        boolean canClick = maxed && allMaterials;
        String btnLabel;
        if (!maxed) {
            int cap = charDef == null ? 8 : Math.max(1, charDef.affection().tier3Threshold());
            btnLabel = Component.translatable(BookText.KEY_FORGE_LOCKED_BTN, entry.affection(), cap).getString();
        } else {
            btnLabel = Component.translatable(BookText.KEY_FORGE_BTN).getString();
        }
        PcrBookUi.drawButton(g, font, forgeBtn, btnLabel,
                canClick ? PcrBookUi.ButtonTone.GOLD : PcrBookUi.ButtonTone.BLUE,
                canClick && forgeBtn.contains(mouseX, mouseY));
        if (!canClick) {
            g.fill(forgeBtn.x(), forgeBtn.y(), forgeBtn.right(), forgeBtn.bottom(), 0x55FFFFFF);
        }
    }

    // ------------------------------------------------------------------ Input Handling

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (layout.closeButton().contains(mouseX, mouseY)) {
            onClose();
            return true;
        }
        // Top 4-tab bookmark strip
        Mode[] modes = Mode.values();
        for (int i = 0; i < PcrBookLayout.TAB_COUNT; i++) {
            if (layout.tabBox(i).contains(mouseX, mouseY)) {
                switchMode(modes[i]);
                return true;
            }
        }
        if (ClientRosterCache.quarantined()) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        return switch (mode) {
            case BOARD -> clickBoard(mouseX, mouseY);
            case ROSTER -> clickRoster(mouseX, mouseY, button);
            case FEED -> clickFeed(mouseX, mouseY);
            case SKILL_DETAIL -> clickSkillDetail(mouseX, mouseY);
            case FORGE -> clickForge(mouseX, mouseY);
        };
    }

    private boolean clickBoard(double mouseX, double mouseY) {
        for (int slot = 0; slot < Party.SLOTS; slot++) {
            if (layout.boardPartySlot(slot).contains(mouseX, mouseY)) {
                Optional<ResourceLocation> id = ClientPartyCache.slot(slot);
                if (id.isPresent()) {
                    selected = id.get();
                } else {
                    switchMode(Mode.ROSTER);
                }
                return true;
            }
        }
        Box growth = layout.boardGrowthBox();
        if (layout.growthFeedButton(growth).contains(mouseX, mouseY)) {
            switchMode(Mode.FEED);
            return true;
        }
        if (layout.growthSkillButton(growth).contains(mouseX, mouseY)) {
            switchMode(Mode.SKILL_DETAIL);
            return true;
        }
        return false;
    }

    private boolean clickRoster(double mouseX, double mouseY, int button) {
        List<RosterSyncPayload.Entry> entries = ClientRosterCache.entries();
        int page = layout.rosterPageSize();
        for (int i = 0; i < page && rosterFirstIndex + i < entries.size(); i++) {
            if (layout.rosterCellBox(i).contains(mouseX, mouseY)) {
                selected = entries.get(rosterFirstIndex + i).id();
                return true;
            }
        }
        for (int slot = 0; slot < Party.SLOTS; slot++) {
            if (layout.rosterPartySlot(slot).contains(mouseX, mouseY)) {
                if (button == 1) {
                    sendEdit(new PartyEditPayload(slot, Optional.empty()));
                } else if (selected != null) {
                    Optional<ResourceLocation> cur = ClientPartyCache.slot(slot);
                    if (cur.isPresent() && cur.get().equals(selected)) {
                        sendEdit(new PartyEditPayload(slot, Optional.empty()));
                    } else {
                        sendEdit(new PartyEditPayload(slot, Optional.of(selected)));
                    }
                }
                return true;
            }
        }
        Box growth = layout.rosterGrowthBox();
        if (layout.growthFeedButton(growth).contains(mouseX, mouseY)) {
            switchMode(Mode.FEED);
            return true;
        }
        if (layout.growthSkillButton(growth).contains(mouseX, mouseY)) {
            switchMode(Mode.SKILL_DETAIL);
            return true;
        }
        return false;
    }

    private boolean clickFeed(double mouseX, double mouseY) {
        List<RosterSyncPayload.Entry> entries = ClientRosterCache.entries();
        for (int i = 0; i < layout.feedVisibleChars() && feedCharOffset + i < entries.size(); i++) {
            if (layout.feedCharChipBox(i).contains(mouseX, mouseY)) {
                selected = entries.get(feedCharOffset + i).id();
                return true;
            }
        }
        if (selected == null) {
            return false;
        }
        List<DishSlot> dishes = scanInventoryDishes();
        for (int i = 0; i < layout.feedVisibleDishes() && feedDishOffset + i < dishes.size(); i++) {
            if (layout.feedDishRowBox(i).contains(mouseX, mouseY)) {
                DishSlot chosen = dishes.get(feedDishOffset + i);
                sendFeed(new FeedDishPayload(selected, chosen.inventorySlot()));
                return true;
            }
        }
        return false;
    }

    private boolean clickSkillDetail(double mouseX, double mouseY) {
        if (layout.skillFeedJumpButton().contains(mouseX, mouseY)) {
            switchMode(Mode.FEED);
            return true;
        }
        if (detailSelected >= 0) {
            detailSelected = -1;
            numbersPage = 0;
            return true;
        }
        Box area = layout.skillDetailArea();
        if (!area.contains(mouseX, mouseY) || detailModel.isEmpty()) {
            return false;
        }
        SkillDetailLayout.Metrics metrics = layout.compact()
                ? SkillDetailLayout.Metrics.COMPACT
                : SkillDetailLayout.Metrics.COMFORTABLE;
        SkillDetailLayout.Grid baseGrid = SkillDetailLayout.grid(area, metrics, detailModel.columns());
        detailScroll = SkillDetailLayout.clampScroll(baseGrid.contentHeight(), area.height(), detailScroll);
        SkillDetailLayout.Grid view = baseGrid.scrolled(detailScroll);
        for (int i = 0; i < detailModel.size(); i++) {
            Box cell = view.cell(i);
            if (cell != null && cell.contains(mouseX, mouseY)) {
                detailSelected = i;
                numbersPage = 0;
                return true;
            }
        }
        return false;
    }

    private boolean clickForge(double mouseX, double mouseY) {
        List<RosterSyncPayload.Entry> entries = ClientRosterCache.entries();
        for (int i = 0; i < layout.feedVisibleChars() && feedCharOffset + i < entries.size(); i++) {
            if (layout.forgeCharChipBox(i).contains(mouseX, mouseY)) {
                selected = entries.get(feedCharOffset + i).id();
                return true;
            }
        }
        if (selected != null && layout.forgeActionButton().contains(mouseX, mouseY)) {
            sendForge(new ForgeWeaponPayload(selected));
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int dir = scrollY > 0 ? -1 : scrollY < 0 ? 1 : 0;
        if (dir == 0) {
            return false;
        }
        if (mode == Mode.ROSTER && layout.rosterGridBox().contains(mouseX, mouseY)) {
            rosterFirstIndex += dir * PcrBookLayout.ROSTER_COLS;
            clampScrolls();
            return true;
        }
        if (mode == Mode.FEED) {
            if (layout.feedCharStripBox().contains(mouseX, mouseY)) {
                feedCharOffset += dir;
                clampScrolls();
                return true;
            }
            if (layout.feedPantryBox().contains(mouseX, mouseY)) {
                feedDishOffset += dir;
                clampScrolls();
                return true;
            }
        }
        if (mode == Mode.FORGE && layout.forgeCharStripBox().contains(mouseX, mouseY)) {
            feedCharOffset += dir;
            clampScrolls();
            return true;
        }
        if (mode == Mode.SKILL_DETAIL) {
            if (detailSelected >= 0) {
                numbersPage = Math.max(0, numbersPage + dir);
                return true;
            }
            detailScroll = Math.max(0, detailScroll + dir * 16);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 256) { // Escape
            if (mode == Mode.SKILL_DETAIL && detailSelected >= 0) {
                detailSelected = -1;
                numbersPage = 0;
                return true;
            }
            Mode prev = mode.back();
            if (prev != null) {
                switchMode(prev);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ Helpers

    private void switchMode(Mode target) {
        this.mode = target;
        this.detailSelected = -1;
        this.numbersPage = 0;
        if (target == Mode.SKILL_DETAIL) {
            refreshSkillDetail();
        }
        clampScrolls();
    }

    private void refreshSkillDetail() {
        RosterSyncPayload.Entry entry = selectedEntry();
        CharacterDef def = entry == null ? null : definitionOf(entry.id());
        if (entry == null || def == null) {
            detailModel = SkillDetailModel.EMPTY;
            return;
        }
        detailModel = SkillDetailModel.of(def, entry.tier(), entry.level());
        detailScroll = 0;
    }

    private void ensureValidSelection() {
        if (selected != null && !ClientRosterCache.owns(selected)) {
            selected = null;
        }
        if (selected == null) {
            selected = TierAvatar.defaultSelection().orElse(null);
        }
    }

    private void clampScrolls() {
        int total = ClientRosterCache.size();
        int maxRoster = Math.max(0, total - layout.rosterPageSize());
        rosterFirstIndex = Math.max(0, Math.min(rosterFirstIndex, maxRoster));
        int maxFeedChars = Math.max(0, total - layout.feedVisibleChars());
        feedCharOffset = Math.max(0, Math.min(feedCharOffset, maxFeedChars));
    }

    private List<DishSlot> scanInventoryDishes() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return List.of();
        }
        Inventory inv = mc.player.getInventory();
        List<DishSlot> out = new ArrayList<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            int gain = Dishes.affectionGain(stack);
            if (gain > 0) {
                out.add(new DishSlot(i, stack, gain, stack.getHoverName().getString()));
            }
        }
        out.sort(Comparator.comparingInt(DishSlot::gain).reversed()
                .thenComparing(DishSlot::displayName));
        return out;
    }

    private void sendEdit(PartyEditPayload payload) {
        ClientBookFeedback.clear();
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        PacketDistributor.sendToServer(payload);
    }

    private void sendFeed(FeedDishPayload payload) {
        ClientBookFeedback.clear();
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        PacketDistributor.sendToServer(payload);
        Astrum.LOGGER.debug("astrum: character book requested feed slot {} -> {}",
                payload.inventorySlot(), payload.characterId());
    }

    private void sendForge(ForgeWeaponPayload payload) {
        ClientBookFeedback.clear();
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        PacketDistributor.sendToServer(payload);
    }

    private String formatForgeNotice(ClientBookFeedback.ForgeNotice n) {
        String charName = nameOf(definitionOf(n.characterId()), n.characterId());
        return switch (n.outcome()) {
            case SUCCESS -> Component.translatable(BookText.KEY_FORGE_OK, charName, n.weaponName()).getString();
            case MISSING_MATERIALS -> Component.translatable(BookText.KEY_FORGE_MISSING).getString();
            case NOT_MAX_AFFECTION -> Component.translatable(BookText.KEY_FORGE_NOT_MAX, charName).getString();
            case QUARANTINED -> Component.translatable(BookText.KEY_QUARANTINED).getString();
            default -> Component.translatable(BookText.KEY_FORGE_FAILED).getString();
        };
    }

    private String formatFeedNotice(ClientBookFeedback.FeedNotice n) {
        String charName = nameOf(definitionOf(n.characterId()), n.characterId());
        return switch (n.outcome()) {
            case FED -> Component.translatable(
                    n.tierUp() ? BookText.KEY_FEED_OK_TIERUP : BookText.KEY_FEED_OK,
                    charName, n.dishName(), n.affectionGain()).getString();
            case ALREADY_TODAY -> Component.translatable(BookText.KEY_FEED_ALREADY_TODAY, charName).getString();
            case ALREADY_FULL -> Component.translatable(BookText.KEY_FEED_ALREADY_FULL, charName).getString();
            case BOOK_UNREADABLE -> Component.translatable(BookText.KEY_QUARANTINED).getString();
            default -> Component.translatable(BookText.KEY_FEED_FAILED).getString();
        };
    }

    private void drawPortraitBox(GuiGraphics g, Box box, ResourceLocation id, @Nullable CharacterDef def,
                                 @Nullable RosterSyncPayload.Entry entry, boolean showStatusBadge) {
        g.fill(box.x() - 1, box.y() - 1, box.right() + 1, box.bottom() + 1, 0xFFFFFFFF);
        Optional<ResourceLocation> face = portraitOf(id).map(ArtFallback::resolve);
        if (face.isPresent()) {
            drawSquarePicture(g, box, face.get());
        } else {
            g.fillGradient(box.x(), box.y(), box.right(), box.bottom(), 0xFFFFE6B8, 0xFFF2B66D);
            String initial = nameOf(def, id).isEmpty() ? "?" : nameOf(def, id).substring(0, 1);
            g.drawString(font, initial, box.x() + (box.width() - font.width(initial)) / 2,
                    box.y() + (box.height() - font.lineHeight) / 2 + 1, PcrBookUi.INK_PRIMARY, false);
        }
        if (showStatusBadge && entry != null) {
            PcrBookUi.drawDailyStatusBadge(g, font, box.right(), box.y(),
                    isMaxed(entry, def), entry.fedToday());
        }
    }

    private void drawSquarePicture(GuiGraphics g, Box box, ResourceLocation texture) {
        if (box.width() <= 0 || box.height() <= 0) {
            return;
        }
        g.blit(texture, box.x(), box.y(), box.width(), box.height(), 0.0F, 0.0F,
                box.width(), box.height(), box.width(), box.height());
    }

    private @Nullable RosterSyncPayload.Entry selectedEntry() {
        return selected == null ? null : ClientRosterCache.entry(selected).orElse(null);
    }

    private static boolean isMaxed(RosterSyncPayload.Entry entry, @Nullable CharacterDef def) {
        if (def == null) {
            return entry.tier() >= GrowthFacts.MAX_TIER;
        }
        int cap = def.affection().tier3Threshold();
        return cap > 0 && entry.affection() >= cap;
    }

    private OptionalInt partySlotOf(ResourceLocation characterId) {
        for (int slot = 0; slot < Party.SLOTS; slot++) {
            if (ClientPartyCache.slot(slot).filter(characterId::equals).isPresent()) {
                return OptionalInt.of(slot);
            }
        }
        return OptionalInt.empty();
    }

    private static @Nullable CharacterDef definitionOf(ResourceLocation characterId) {
        return AstrumApi.characters().map(registry -> registry.get(characterId)).orElse(null);
    }

    private Optional<ResourceLocation> portraitOf(@Nullable ResourceLocation characterId) {
        return characterId == null ? Optional.empty()
                : TierAvatar.forPartySlot(definitionOf(characterId), characterId);
    }

    private static String nameOf(@Nullable CharacterDef def, ResourceLocation id) {
        return def == null ? id.toString() : def.displayName();
    }

    private long gameTime() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 0L : mc.level.getGameTime();
    }

    private String translated(String key) {
        return key == null || key.isEmpty() ? "" : Component.translatable(key).getString();
    }
}

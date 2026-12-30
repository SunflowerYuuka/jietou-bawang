package com.astrum.pcrd.impl.growth;

import com.astrum.pcrd.Astrum;
import com.astrum.pcrd.api.v1.AstrumApi;
import com.astrum.pcrd.api.v1.CharacterDef;
import com.astrum.pcrd.api.v1.CharacterProgress;
import com.astrum.pcrd.impl.attach.Attachments;
import com.astrum.pcrd.impl.attach.FedDishes;
import com.astrum.pcrd.impl.attach.Party;
import com.astrum.pcrd.impl.attach.Roster;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.ApiStatus;

/**
 * 送料理: one right-click with a dish raises the affection of the characters that are actually with the
 * player (spec §6.1, §6.2).
 *
 * <h2>Who is fed</h2>
 * The characters <b>in the party</b>, and only those the player owns and the running pack still
 * defines. That is the 养成 reading of §6.1 — affection is something you give the character you are
 * carrying, not a currency you spend on the whole book — and it needs no character selector, which is
 * what makes a plain right-click a complete interaction.
 *
 * <p>The player's own inventory is the only place the item can be: a slot that names someone the
 * roster does not own is skipped (the same ownership rule {@code CombatEvents} applies to hooks), a
 * character the loaded pack no longer defines is skipped, and a character already at the tier-3 cap is
 * skipped rather than being fed for nothing.
 *
 * <h2>The throttle</h2>
 * One dish per game-day per player, enforced by {@link FedDishes} on the player's own saved
 * attachment — keyed on the <b>dish</b>, not on
 * the character, which is what "每物品每天上限 1 次" says: four dishes today is four affection for the
 * whole party, not four per character.
 *
 * <p>The allowance is only spent when something would actually change. Checking the throttle first and
 * then discovering there is nobody to feed would burn the day's sugar for nothing, which a player would
 * read as a broken item.
 *
 * <h2>What this class does not do</h2>
 * No ticking, no persistence, no messages (the caller prints the {@link Outcome}) and no item
 * consumption: whether to shrink the stack is the event handler's business, because a creative-mode
 * player must not lose the item and that is a fact about the click, not about affection.
 */
@ApiStatus.Internal
public final class DishFeed {

    /** What one feeding attempt did, so the caller can speak about it and consume the item. */
    public enum Outcome {
        /** Ate the dish: at least one character gained affection. */
        FED,
        /** The held stack is not a dish. */
        NOT_A_DISH,
        /** This dish was already fed to this player today. */
        ALREADY_TODAY,
        /** Every character in the party is already at the last tier. */
        ALREADY_FULL,
        /** Nothing in the party: no slots filled, or none of them owned and known. */
        NOBODY_TO_FEED,
        /** The character book is unreadable, so affection cannot be written (spec §4.3). */
        BOOK_UNREADABLE
    }

    /**
     * What one feeding attempt did: the outcome, how many characters it touched, and how many affection
     * points each character gained.
     *
     * @param outcome       what happened
     * @param characters    how many characters gained affection; {@code 0} for every non-{@code FED}
     * @param affectionGain points granted per character ({@code 1..3}); {@code 0} for non-{@code FED}
     */
    public record Result(Outcome outcome, int characters, int affectionGain) {

        public Result(Outcome outcome, int characters) {
            this(outcome, characters, outcome == Outcome.FED ? Dishes.GAIN_TIER_1 : 0);
        }

        static Result of(Outcome outcome) {
            return new Result(outcome, 0, 0);
        }
    }

    private DishFeed() {
    }

    /**
     * Feeds {@code stack} to the party, if it is a dish and today's allowance for it is unspent.
     *
     * @param player   the player who right-clicked
     * @param stack    the held stack
     * @param gameDay  the world's current day number
     */
    public static Result feed(ServerPlayer player, ItemStack stack, long gameDay) {
        int gain = Dishes.affectionGain(stack);
        ResourceLocation dish = Dishes.idOf(stack);
        if (gain <= 0 || dish == null) {
            return Result.of(Outcome.NOT_A_DISH);   // the handler filters first; belt to its braces
        }
        Roster roster = player.getData(Attachments.ROSTER);
        if (roster.isQuarantined()) {
            Astrum.LOGGER.warn("astrum: growth: {} tried to feed {} with an unreadable character book — "
                    + "affection not written", player.getGameProfile().getName(), dish);
            return Result.of(Outcome.BOOK_UNREADABLE);
        }
        Optional<Registry<CharacterDef>> characters = AstrumApi.characters();
        if (characters.isEmpty()) {
            return Result.of(Outcome.NOBODY_TO_FEED);
        }
        Map<ResourceLocation, CharacterProgress> raised = affectionRaised(player, roster,
                characters.get(), dish, gain);
        if (raised == null) {
            return Result.of(Outcome.NOBODY_TO_FEED);
        }
        if (raised.isEmpty()) {
            return Result.of(Outcome.ALREADY_FULL);
        }
        // <b>The allowance lives in the player's saved attachment, not in a session table.</b> That is the
        // whole fix for 「同一游戏日重启服务器，会重置料理的每日额度」: the answer must survive a restart, and a
        // table owned by the listener cannot. Read-modify-write is safe because this runs on the server thread
        // for one player.
        FedDishes fed = player.getData(Attachments.FED_DISHES);
        if (!fed.allow(dish, gameDay)) {
            return Result.of(Outcome.ALREADY_TODAY);
        }
        player.setData(Attachments.FED_DISHES, fed);
        player.setData(Attachments.ROSTER, roster.withProgress(raised));
        Astrum.LOGGER.info("astrum: growth: {} fed {} (+{} affection) on day {} -> affection raised {}: {}",
                player.getGameProfile().getName(), dish, gain, gameDay, raised.size(), raised.keySet());
        return new Result(Outcome.FED, raised.size(), gain);
    }

    /**
     * {@return the new progress records a fed dish would write, an empty map when every party member is
     * already at the cap, or {@code null} when there is no reachable character in the party}
     *
     * <p>Pure with respect to the roster: it reads and computes, it never writes. That is what lets the
     * throttle be consulted only once a real change is known to exist.
     */
    private static Map<ResourceLocation, CharacterProgress> affectionRaised(ServerPlayer player,
            Roster roster, Registry<CharacterDef> registry, ResourceLocation dish, int gain) {
        Party party = player.getData(Attachments.PARTY);
        Map<ResourceLocation, CharacterProgress> raised = new LinkedHashMap<>();
        boolean anyKnown = false;
        for (var slot : party.slots()) {
            if (slot.isEmpty()) {
                continue;
            }
            ResourceLocation characterId = slot.get();
            CharacterProgress progress = roster.progressOf(characterId);
            CharacterDef def = registry.get(characterId);
            if (progress == null || def == null) {
                continue;   // equipped but not owned, or a character the pack no longer defines
            }
            anyKnown = true;
            int updated = AffectionKernel.clampAffection(progress.affection(), gain,
                    def.affection().tier3Threshold());
            // INFO, not DEBUG: the human's report was 「永远只说 1 名角色」, and that number is decided
            // right here. One line per party member says whether she was skipped (not owned, not defined,
            // already at the cap) or counted — which is the whole question, and DEBUG would be invisible
            // in a normal session.
            Astrum.LOGGER.info("astrum: growth: slot character {} affection {} -> {} (cap {}) — {}",
                    characterId, progress.affection(), updated, def.affection().tier3Threshold(),
                    updated != progress.affection() ? "RAISED" : "skipped, already at the cap");
            if (updated != progress.affection()) {
                raised.put(characterId,
                        new CharacterProgress(progress.level(), progress.exp(), updated));
            }
        }
        if (!anyKnown) {
            Astrum.LOGGER.info("astrum: growth: no owned, known character in the party of {} to feed {}",
                    player.getGameProfile().getName(), dish);
            return null;
        }
        return raised;
    }
}

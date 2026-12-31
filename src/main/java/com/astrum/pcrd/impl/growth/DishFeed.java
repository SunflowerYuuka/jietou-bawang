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
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.ApiStatus;

/**
 * 送料理: feeds a tagged dish to a chosen owned character inside the Character Book, raising only that
 * character's affection by the dish's tier (+1 / +2 / +3) under a per-character daily shared cooldown
 * (one dish of any kind per character per game day).
 */
@ApiStatus.Internal
public final class DishFeed {

    /** What one feeding attempt did, so the caller can speak about it and consume the item. */
    public enum Outcome {
        /** Ate the dish: the target character gained affection. */
        FED,
        /** The chosen stack is not a dish. */
        NOT_A_DISH,
        /** This character was already fed today (shared cooldown across all dishes). */
        ALREADY_TODAY,
        /** This character is already at the maximum affection tier. */
        ALREADY_FULL,
        /** No valid owned character was targeted. */
        NOBODY_TO_FEED,
        /** The character book is unreadable, so affection cannot be written. */
        BOOK_UNREADABLE
    }

    /**
     * Outcome of a feeding attempt.
     *
     * @param outcome       what happened
     * @param characters    how many characters gained affection ({@code 1} for {@code FED}, {@code 0} otherwise)
     * @param affectionGain actual affection points added ({@code 0} for non-{@code FED})
     * @param tierUp        whether this feeding crossed into tier 2 or tier 3
     */
    public record Result(Outcome outcome, int characters, int affectionGain, boolean tierUp) {

        public Result(Outcome outcome, int characters) {
            this(outcome, characters, outcome == Outcome.FED ? Dishes.GAIN_TIER_1 : 0, false);
        }

        public Result(Outcome outcome, int characters, int affectionGain) {
            this(outcome, characters, affectionGain, false);
        }

        static Result of(Outcome outcome) {
            return new Result(outcome, 0, 0, false);
        }
    }

    private DishFeed() {
    }

    /**
     * Feeds {@code stack} to one specific owned character (whether equipped in the party or on the bench).
     *
     * <p>Enforces the per-character shared daily cooldown ({@link FedDishes#allowCharacter}): each character
     * may receive at most one dish per game day across all dish types. Full-affection or invalid attempts
     * never spend the daily allowance or the dish.
     */
    public static Result feedCharacter(
            ServerPlayer player, ResourceLocation characterId, ItemStack stack, long gameDay) {
        int gain = Dishes.affectionGain(stack);
        ResourceLocation dish = Dishes.idOf(stack);
        if (gain <= 0 || dish == null) {
            return Result.of(Outcome.NOT_A_DISH);
        }
        if (characterId == null) {
            return Result.of(Outcome.NOBODY_TO_FEED);
        }
        Roster roster = player.getData(Attachments.ROSTER);
        if (roster.isQuarantined()) {
            Astrum.LOGGER.warn("astrum: growth: {} tried to feed {} to {} with an unreadable character book",
                    player.getGameProfile().getName(), dish, characterId);
            return Result.of(Outcome.BOOK_UNREADABLE);
        }
        Optional<Registry<CharacterDef>> characters = AstrumApi.characters();
        if (characters.isEmpty()) {
            return Result.of(Outcome.NOBODY_TO_FEED);
        }
        CharacterProgress progress = roster.progressOf(characterId);
        CharacterDef def = characters.get().get(characterId);
        if (progress == null || def == null) {
            return Result.of(Outcome.NOBODY_TO_FEED);
        }
        int cap = def.affection().tier3Threshold();
        int updated = AffectionKernel.clampAffection(progress.affection(), gain, cap);
        if (updated == progress.affection()) {
            return Result.of(Outcome.ALREADY_FULL);
        }
        FedDishes fed = player.getData(Attachments.FED_DISHES);
        if (!fed.allowCharacter(characterId, gameDay)) {
            return Result.of(Outcome.ALREADY_TODAY);
        }
        int beforeTier = GrowthFacts.tier(progress.affection(), def.affection());
        int afterTier = GrowthFacts.tier(updated, def.affection());
        int actualGain = updated - progress.affection();
        player.setData(Attachments.FED_DISHES, fed);
        player.setData(Attachments.ROSTER, roster.withProgress(Map.of(
                characterId, new CharacterProgress(progress.level(), progress.exp(), updated))));
        Astrum.LOGGER.info("astrum: growth: {} fed {} (+{} -> {}) to {} on day {} (tier {} -> {})",
                player.getGameProfile().getName(), dish, actualGain, updated, characterId, gameDay,
                beforeTier, afterTier);
        return new Result(Outcome.FED, 1, actualGain, afterTier > beforeTier);
    }

    /**
     * Legacy party-wide feed helper (retained for compatibility; in-game feeding uses
     * {@link #feedCharacter(ServerPlayer, ResourceLocation, ItemStack, long)} via the Character Book).
     */
    public static Result feed(ServerPlayer player, ItemStack stack, long gameDay) {
        int gain = Dishes.affectionGain(stack);
        ResourceLocation dish = Dishes.idOf(stack);
        if (gain <= 0 || dish == null) {
            return Result.of(Outcome.NOT_A_DISH);
        }
        Roster roster = player.getData(Attachments.ROSTER);
        if (roster.isQuarantined()) {
            return Result.of(Outcome.BOOK_UNREADABLE);
        }
        Optional<Registry<CharacterDef>> characters = AstrumApi.characters();
        if (characters.isEmpty()) {
            return Result.of(Outcome.NOBODY_TO_FEED);
        }
        Map<ResourceLocation, CharacterProgress> raised = affectionRaised(player, roster,
                characters.get(), gain);
        if (raised == null) {
            return Result.of(Outcome.NOBODY_TO_FEED);
        }
        if (raised.isEmpty()) {
            return Result.of(Outcome.ALREADY_FULL);
        }
        FedDishes fed = player.getData(Attachments.FED_DISHES);
        if (!fed.allow(dish, gameDay)) {
            return Result.of(Outcome.ALREADY_TODAY);
        }
        player.setData(Attachments.FED_DISHES, fed);
        player.setData(Attachments.ROSTER, roster.withProgress(raised));
        return new Result(Outcome.FED, raised.size(), gain, false);
    }

    private static Map<ResourceLocation, CharacterProgress> affectionRaised(ServerPlayer player,
            Roster roster, Registry<CharacterDef> registry, int gain) {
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
                continue;
            }
            anyKnown = true;
            int updated = AffectionKernel.clampAffection(progress.affection(), gain,
                    def.affection().tier3Threshold());
            if (updated != progress.affection()) {
                raised.put(characterId,
                        new CharacterProgress(progress.level(), progress.exp(), updated));
            }
        }
        return anyKnown ? raised : null;
    }
}

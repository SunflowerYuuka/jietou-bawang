package com.astrum.pcrd.impl.attach;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * Persisted daily feeding cooldown state per player ({@code Attachments.FED_DISHES}, {@code copyOnDeath()}).
 *
 * <h2>Per-character shared daily cooldown (current rule)</h2>
 * Each owned character may receive <b>one dish per game day</b>, regardless of which dish item was fed
 * ({@link #allowCharacter(ResourceLocation, long)} / {@link #alreadyFedCharacter(ResourceLocation, long)}).
 * Because there are only a bounded number of characters in a pack, the map never grows over elapsed days.
 *
 * <h2>Legacy per-dish records</h2>
 * {@code lastFed} is preserved in the codec so older saves upgrade without errors.
 */
@ApiStatus.Internal
public final class FedDishes {

    public static final Codec<FedDishes> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Entry.CODEC.listOf().optionalFieldOf("lastFed", List.of()).forGetter(FedDishes::entries),
            Entry.CODEC.listOf().optionalFieldOf("lastFedCharacter", List.of()).forGetter(FedDishes::characterEntries)
    ).apply(instance, FedDishes::fromEntries));

    /** One id (dish or character) and the last game day it was fed. */
    public record Entry(ResourceLocation dish, long day) {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("dish").forGetter(Entry::dish),
                Codec.LONG.fieldOf("day").forGetter(Entry::day)
        ).apply(instance, Entry::new));

        public Entry {
            Objects.requireNonNull(dish, "dish");
        }
    }

    /** Legacy dish → last fed day. */
    private final Map<ResourceLocation, Long> lastFed = new HashMap<>();

    /** Character → last fed day (all dishes share this character's 1/day cooldown). */
    private final Map<ResourceLocation, Long> lastFedCharacter = new HashMap<>();

    /** Monotonic in-memory mutation counter so {@code AstrumNetwork} can detect cooldown writes cheaply. */
    private int revision;

    public static FedDishes empty() {
        return new FedDishes();
    }

    private static FedDishes fromEntries(List<Entry> legacyEntries, List<Entry> characterEntries) {
        FedDishes dishes = new FedDishes();
        if (legacyEntries != null) {
            for (Entry entry : legacyEntries) {
                if (entry != null && entry.dish() != null) {
                    dishes.lastFed.put(entry.dish(), entry.day());
                }
            }
        }
        if (characterEntries != null) {
            for (Entry entry : characterEntries) {
                if (entry != null && entry.dish() != null) {
                    dishes.lastFedCharacter.put(entry.dish(), entry.day());
                }
            }
        }
        return dishes;
    }

    /** {@return legacy per-dish entries in stable order} */
    public List<Entry> entries() {
        return sortedEntries(lastFed);
    }

    /** {@return per-character fed-day entries in stable order} */
    public List<Entry> characterEntries() {
        return sortedEntries(lastFedCharacter);
    }

    private static List<Entry> sortedEntries(Map<ResourceLocation, Long> map) {
        return map.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(ResourceLocation::toString)))
                .map(entry -> new Entry(entry.getKey(), entry.getValue()))
                .toList();
    }

    /**
     * Per-character shared cooldown: returns {@code true} and records {@code day} when {@code characterId}
     * has not yet been fed any dish on {@code day}; returns {@code false} if already fed today.
     */
    public boolean allowCharacter(ResourceLocation characterId, long day) {
        if (characterId == null) {
            return false;
        }
        Long previous = lastFedCharacter.get(characterId);
        if (previous != null && previous == day) {
            return false;
        }
        lastFedCharacter.put(characterId, day);
        revision++;
        return true;
    }

    /** {@return true when {@code characterId} has already been fed any dish on {@code day}} */
    public boolean alreadyFedCharacter(ResourceLocation characterId, long day) {
        Long previous = characterId == null ? null : lastFedCharacter.get(characterId);
        return previous != null && previous == day;
    }

    /** {@return in-memory mutation counter incremented whenever an allowance is consumed} */
    public int revision() {
        return revision;
    }

    /** Legacy per-dish allowance check (retained for compatibility with existing unit tests). */
    public boolean allow(ResourceLocation dish, long day) {
        if (dish == null) {
            return false;
        }
        Long previous = lastFed.get(dish);
        if (previous != null && previous == day) {
            return false;
        }
        lastFed.put(dish, day);
        revision++;
        return true;
    }

    /** Legacy per-dish query (retained for compatibility with existing unit tests). */
    public boolean alreadyFed(ResourceLocation dish, long day) {
        Long previous = dish == null ? null : lastFed.get(dish);
        return previous != null && previous == day;
    }

    public int size() {
        return lastFed.size();
    }

    public int characterSize() {
        return lastFedCharacter.size();
    }

    public void clear() {
        lastFed.clear();
        lastFedCharacter.clear();
        revision++;
    }
}

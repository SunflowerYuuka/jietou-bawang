package com.astrum.pcrd.impl.growth;

import com.astrum.pcrd.impl.InternalIds;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * The 料理 a player can feed a character (spec §6.1: 送料理).
 *
 * <h2>Built-in dish + datapack item tags</h2>
 * Standalone Astrum ships one dedicated dish ({@code astrum:rice_bowl}, +1 affection). Modpacks and
 * datapacks can make any food or custom item feedable — with tiered affection gains — by adding it to
 * the item tags under {@code data/astrum/tags/item/}:
 *
 * <ul>
 *   <li>{@link #TAG_TIER_1} ({@code #astrum:affection_dishes_1}) — +1 affection (ships with {@code astrum:rice_bowl});</li>
 *   <li>{@link #TAG_TIER_2} ({@code #astrum:affection_dishes_2}) — +2 affection (mid-tier cooked meals);</li>
 *   <li>{@link #TAG_TIER_3} ({@code #astrum:affection_dishes_3}) — +3 affection (feast / top-tier dishes);</li>
 *   <li>{@link #TAG_DISHES} ({@code #astrum:dishes}) — umbrella tag combining the three tiers; an item added
 *       directly here defaults to +1 affection.</li>
 * </ul>
 *
 * <p>When an item appears in more than one tier tag, the highest tier wins ({@code 3 > 2 > 1}). The built-in
 * {@link #DISHES} set stays as a zero-tag fallback so {@code astrum:rice_bowl} remains feedable even when
 * tags are unavailable (e.g. unit tests or a minimal pack).
 */
@ApiStatus.Internal
public final class Dishes {

    /** Affection points granted by each dish tier. */
    public static final int GAIN_TIER_1 = 1;
    public static final int GAIN_TIER_2 = 2;
    public static final int GAIN_TIER_3 = 3;

    /** Item tag for +1 affection dishes ({@code #astrum:affection_dishes_1}). */
    public static final TagKey<Item> TAG_TIER_1 =
            TagKey.create(Registries.ITEM, InternalIds.id("affection_dishes_1"));

    /** Item tag for +2 affection dishes ({@code #astrum:affection_dishes_2}). */
    public static final TagKey<Item> TAG_TIER_2 =
            TagKey.create(Registries.ITEM, InternalIds.id("affection_dishes_2"));

    /** Item tag for +3 affection dishes ({@code #astrum:affection_dishes_3}). */
    public static final TagKey<Item> TAG_TIER_3 =
            TagKey.create(Registries.ITEM, InternalIds.id("affection_dishes_3"));

    /** Umbrella item tag for any feedable dish ({@code #astrum:dishes}); direct entries grant +1. */
    public static final TagKey<Item> TAG_DISHES =
            TagKey.create(Registries.ITEM, InternalIds.id("dishes"));

    /** The built-in 料理 that raises affection: the rice bowl. */
    public static final Set<ResourceLocation> DISHES = Set.of(InternalIds.id("rice_bowl"));

    /**
     * The item id of the rice bowl, as a constant the item registration can also use.
     *
     * <p>Spelled here so the registration and the dish list cannot disagree: {@code AstrumItems} registers
     * {@code rice_bowl} and this set names {@code astrum:rice_bowl}, and {@code DishesTest} asserts the two
     * are the same string, which is the one link a unit test can check without a registry.
     */
    public static final ResourceLocation RICE_BOWL = InternalIds.id("rice_bowl");

    /**
     * The rice bowl's item name, {@code item.astrum.rice_bowl}.
     *
     * <p>Held here rather than in {@code GrowthText} (which is about sentences) because it is the
     * <em>item's</em> name, and the item lives in another package that must not be imported by the growth
     * kernels. {@code LangParityTest} reads this constant, so a rename that forgets the lang files fails a
     * test instead of showing a raw key in the inventory.
     */
    public static final String DISH_NAME_KEY = "item.astrum.rice_bowl";

    private Dishes() {
    }

    /**
     * {@return whether {@code id} names a built-in dish}
     *
     * @param id the item id to test; {@code null} is not a dish
     */
    public static boolean isDishId(@Nullable ResourceLocation id) {
        return id != null && DISHES.contains(id);
    }

    /**
     * {@return the item id of {@code stack}, or {@code null} when it has none}
     *
     * <p>{@code BuiltInRegistries.ITEM.getKey} answers {@code null} for an item that was never registered
     * (a stack built by a hand-crafted test, a detached datapack object), which is why the callers treat
     * {@code null} as "not a dish" instead of letting it become an empty id.
     *
     * @param stack the held stack; {@code null} or empty is not a dish
     */
    public static @Nullable ResourceLocation idOf(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem());
    }

    /**
     * Pure tier-priority rule: resolves how much affection a dish grants from its tag memberships and
     * built-in id fallback. Highest tier wins ({@code 3 > 2 > 1}); {@code 0} means not a dish.
     */
    public static int affectionGainFor(boolean inTier3, boolean inTier2, boolean inTier1,
            boolean inAnyDishTag, @Nullable ResourceLocation id) {
        if (inTier3) {
            return GAIN_TIER_3;
        }
        if (inTier2) {
            return GAIN_TIER_2;
        }
        if (inTier1 || inAnyDishTag || isDishId(id)) {
            return GAIN_TIER_1;
        }
        return 0;
    }

    /**
     * {@return how much affection {@code stack} grants when fed, or {@code 0} if it is not a dish}
     *
     * <p>Single source of truth for both "is this a dish?" and "how many points does it grant?".
     *
     * @param stack the held stack; {@code null} or empty yields {@code 0}
     */
    public static int affectionGain(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        return affectionGainFor(
                stack.is(TAG_TIER_3),
                stack.is(TAG_TIER_2),
                stack.is(TAG_TIER_1),
                stack.is(TAG_DISHES),
                idOf(stack));
    }

    /**
     * {@return whether {@code stack} is a dish this build can feed}
     *
     * @param stack the held stack
     */
    public static boolean isDish(@Nullable ItemStack stack) {
        return affectionGain(stack) > 0;
    }
}

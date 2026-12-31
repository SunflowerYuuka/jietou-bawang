package com.astrum.pcrd.impl.world;

import com.astrum.pcrd.Astrum;
import com.astrum.pcrd.impl.item.AstrumDataComponents;
import com.astrum.pcrd.impl.item.AstrumItems;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Shapeless special recipe: {@code bound astrum:home_stone + minecraft:emerald} → a cloned
 * {@code astrum:home_stone} bound to the exact same Guildhouse island, while leaving the original
 * stone unconsumed in the crafting grid.
 */
@ApiStatus.Internal
public final class HomeStoneCloneRecipe extends CustomRecipe {

    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, Astrum.MOD_ID);

    public static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<HomeStoneCloneRecipe>> SERIALIZER =
            RECIPE_SERIALIZERS.register("home_stone_clone",
                    () -> new SimpleCraftingRecipeSerializer<>(HomeStoneCloneRecipe::new));

    public HomeStoneCloneRecipe(CraftingBookCategory category) {
        super(category);
    }

    public static void register(IEventBus modBus) {
        RECIPE_SERIALIZERS.register(modBus);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return findBoundStone(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack source = findBoundStone(input);
        if (source == null) {
            return ItemStack.EMPTY;
        }
        return source.copyWithCount(1);
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.is(AstrumItems.HOME_STONE.get())
                    && stack.get(AstrumDataComponents.HOME_BINDING.get()) != null) {
                remaining.set(i, stack.copyWithCount(1));
            }
        }
        return remaining;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER.get();
    }

    /**
     * Pure helper: returns the single bound Home Stone when the grid contains exactly one bound
     * {@code astrum:home_stone} and one {@code minecraft:emerald} (and nothing else), else {@code null}.
     */
    static @Nullable ItemStack findBoundStone(CraftingInput input) {
        ItemStack boundStone = null;
        int emeralds = 0;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.is(AstrumItems.HOME_STONE.get())) {
                if (boundStone != null) {
                    return null;
                }
                if (stack.get(AstrumDataComponents.HOME_BINDING.get()) == null) {
                    return null;
                }
                boundStone = stack;
            } else if (stack.is(Items.EMERALD)) {
                emeralds++;
                if (emeralds > 1) {
                    return null;
                }
            } else {
                return null;
            }
        }
        return (boundStone != null && emeralds == 1) ? boundStone : null;
    }
}

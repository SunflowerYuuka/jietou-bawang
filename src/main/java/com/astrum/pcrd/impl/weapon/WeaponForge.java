package com.astrum.pcrd.impl.weapon;

import com.astrum.pcrd.api.v1.AstrumApi;
import com.astrum.pcrd.api.v1.CharacterDef;
import com.astrum.pcrd.api.v1.WeaponDef;
import com.astrum.pcrd.impl.attach.Attachments;
import com.astrum.pcrd.impl.attach.Roster;
import com.astrum.pcrd.impl.item.CharacterWeaponItem;
import com.astrum.pcrd.impl.ub.UbService;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.ApiStatus;

/**
 * Server-authoritative forging kernel for character signature weapons inside the Character Book.
 *
 * <p>Requires the character to be owned and at <b>max affection (tier 3)</b> before her weapon can be
 * forged, and consumes the recipe's survival materials atomically (creative mode bypasses material
 * consumption while still enforcing the affection check unless desired—here creative also allows testing
 * materials freely once max affection is reached).
 */
@ApiStatus.Internal
public final class WeaponForge {

    public enum Outcome {
        SUCCESS,
        QUARANTINED,
        UNKNOWN_CHARACTER,
        NOT_OWNED,
        NOT_MAX_AFFECTION,
        NO_WEAPON_DEFINED,
        MISSING_MATERIALS
    }

    public record Result(Outcome outcome, ResourceLocation characterId, String weaponName) {
        public boolean success() {
            return outcome == Outcome.SUCCESS;
        }
    }

    private WeaponForge() {
    }

    /**
     * Pure material availability check, testable offline without a player or registry.
     */
    public static boolean hasAllMaterials(List<WeaponDef.IngredientCost> recipe,
            Function<ResourceLocation, Integer> ownedCounts) {
        if (recipe == null || recipe.isEmpty()) {
            return true;
        }
        for (WeaponDef.IngredientCost cost : recipe) {
            if (cost == null || cost.item() == null) {
                continue;
            }
            int have = ownedCounts.apply(cost.item());
            if (have < cost.count()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Counts how many items matching {@code itemId} are currently in {@code inventory}.
     */
    public static int countInInventory(Inventory inventory, ResourceLocation itemId) {
        if (inventory == null || itemId == null) {
            return 0;
        }
        Item item = BuiltInRegistries.ITEM.get(itemId);
        if (item == Items.AIR) {
            return 0;
        }
        int total = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty() && stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /**
     * Attempts to forge {@code characterId}'s signature weapon for {@code player}.
     */
    public static Result tryForge(ServerPlayer player, ResourceLocation characterId) {
        if (player == null || characterId == null) {
            return new Result(Outcome.UNKNOWN_CHARACTER, characterId, "");
        }
        Roster roster = player.getData(Attachments.ROSTER);
        if (roster.isQuarantined()) {
            return new Result(Outcome.QUARANTINED, characterId, "");
        }
        Optional<Registry<CharacterDef>> chars = AstrumApi.characters();
        CharacterDef charDef = chars.map(r -> r.get(characterId)).orElse(null);
        if (charDef == null) {
            return new Result(Outcome.UNKNOWN_CHARACTER, characterId, "");
        }
        if (roster.progressOf(characterId) == null) {
            return new Result(Outcome.NOT_OWNED, characterId, "");
        }
        if (!UbService.atTier3(player, characterId, charDef)) {
            return new Result(Outcome.NOT_MAX_AFFECTION, characterId, "");
        }
        Optional<WeaponDef> weaponOpt = AstrumApi.weaponForCharacter(characterId);
        if (weaponOpt.isEmpty()) {
            return new Result(Outcome.NO_WEAPON_DEFINED, characterId, "");
        }
        WeaponDef weapon = weaponOpt.get();
        Inventory inv = player.getInventory();
        boolean creative = player.getAbilities().instabuild;
        if (!creative && !hasAllMaterials(weapon.recipe(), id -> countInInventory(inv, id))) {
            return new Result(Outcome.MISSING_MATERIALS, characterId, weapon.displayName());
        }
        if (!creative) {
            consumeMaterials(inv, weapon.recipe());
        }
        ItemStack forged = CharacterWeaponItem.createFor(characterId);
        if (!inv.add(forged)) {
            player.drop(forged, false);
        }
        player.inventoryMenu.broadcastChanges();
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.7F, 1.25F);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.35F);
        return new Result(Outcome.SUCCESS, characterId, weapon.displayName());
    }

    private static void consumeMaterials(Inventory inventory, List<WeaponDef.IngredientCost> recipe) {
        for (WeaponDef.IngredientCost cost : recipe) {
            Item item = BuiltInRegistries.ITEM.get(cost.item());
            if (item == Items.AIR) {
                continue;
            }
            int remaining = cost.count();
            for (int slot = 0; slot < inventory.getContainerSize() && remaining > 0; slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (!stack.isEmpty() && stack.is(item)) {
                    int take = Math.min(remaining, stack.getCount());
                    stack.shrink(take);
                    remaining -= take;
                }
            }
        }
    }
}

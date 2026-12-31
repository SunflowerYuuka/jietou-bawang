package com.astrum.pcrd.impl.world;

import java.util.Collection;
import java.util.UUID;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Pure access-control rule for Guildhouse islands.
 *
 * <p>Who may break/place blocks and open private storage on an island:
 * <ol>
 *   <li>Server operators ({@code opLevel >= 2});</li>
 *   <li>The island's owner;</li>
 *   <li>Any player carrying a cloned {@code astrum:home_stone} bound to that island ("发钥匙即同居").</li>
 * </ol>
 * Visitors without a matching key can still walk around, open doors/buttons, and use portal monuments,
 * but cannot grief blocks or loot chests.
 */
@ApiStatus.Internal
public final class IslandAccessRule {

    public static final int OPERATOR_LEVEL = 2;

    private IslandAccessRule() {
    }

    /**
     * {@return true when the player is allowed to modify blocks or access private storage at {@code islandId}}
     *
     * @param islandId          island resolved by {@link AstrumDimensions#islandIdAt(int, int)}, or {@code -1}
     * @param ownerUuid         recorded owner of {@code islandId}, or {@code null} if unclaimed
     * @param actorUuid         the player attempting the action
     * @param opLevel           the player's operator permission level
     * @param carriedBindings   all {@link HomeStoneBinding} components currently carried in the player's inventory
     */
    public static boolean canModifyIsland(
            int islandId,
            @Nullable UUID ownerUuid,
            UUID actorUuid,
            int opLevel,
            Collection<HomeStoneBinding> carriedBindings) {
        if (opLevel >= OPERATOR_LEVEL) {
            return true;
        }
        // Outside any allocated island's protected territory: disallow building into open void only if
        // an island owns the plot; unclaimed void stays unrestricted for admins/unclaimed areas.
        if (islandId < 0 || ownerUuid == null) {
            return false;
        }
        if (ownerUuid.equals(actorUuid)) {
            return true;
        }
        if (carriedBindings != null) {
            for (HomeStoneBinding binding : carriedBindings) {
                if (binding != null && binding.islandId() == islandId) {
                    return true;
                }
            }
        }
        return false;
    }
}

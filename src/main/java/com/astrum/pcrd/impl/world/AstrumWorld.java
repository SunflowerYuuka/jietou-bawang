package com.astrum.pcrd.impl.world;

import net.neoforged.bus.api.IEventBus;
import org.jetbrains.annotations.ApiStatus;

/**
 * Single subsystem wiring entry point for Astrum's Guildhouse & Clan Battle world features.
 */
@ApiStatus.Internal
public final class AstrumWorld {

    private AstrumWorld() {
    }

    public static void register(IEventBus modBus) {
        HomeStoneCloneRecipe.register(modBus);
        TeleportChannelManager.register();
        GuildhouseProtection.register();
        ClanBattleArenaGuard.register();
        WorldCommands.register();
    }
}

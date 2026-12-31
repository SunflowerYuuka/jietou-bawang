package com.astrum.pcrd.impl.world;

import com.astrum.pcrd.impl.item.HomeStoneItem;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.jetbrains.annotations.ApiStatus;

/**
 * Public travel commands ({@code /guildhouse}, {@code /overworld}, {@code /clanbattle},
 * {@code /visit <player>}) and operator rebuild helper ({@code /pcr_rebuild}).
 *
 * <p>Every player travel command goes through {@link TeleportChannelManager} so the stationary
 * warmup anti-dodge rule applies uniformly everywhere.
 */
@ApiStatus.Internal
public final class WorldCommands {

    private WorldCommands() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(WorldCommands::onRegisterCommands);
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        var dispatcher = event.getDispatcher();

        dispatcher.register(Commands.literal("guildhouse")
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    TeleportChannelManager.requestOwnGuildhouse(player);
                    return 1;
                }));

        dispatcher.register(Commands.literal("overworld")
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    TeleportChannelManager.requestOverworld(player);
                    return 1;
                }));

        dispatcher.register(Commands.literal("clanbattle")
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    TeleportChannelManager.requestClanBattle(player);
                    return 1;
                }));

        dispatcher.register(Commands.literal("visit")
                .then(Commands.argument("player", StringArgumentType.word())
                        .executes(ctx -> {
                            ServerPlayer visitor = ctx.getSource().getPlayerOrException();
                            String target = StringArgumentType.getString(ctx, "player");
                            TeleportChannelManager.requestVisitGuildhouse(visitor, target);
                            return 1;
                        })));

        dispatcher.register(Commands.literal("pcr_rebuild")
                .requires(src -> src.hasPermission(2))
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    var server = player.server;
                    GuildhouseSavedData.IslandRecord island = GuildhouseSavedData.get(server)
                            .getOrAllocateIsland(player.getUUID(), player.getGameProfile().getName());
                    GuildhouseBuilder.ensureIslandBuilt(server, island, true);
                    GuildhouseBuilder.ensureClanBattleBuilt(server, true);
                    FtbChunksCompat.ensureIslandClaimed(server, player, island);
                    var stone = HomeStoneItem.createBound(island.toBinding());
                    if (!player.getInventory().add(stone)) {
                        player.drop(stone, false);
                    }
                    player.sendSystemMessage(Component.literal(
                            "已原地重建你的公会之家（#" + island.islandId()
                                    + "）与公会战战场，并补发绑定「公会之家归乡石」！")
                            .withColor(0x55FF55));
                    return 1;
                }));
    }
}

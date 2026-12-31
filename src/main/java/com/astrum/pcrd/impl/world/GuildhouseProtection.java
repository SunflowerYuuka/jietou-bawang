package com.astrum.pcrd.impl.world;

import com.astrum.pcrd.impl.config.ServerConfig;
import com.astrum.pcrd.impl.item.AstrumDataComponents;
import com.astrum.pcrd.impl.item.AstrumItems;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.jetbrains.annotations.ApiStatus;

/**
 * Built-in protection & multiplayer sleep handling for the Guildhouse dimension:
 * <ul>
 *   <li>Anti-explosion: blocks inside {@link AstrumDimensions#GUILDHOUSE} are never destroyed by explosions;</li>
 *   <li>Anti-mob-griefing: mobs cannot break/pick up/trample blocks in Guildhouse;</li>
 *   <li>Per-island ownership & keyholder access: only the owner, an operator, or a player carrying a
 *       cloned {@code astrum:home_stone} bound to that island may break/place blocks or open storage;</li>
 *   <li>Multiplayer sleep day-advance: sets {@code playersSleepingPercentage = 1} when still at vanilla
 *       default (100) and forwards Guildhouse sleep completion to Overworld {@code dayTime} so daily
 *       affection feeding refreshes reliably in multiplayer.</li>
 * </ul>
 */
@ApiStatus.Internal
public final class GuildhouseProtection {

    private GuildhouseProtection() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(GuildhouseProtection::onExplosionDetonate);
        NeoForge.EVENT_BUS.addListener(GuildhouseProtection::onMobGriefing);
        NeoForge.EVENT_BUS.addListener(GuildhouseProtection::onBlockBreak);
        NeoForge.EVENT_BUS.addListener(GuildhouseProtection::onBlockPlace);
        NeoForge.EVENT_BUS.addListener(GuildhouseProtection::onRightClickContainer);
        NeoForge.EVENT_BUS.addListener(GuildhouseProtection::onServerStarted);
        NeoForge.EVENT_BUS.addListener(GuildhouseProtection::onSleepFinished);
    }

    private static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!ServerConfig.WORLD.guildhouseProtection.get()) {
            return;
        }
        if (event.getLevel().dimension().equals(AstrumDimensions.GUILDHOUSE)) {
            event.getAffectedBlocks().clear();
        }
    }

    private static void onMobGriefing(EntityMobGriefingEvent event) {
        if (!ServerConfig.WORLD.guildhouseProtection.get()) {
            return;
        }
        if (event.getEntity() != null
                && event.getEntity().level().dimension().equals(AstrumDimensions.GUILDHOUSE)) {
            event.setCanGrief(false);
        }
    }

    private static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !level.dimension().equals(AstrumDimensions.GUILDHOUSE)
                || !ServerConfig.WORLD.guildhouseProtection.get()) {
            return;
        }
        Player player = event.getPlayer();
        if (player instanceof ServerPlayer serverPlayer && !canModify(level, serverPlayer, event.getPos())) {
            event.setCanceled(true);
            denyNotice(serverPlayer);
        }
    }

    private static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !level.dimension().equals(AstrumDimensions.GUILDHOUSE)
                || !ServerConfig.WORLD.guildhouseProtection.get()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer serverPlayer
                && !canModify(level, serverPlayer, event.getPos())) {
            event.setCanceled(true);
            denyNotice(serverPlayer);
        }
    }

    private static void onRightClickContainer(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !level.dimension().equals(AstrumDimensions.GUILDHOUSE)
                || !ServerConfig.WORLD.guildhouseProtection.get()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer serverPlayer)) {
            return;
        }
        // Only guard container blocks (chests, barrels, cabinets, smokers, cooking pots, etc.)
        // so visitors can still open doors, press buttons, and click portal monuments.
        BlockEntity be = level.getBlockEntity(event.getPos());
        if (be instanceof Container && !canModify(level, serverPlayer, event.getPos())) {
            event.setCanceled(true);
            denyNotice(serverPlayer);
        }
    }

    private static boolean canModify(ServerLevel level, ServerPlayer player, BlockPos pos) {
        int islandId = AstrumDimensions.islandIdAt(pos.getX(), pos.getZ());
        UUID ownerUuid = islandId >= 0 ? GuildhouseSavedData.get(level.getServer()).ownerOfIsland(islandId) : null;
        return IslandAccessRule.canModifyIsland(
                islandId,
                ownerUuid,
                player.getUUID(),
                player.hasPermissions(IslandAccessRule.OPERATOR_LEVEL) ? IslandAccessRule.OPERATOR_LEVEL : 0,
                collectCarriedBindings(player));
    }

    private static List<HomeStoneBinding> collectCarriedBindings(ServerPlayer player) {
        List<HomeStoneBinding> bindings = new ArrayList<>();
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.is(AstrumItems.HOME_STONE.get())) {
                HomeStoneBinding binding = stack.get(AstrumDataComponents.HOME_BINDING.get());
                if (binding != null) {
                    bindings.add(binding);
                }
            }
        }
        return bindings;
    }

    private static final int COLOR_RED = 0xFF5555;

    private static void denyNotice(ServerPlayer player) {
        player.displayClientMessage(
                Component.literal("这是他人的公会之家领地；需持有该岛的「归乡石」才可建造或开箱。")
                        .withColor(COLOR_RED),
                true);
    }

    private static void onServerStarted(ServerStartedEvent event) {
        if (!ServerConfig.WORLD.singlePlayerSleepRefresh.get()) {
            return;
        }
        GameRules.IntegerValue sleepPct =
                event.getServer().getGameRules().getRule(GameRules.RULE_PLAYERS_SLEEPING_PERCENTAGE);
        if (sleepPct.get() == 100) {
            sleepPct.set(1, event.getServer());
        }
    }

    private static void onSleepFinished(SleepFinishedTimeEvent event) {
        if (!ServerConfig.WORLD.singlePlayerSleepRefresh.get()) {
            return;
        }
        if (event.getLevel() instanceof ServerLevel level
                && level.dimension().equals(AstrumDimensions.GUILDHOUSE)) {
            ServerLevel overworld = level.getServer().overworld();
            if (event.getNewTime() > overworld.getDayTime()) {
                overworld.setDayTime(event.getNewTime());
            }
        }
    }
}

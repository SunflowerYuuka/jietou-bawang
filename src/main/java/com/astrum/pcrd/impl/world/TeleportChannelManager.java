package com.astrum.pcrd.impl.world;

import com.astrum.pcrd.Astrum;
import com.astrum.pcrd.api.v1.RegistryKeys;
import com.astrum.pcrd.impl.config.ServerConfig;
import com.astrum.pcrd.impl.item.AstrumDataComponents;
import com.astrum.pcrd.impl.item.AstrumItems;
import com.astrum.pcrd.impl.item.CardStamp;
import com.astrum.pcrd.impl.item.HomeStoneItem;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Runtime manager for stationary teleport warmups, first-join Guildhouse onboarding, portal
 * monument clicks, void rescue, and the Clan Battle prototype boss altar.
 */
@ApiStatus.Internal
public final class TeleportChannelManager {

    private static final String CLAN_BOSS_TAG = "astrum_clan_boss";

    private static final ResourceLocation STARTER_KIT_RESOURCE =
            ResourceLocation.fromNamespaceAndPath(Astrum.MOD_ID, "guildhouse/starter_kit.json");

    private static final int COLOR_GOLD = 0xFFAA00;
    private static final int COLOR_YELLOW = 0xFFFF55;
    private static final int COLOR_GREEN = 0x55FF55;
    private static final int COLOR_AQUA = 0x55FFFF;
    private static final int COLOR_RED = 0xFF5555;
    private static final int COLOR_WHITE = 0xFFFFFF;
    private static final int COLOR_GRAY = 0xAAAAAA;

    private static final Map<UUID, TeleportChannelRule.ChannelState> PENDING = new ConcurrentHashMap<>();

    private TeleportChannelManager() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(TeleportChannelManager::onPlayerLogin);
        NeoForge.EVENT_BUS.addListener(TeleportChannelManager::onPlayerLogout);
        NeoForge.EVENT_BUS.addListener(TeleportChannelManager::onServerStopping);
        NeoForge.EVENT_BUS.addListener(TeleportChannelManager::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(TeleportChannelManager::onIncomingDamage);
        NeoForge.EVENT_BUS.addListener(TeleportChannelManager::onDamagePost);
        NeoForge.EVENT_BUS.addListener(TeleportChannelManager::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(TeleportChannelManager::onEntityDeath);
    }

    /** Clears all pending teleport channels (called on server stop / tests). */
    public static void clearAll() {
        PENDING.clear();
    }

    /** Starts a Home Stone return channel, auto-binding an unbound stone to the player's own island. */
    public static void requestHomeStone(ServerPlayer player, ItemStack stack) {
        if (!ServerConfig.WORLD.enableGuildhouse.get()) {
            player.sendSystemMessage(Component.literal("服务端已关闭公会之家维度功能。").withColor(COLOR_RED));
            return;
        }
        MinecraftServer server = player.server;
        HomeStoneBinding binding = stack.get(AstrumDataComponents.HOME_BINDING.get());
        if (binding == null) {
            GuildhouseSavedData.IslandRecord own = GuildhouseSavedData.get(server)
                    .getOrAllocateIsland(player.getUUID(), player.getGameProfile().getName());
            GuildhouseBuilder.ensureIslandBuilt(server, own, false);
            FtbChunksCompat.ensureIslandClaimed(server, player, own);
            binding = own.toBinding();
            stack.set(AstrumDataComponents.HOME_BINDING.get(), binding);
            player.sendSystemMessage(Component.literal(
                    "归乡石已绑定至你的公会之家（#" + binding.islandId() + "）！").withColor(COLOR_GOLD));
        }
        String label = binding.ownerName().isBlank()
                ? "公会之家 #" + binding.islandId()
                : binding.ownerName() + " 的公会之家";
        requestTeleport(player, TeleportChannelRule.TargetKind.GUILDHOUSE, label, binding);
    }

    /** Starts a stationary warmup channel to the player's own Guildhouse island. */
    public static void requestOwnGuildhouse(ServerPlayer player) {
        if (!ServerConfig.WORLD.enableGuildhouse.get()) {
            player.sendSystemMessage(Component.literal("服务端已关闭公会之家维度功能。").withColor(COLOR_RED));
            return;
        }
        MinecraftServer server = player.server;
        GuildhouseSavedData.IslandRecord own = GuildhouseSavedData.get(server)
                .getOrAllocateIsland(player.getUUID(), player.getGameProfile().getName());
        GuildhouseBuilder.ensureIslandBuilt(server, own, false);
        FtbChunksCompat.ensureIslandClaimed(server, player, own);
        requestTeleport(player, TeleportChannelRule.TargetKind.GUILDHOUSE, "公会之家", own.toBinding());
    }

    /** Starts a stationary warmup channel to visit another player's Guildhouse island. */
    public static void requestVisitGuildhouse(ServerPlayer visitor, String targetOwnerName) {
        if (!ServerConfig.WORLD.enableGuildhouse.get()) {
            visitor.sendSystemMessage(Component.literal("服务端已关闭公会之家维度功能。").withColor(COLOR_RED));
            return;
        }
        MinecraftServer server = visitor.server;
        Optional<GuildhouseSavedData.IslandRecord> target =
                GuildhouseSavedData.get(server).findIslandByOwnerName(targetOwnerName);
        if (target.isEmpty()) {
            visitor.sendSystemMessage(Component.literal(
                    "未找到玩家「" + targetOwnerName + "」的公会之家。").withColor(COLOR_RED));
            return;
        }
        GuildhouseSavedData.IslandRecord record = target.get();
        GuildhouseBuilder.ensureIslandBuilt(server, record, false);
        requestTeleport(
                visitor,
                TeleportChannelRule.TargetKind.GUILDHOUSE,
                record.ownerName() + " 的公会之家",
                record.toBinding());
    }

    /** Starts a stationary warmup channel to the Overworld. */
    public static void requestOverworld(ServerPlayer player) {
        requestTeleport(player, TeleportChannelRule.TargetKind.OVERWORLD, "主世界", null);
    }

    /** Starts a stationary warmup channel to the shared Clan Battle battlefield. */
    public static void requestClanBattle(ServerPlayer player) {
        if (!ServerConfig.WORLD.enableClanBattle.get()) {
            player.sendSystemMessage(Component.literal("服务端已关闭公会战维度功能。").withColor(COLOR_RED));
            return;
        }
        requestTeleport(player, TeleportChannelRule.TargetKind.CLAN_BATTLE, "公会战战场", null);
    }

    /** Core warmup entry point shared by portals, Home Stones, and commands. */
    public static void requestTeleport(
            ServerPlayer player,
            TeleportChannelRule.TargetKind kind,
            String label,
            @Nullable HomeStoneBinding binding) {
        String currentDim = player.level().dimension().location().toString();
        if (kind == TeleportChannelRule.TargetKind.OVERWORLD
                && player.level().dimension().equals(ServerLevel.OVERWORLD)) {
            player.sendSystemMessage(Component.literal("你已经在「" + label + "」里了。").withColor(COLOR_YELLOW));
            return;
        }
        if (kind == TeleportChannelRule.TargetKind.CLAN_BATTLE
                && player.level().dimension().equals(AstrumDimensions.CLAN_BATTLE)) {
            player.sendSystemMessage(Component.literal("你已经在「" + label + "」里了。").withColor(COLOR_YELLOW));
            return;
        }

        TeleportChannelRule.ChannelState existing = PENDING.get(player.getUUID());
        if (existing != null) {
            int secs = TeleportChannelRule.secondsRemaining(existing.ticksLeft());
            player.displayClientMessage(
                    Component.literal("正在传送至「" + existing.label() + "」... 请保持静止 (" + secs + "秒)")
                            .withColor(COLOR_YELLOW),
                    true);
            return;
        }

        int warmupTicks = ServerConfig.WORLD.teleportWarmupTicks.get();
        if (warmupTicks <= 0) {
            executeTeleport(player, kind, binding);
            return;
        }

        TeleportChannelRule.ChannelState state = new TeleportChannelRule.ChannelState(
                kind,
                label,
                binding,
                warmupTicks,
                currentDim,
                player.getX(),
                player.getY(),
                player.getZ(),
                player.getHealth());
        PENDING.put(player.getUUID(), state);

        int secs = TeleportChannelRule.secondsRemaining(warmupTicks);
        player.displayClientMessage(
                Component.literal("准备传送至「" + label + "」... 请原地静止 (" + secs + "秒)")
                        .withColor(COLOR_GOLD),
                true);
        player.sendSystemMessage(Component.literal(
                "开始咏唱传送至「" + label + "」，请原地静止 " + secs + " 秒（移动或受击将打断）...")
                .withColor(COLOR_YELLOW));
        player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 0.8F, 1.0F);
    }

    private static void cancelChannel(ServerPlayer player, String reason) {
        if (PENDING.remove(player.getUUID()) == null) {
            return;
        }
        player.displayClientMessage(Component.literal(reason).withColor(COLOR_RED), true);
        player.sendSystemMessage(Component.literal(reason).withColor(COLOR_RED));
        player.level().playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_BASS.value(),
                SoundSource.PLAYERS, 0.7F, 0.7F);
    }

    private static void executeTeleport(
            ServerPlayer player,
            TeleportChannelRule.TargetKind kind,
            @Nullable HomeStoneBinding binding) {
        MinecraftServer server = player.server;
        GuildhouseSavedData data = GuildhouseSavedData.get(server);

        // Save player's Overworld coordinates whenever departing the Overworld
        if (player.level().dimension().equals(ServerLevel.OVERWORLD)) {
            data.setOverworldPos(
                    player.getUUID(),
                    player.getX(), player.getY(), player.getZ(),
                    player.getYRot(), player.getXRot());
        }

        if (kind == TeleportChannelRule.TargetKind.GUILDHOUSE) {
            ServerLevel gh = server.getLevel(AstrumDimensions.GUILDHOUSE);
            if (gh == null) {
                player.sendSystemMessage(Component.literal("公会之家维度未加载。").withColor(COLOR_RED));
                return;
            }
            HomeStoneBinding dest = binding;
            if (dest == null) {
                GuildhouseSavedData.IslandRecord own =
                        data.getOrAllocateIsland(player.getUUID(), player.getGameProfile().getName());
                GuildhouseBuilder.ensureIslandBuilt(server, own, false);
                FtbChunksCompat.ensureIslandClaimed(server, player, own);
                dest = own.toBinding();
            } else {
                data.findIslandById(dest.islandId())
                        .ifPresent(rec -> GuildhouseBuilder.ensureIslandBuilt(server, rec, false));
            }
            player.teleportTo(gh, dest.spawnX(), dest.spawnY(), dest.spawnZ(), 180.0F, 0.0F);
            player.displayClientMessage(Component.literal("传送完成！").withColor(COLOR_GREEN), true);
            String homeTitle = dest.ownerUuid().equals(player.getUUID())
                    ? "欢迎回到你的「公会之家」（#" + dest.islandId() + "）！"
                    : "已抵达 " + dest.ownerName() + " 的「公会之家」（#" + dest.islandId() + "）！";
            player.sendSystemMessage(Component.literal(homeTitle).withColor(COLOR_GREEN));
        } else if (kind == TeleportChannelRule.TargetKind.OVERWORLD) {
            ServerLevel ow = server.overworld();
            Optional<GuildhouseSavedData.SavedOverworldPos> saved = data.getOverworldPos(player.getUUID());
            if (saved.isPresent()) {
                GuildhouseSavedData.SavedOverworldPos pos = saved.get();
                player.teleportTo(ow, pos.x(), pos.y() + 0.5, pos.z(), pos.yaw(), pos.pitch());
                player.displayClientMessage(Component.literal("传送完成！").withColor(COLOR_GREEN), true);
                player.sendSystemMessage(Component.literal(
                        "已返回上次主世界探索点！右键「公会之家归乡石」可随时回家。").withColor(COLOR_AQUA));
            } else {
                BlockPos spawn = ow.getSharedSpawnPos();
                ow.getChunk(spawn);
                int safeY = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn.getX(), spawn.getZ());
                player.teleportTo(ow, spawn.getX() + 0.5, Math.max(safeY + 1, ow.getMinBuildHeight() + 4),
                        spawn.getZ() + 0.5, 0.0F, 0.0F);
                player.displayClientMessage(Component.literal("传送完成！").withColor(COLOR_GREEN), true);
                player.sendSystemMessage(Component.literal(
                        "已抵达兰德索尔主世界！尽情探索与收集食材吧，右键「公会之家归乡石」随时回家。")
                        .withColor(COLOR_AQUA));
            }
        } else if (kind == TeleportChannelRule.TargetKind.CLAN_BATTLE) {
            ServerLevel arena = server.getLevel(AstrumDimensions.CLAN_BATTLE);
            if (arena == null) {
                player.sendSystemMessage(Component.literal("公会战维度未加载。").withColor(COLOR_RED));
                return;
            }
            GuildhouseBuilder.ensureClanBattleBuilt(server, false);
            player.teleportTo(arena, 0.5, AstrumDimensions.ISLAND_Y + 1.5,
                    AstrumDimensions.CLAN_PLAYER_SPAWN_Z, 180.0F, 0.0F);
            player.displayClientMessage(Component.literal("传送完成！").withColor(COLOR_GREEN), true);
            player.sendSystemMessage(Component.literal(
                    "已进入「公会战战场」（73×73 结界保护 · 限高 Y=" + AstrumDimensions.CLAN_ARENA_MAX_Y
                            + " · 地形受损将自动修复）！右键中央黑石祭坛即可召唤试作 Boss。")
                    .withColor(COLOR_GOLD));
        }

        player.level().playSound(null, player.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 0.7F, 1.1F);
    }

    private static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!ServerConfig.WORLD.enableGuildhouse.get()) {
            return;
        }
        MinecraftServer server = player.server;
        GuildhouseSavedData data = GuildhouseSavedData.get(server);
        GuildhouseSavedData.IslandRecord island =
                data.getOrAllocateIsland(player.getUUID(), player.getGameProfile().getName());
        GuildhouseBuilder.ensureIslandBuilt(server, island, false);
        if (ServerConfig.WORLD.enableClanBattle.get()) {
            GuildhouseBuilder.ensureClanBattleBuilt(server, false);
        }
        FtbChunksCompat.ensureIslandClaimed(server, player, island);

        if (!data.isPlayerInitialized(player.getUUID())) {
            data.markPlayerInitialized(player.getUUID());
            ServerLevel gh = server.getLevel(AstrumDimensions.GUILDHOUSE);
            HomeStoneBinding binding = island.toBinding();
            if (gh != null) {
                player.teleportTo(gh, binding.spawnX(), binding.spawnY(), binding.spawnZ(), 180.0F, 0.0F);
                player.setRespawnPosition(
                        AstrumDimensions.GUILDHOUSE,
                        new BlockPos(island.centerX(), AstrumDimensions.ISLAND_Y + 1, island.centerZ() + 3),
                        180.0F,
                        true,
                        false);
            }
            giveStarterKit(player, binding);
            player.sendSystemMessage(Component.literal(
                    "================ 欢迎来到兰德索尔 · 公会之家（#" + island.islandId() + "） ================")
                    .withColor(COLOR_YELLOW));
            player.sendSystemMessage(Component.literal(
                    "已为你发放角色册、美食殿堂御三家角色卡、米饭×3 与专属「公会之家归乡石」。").withColor(COLOR_WHITE));
            player.sendSystemMessage(Component.literal(
                    "• 左柱绿宝石传送碑：前往主世界采风与找食材  |  右柱黑曜石传送碑：进入公会战战场").withColor(COLOR_GRAY));
            player.sendSystemMessage(Component.literal(
                    "• 归乡石 + 绿宝石合成可复制给熟人（原石保留，持石即享同居建造/开箱权限）").withColor(COLOR_GRAY));
            player.sendSystemMessage(Component.literal(
                    "• 快捷指令：/guildhouse | /overworld | /clanbattle | /visit <玩家名>").withColor(COLOR_GRAY));
        }
    }

    private static void giveStarterKit(ServerPlayer player, HomeStoneBinding binding) {
        giveOrDrop(player, new ItemStack(AstrumItems.CHARACTER_BOOK.get()));
        List<ResourceLocation> starterChars = new ArrayList<>();
        int riceBowls = 3;
        var resOpt = player.server.getResourceManager().getResource(STARTER_KIT_RESOURCE);
        if (resOpt.isPresent()) {
            try (Reader reader = resOpt.get().openAsReader()) {
                JsonObject obj = JsonParser.parseReader(reader).getAsJsonObject();
                if (obj.has("characters") && obj.get("characters").isJsonArray()) {
                    for (JsonElement el : obj.getAsJsonArray("characters")) {
                        ResourceLocation id = ResourceLocation.tryParse(el.getAsString());
                        if (id != null) {
                            starterChars.add(id);
                        }
                    }
                }
                if (obj.has("rice_bowls") && obj.get("rice_bowls").isJsonPrimitive()) {
                    riceBowls = Math.max(0, Math.min(64, obj.get("rice_bowls").getAsInt()));
                }
            } catch (Exception ex) {
                Astrum.LOGGER.warn("astrum: failed to read {}: {}", STARTER_KIT_RESOURCE, ex.getMessage());
            }
        }
        var registryOpt = player.level().registryAccess().registry(RegistryKeys.CHARACTERS);
        if (registryOpt.isPresent()) {
            var registry = registryOpt.get();
            for (ResourceLocation charId : starterChars) {
                if (registry.containsKey(charId)) {
                    ItemStack card = new ItemStack(AstrumItems.CHARACTER_CARD.get());
                    CardStamp.stamp(card, charId);
                    giveOrDrop(player, card);
                }
            }
        }
        if (riceBowls > 0) {
            giveOrDrop(player, new ItemStack(AstrumItems.RICE_BOWL.get(), riceBowls));
        }
        giveOrDrop(player, HomeStoneItem.createBound(binding));
    }

    private static void giveOrDrop(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    private static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING.remove(event.getEntity().getUUID());
    }

    private static void onServerStopping(ServerStoppingEvent event) {
        PENDING.clear();
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        TeleportChannelRule.ChannelState pending = PENDING.get(player.getUUID());
        if (pending != null) {
            TeleportChannelRule.StepResult result = TeleportChannelRule.step(
                    pending,
                    player.isAlive(),
                    player.level().dimension().location().toString(),
                    player.getX(),
                    player.getY(),
                    player.getZ(),
                    player.getHealth());
            switch (result.outcome()) {
                case CANCEL_INVALID -> PENDING.remove(player.getUUID());
                case CANCEL_HURT -> cancelChannel(player, "受到伤害，传送已中断！");
                case CANCEL_MOVED -> cancelChannel(player, "发生移动，传送已取消！");
                case COMPLETE -> {
                    PENDING.remove(player.getUUID());
                    executeTeleport(player, pending.targetKind(), pending.targetBinding());
                }
                case CONTINUE -> {
                    TeleportChannelRule.ChannelState next = result.nextState();
                    PENDING.put(player.getUUID(), next);
                    if (next.ticksLeft() % 5 == 0 && player.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.PORTAL,
                                player.getX(), player.getY() + 1.0, player.getZ(),
                                12, 0.35, 0.6, 0.35, 0.05);
                    }
                    if (next.ticksLeft() % 20 == 0) {
                        int secs = TeleportChannelRule.secondsRemaining(next.ticksLeft());
                        player.displayClientMessage(
                                Component.literal("传送至「" + next.label() + "」... 请保持静止 (" + secs + "秒)")
                                        .withColor(COLOR_YELLOW),
                                true);
                        player.level().playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_PLING.value(),
                                SoundSource.PLAYERS, 0.4F, 1.2F);
                    }
                }
            }
        }

        // Void safety rescue (once per second in floating dimensions)
        if (player.tickCount % 20 != 0 || player.getY() >= AstrumDimensions.VOID_RESCUE_Y) {
            return;
        }
        if (player.level().dimension().equals(AstrumDimensions.GUILDHOUSE)) {
            PENDING.remove(player.getUUID());
            player.fallDistance = 0.0F;
            int islandId = AstrumDimensions.islandIdAt(player.blockPosition().getX(), player.blockPosition().getZ());
            int cx = islandId >= 0
                    ? AstrumDimensions.islandCenterX(islandId)
                    : GuildhouseSavedData.get(player.server)
                            .getOrAllocateIsland(player.getUUID(), player.getGameProfile().getName())
                            .centerX();
            player.teleportTo(cx + 0.5, AstrumDimensions.ISLAND_Y + 1.5, 2.5);
            player.sendSystemMessage(Component.literal("小心脚下！已把你拉回公会之家庭院。").withColor(COLOR_YELLOW));
        } else if (player.level().dimension().equals(AstrumDimensions.CLAN_BATTLE)) {
            PENDING.remove(player.getUUID());
            player.fallDistance = 0.0F;
            player.teleportTo(0.5, AstrumDimensions.ISLAND_Y + 1.5, AstrumDimensions.CLAN_PLAYER_SPAWN_Z);
            player.sendSystemMessage(Component.literal("小心脚下！已把你拉回公会战战场。").withColor(COLOR_YELLOW));
        }
    }

    private static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && PENDING.containsKey(player.getUUID())) {
            cancelChannel(player, "受到伤害，传送已中断！");
        }
    }

    private static void onDamagePost(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && PENDING.containsKey(player.getUUID())) {
            cancelChannel(player, "受到伤害，传送已中断！");
        }
    }

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        BlockPos pos = event.getPos();
        int bx = pos.getX();
        int by = pos.getY();
        int bz = pos.getZ();

        if (event.getLevel().dimension().equals(AstrumDimensions.GUILDHOUSE)
                && ServerConfig.WORLD.enableGuildhouse.get()) {
            int islandId = AstrumDimensions.islandIdAt(bx, bz);
            if (islandId >= 0) {
                int cx = AstrumDimensions.islandCenterX(islandId);
                int cz = AstrumDimensions.islandCenterZ(islandId);
                if (AstrumDimensions.isInOverworldPortal(bx, by, bz, cx, cz)) {
                    requestOverworld(player);
                    event.setCanceled(true);
                    return;
                }
                if (AstrumDimensions.isInClanBattlePortal(bx, by, bz, cx, cz)) {
                    requestClanBattle(player);
                    event.setCanceled(true);
                    return;
                }
            }
        } else if (event.getLevel().dimension().equals(AstrumDimensions.CLAN_BATTLE)
                && ServerConfig.WORLD.enableClanBattle.get()) {
            if (AstrumDimensions.isInClanReturnPortal(bx, by, bz)) {
                requestOwnGuildhouse(player);
                event.setCanceled(true);
                return;
            }
            if (AstrumDimensions.isInClanBossAltar(bx, by, bz)) {
                summonPrototypeBoss((ServerLevel) event.getLevel(), player);
                event.setCanceled(true);
            }
        }
    }

    private static void summonPrototypeBoss(ServerLevel arena, ServerPlayer summoner) {
        List<Entity> aliveBosses = arena.getEntities((Entity) null,
                new AABB(-48, 0, -48, 48, 256, 48),
                e -> e.isAlive() && e.getTags().contains(CLAN_BOSS_TAG));
        if (!aliveBosses.isEmpty()) {
            summoner.sendSystemMessage(
                    Component.literal("战场内已有正在讨伐的 Boss，请先将其击败！").withColor(COLOR_RED));
            return;
        }
        Husk boss = EntityType.HUSK.create(arena);
        if (boss == null) {
            return;
        }
        boss.moveTo(0.5, AstrumDimensions.ISLAND_Y + 1.5, AstrumDimensions.CLAN_BOSS_SPAWN_Z, 0.0F, 0.0F);
        boss.setCustomName(Component.literal("[公会战一王] 哥布林大王 (试作)").withColor(COLOR_GOLD));
        boss.setCustomNameVisible(true);
        boss.setPersistenceRequired();
        boss.addTag(CLAN_BOSS_TAG);
        setAttr(boss, Attributes.MAX_HEALTH, 300.0);
        setAttr(boss, Attributes.ATTACK_DAMAGE, 8.0);
        setAttr(boss, Attributes.ARMOR, 10.0);
        setAttr(boss, Attributes.KNOCKBACK_RESISTANCE, 0.5);
        boss.setHealth(300.0F);
        boss.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
        boss.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        boss.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        boss.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        boss.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.GOLDEN_AXE));
        arena.addFreshEntity(boss);

        Component notice = Component.literal(
                "[公会战] 试作一王「哥布林大王」(HP 300) 已现身于战场北侧！").withColor(COLOR_GOLD);
        for (ServerPlayer p : arena.players()) {
            p.sendSystemMessage(notice);
        }
    }

    private static void setAttr(Husk entity, Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, double val) {
        AttributeInstance inst = entity.getAttribute(attr);
        if (inst != null) {
            inst.setBaseValue(val);
        }
    }

    private static void onEntityDeath(LivingDeathEvent event) {
        Entity entity = event.getEntity();
        if (entity.level().isClientSide() || !entity.getTags().contains(CLAN_BOSS_TAG)) {
            return;
        }
        if (!(entity.level() instanceof ServerLevel arena)
                || !arena.dimension().equals(AstrumDimensions.CLAN_BATTLE)) {
            return;
        }
        for (ServerPlayer p : arena.players()) {
            giveOrDrop(p, new ItemStack(AstrumItems.MEMORY_TOKEN.get(), 10));
            giveOrDrop(p, new ItemStack(AstrumItems.RICE_BOWL.get(), 1));
            p.sendSystemMessage(Component.literal(
                    "[公会战讨伐成功] 获得奖励：记忆结晶 ×10、米饭 ×1！").withColor(COLOR_GREEN));
        }
        ClanBattleArenaGuard.triggerFullRepairSweep();
        ClanBattleArenaGuard.announceSelfHeal(arena);
    }
}

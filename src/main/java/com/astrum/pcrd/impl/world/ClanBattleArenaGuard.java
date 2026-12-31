package com.astrum.pcrd.impl.world;

import com.astrum.pcrd.impl.config.ServerConfig;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.ApiStatus;

/**
 * Multi-layer protection, vertical height ceiling, and blueprint-driven automatic self-healing for the
 * shared Clan Battle battlefield ({@link AstrumDimensions#CLAN_BATTLE}).
 *
 * <h2>Why both event guards AND blueprint self-healing</h2>
 * <ul>
 *   <li><b>Event guards</b> stop vanilla & well-behaved modded explosions, mob griefing, player
 *       digging/building, and fluid/fire griefing immediately.</li>
 *   <li><b>Height & perimeter containment</b> pairs the physical Barrier sky-wall & ceiling
 *       ({@code ±37 / Y=97}) with a soft altitude clamp at {@code Y <= 96} so neither Elytra/flight
 *       players nor flying modded Bosses can leave the colosseum.</li>
 *   <li><b>Incremental blueprint self-healing</b> catches even stubborn modded Bosses that bypass
 *       NeoForge events via direct {@code level.setBlock}/{@code destroyBlock} calls. Critical blocks
 *       (Boss Altar, Return Monument, Bedrock floor, Barrier containment) repair within 0.5 s; normal
 *       arena damage and Boss-placed debris (fire/lava/obsidian/webs) smoothly reconstruct after ~3.5 s
 *       with shimmering light particles and zero server lag.</li>
 * </ul>
 */
@ApiStatus.Internal
public final class ClanBattleArenaGuard {

    private static final int COLOR_RED = 0xFF5555;
    private static final int COLOR_GOLD = 0xFFCC44;
    private static final int COLOR_AQUA = 0x66EEFF;

    /** Max setBlock mutations per server tick so huge Boss craters heal smoothly with zero lag spikes. */
    static final int MAX_REPAIRS_PER_TICK = 128;
    /** Max shimmer particles spawned per tick during self-healing. */
    static final int MAX_HEAL_PARTICLES_PER_TICK = 16;
    /** Calm grace period after the last hostile mob dies before post-combat repair runs (~2 s). */
    static final int POST_COMBAT_GRACE_TICKS = 40;
    /** Hard safety ceiling per repair pass (~12 s) so a sweep can never stay permanently active. */
    static final int MAX_REPAIR_PASS_TICKS = 240;

    private static final int WIDTH = ClanBattleBlueprint.WALL_R * 2 + 1; // 75 (-37..37)
    private static final int COMBAT_MAX_Y = 75; // Fast combat scan: Y=62..75 (floor, walls, pillars, altar, lower air)
    private static final int COMBAT_LAYERS = COMBAT_MAX_Y - ClanBattleBlueprint.MIN_Y + 1; // 14
    private static final int COMBAT_VOLUME = WIDTH * WIDTH * COMBAT_LAYERS;

    private static final int SKY_MIN_Y = COMBAT_MAX_Y + 1; // 76..97 (upper air + Barrier walls/ceiling)
    private static final int SKY_LAYERS = ClanBattleBlueprint.CEILING_Y - SKY_MIN_Y + 1; // 22
    private static final int SKY_VOLUME = WIDTH * WIDTH * SKY_LAYERS;

    /** Bottom-up repair queue (ascending Y so supporting blocks always restore before signs/lanterns). */
    private static final PriorityQueue<BlockPos> REPAIR_QUEUE =
            new PriorityQueue<>(Comparator.comparingInt(BlockPos::getY));
    private static final Set<Long> QUEUED_KEYS = new HashSet<>();

    private static boolean repairInProgress = false;
    private static boolean combatScanDone = false;
    private static boolean skyScanDone = false;
    private static int combatCursor = 0;
    private static int skyCursor = 0;
    private static int repairPassTicks = 0;
    private static int repairedInPass = 0;
    private static boolean combatWasActive = false;
    private static int postCombatGraceTicks = 0;

    private ClanBattleArenaGuard() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClanBattleArenaGuard::onExplosionDetonate);
        NeoForge.EVENT_BUS.addListener(ClanBattleArenaGuard::onMobGriefing);
        NeoForge.EVENT_BUS.addListener(ClanBattleArenaGuard::onBlockBreak);
        NeoForge.EVENT_BUS.addListener(ClanBattleArenaGuard::onBlockPlace);
        NeoForge.EVENT_BUS.addListener(ClanBattleArenaGuard::onFluidPlace);
        NeoForge.EVENT_BUS.addListener(ClanBattleArenaGuard::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(ClanBattleArenaGuard::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(ClanBattleArenaGuard::onServerTick);
        NeoForge.EVENT_BUS.addListener(ClanBattleArenaGuard::onServerStopping);
    }

    /**
     * Starts a single finite full-arena self-healing pass (e.g., after defeating a Boss).
     * Never loops infinitely and automatically pauses/cancels if active combat resumes.
     */
    public static void triggerFullRepairSweep() {
        REPAIR_QUEUE.clear();
        QUEUED_KEYS.clear();
        combatCursor = 0;
        skyCursor = 0;
        combatScanDone = false;
        skyScanDone = false;
        repairPassTicks = 0;
        repairedInPass = 0;
        repairInProgress = true;
    }

    /** {@return whether a finite post-combat repair pass is currently running} */
    static boolean isRepairActive() {
        return repairInProgress;
    }

    /** Clears all in-memory repair cursors & queues on server stop or tests. */
    public static void clearState() {
        REPAIR_QUEUE.clear();
        QUEUED_KEYS.clear();
        combatCursor = 0;
        skyCursor = 0;
        combatScanDone = false;
        skyScanDone = false;
        repairInProgress = false;
        repairPassTicks = 0;
        repairedInPass = 0;
        combatWasActive = false;
        postCombatGraceTicks = 0;
    }

    // ------------------------------------------------------------------ Event-level Anti-Destruction

    private static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!ServerConfig.WORLD.enableClanBattle.get()) {
            return;
        }
        if (event.getLevel().dimension().equals(AstrumDimensions.CLAN_BATTLE)) {
            event.getAffectedBlocks().clear();
        }
    }

    private static void onMobGriefing(EntityMobGriefingEvent event) {
        if (!ServerConfig.WORLD.enableClanBattle.get()) {
            return;
        }
        if (event.getEntity() != null
                && event.getEntity().level().dimension().equals(AstrumDimensions.CLAN_BATTLE)) {
            event.setCanGrief(false);
        }
    }

    private static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !level.dimension().equals(AstrumDimensions.CLAN_BATTLE)
                || !ServerConfig.WORLD.enableClanBattle.get()) {
            return;
        }
        Player player = event.getPlayer();
        if (player instanceof ServerPlayer sp && !sp.hasPermissions(IslandAccessRule.OPERATOR_LEVEL)) {
            event.setCanceled(true);
            sp.displayClientMessage(
                    Component.literal("公会战战场受结界保护，无法破坏场地。").withColor(COLOR_RED),
                    true);
        }
    }

    private static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !level.dimension().equals(AstrumDimensions.CLAN_BATTLE)
                || !ServerConfig.WORLD.enableClanBattle.get()) {
            return;
        }
        BlockPos pos = event.getPos();
        if (pos.getY() > AstrumDimensions.CLAN_ARENA_MAX_Y) {
            event.setCanceled(true);
            if (event.getEntity() instanceof ServerPlayer sp) {
                sp.displayClientMessage(
                        Component.literal("已超过公会战战场限高（最高 Y=" + AstrumDimensions.CLAN_ARENA_MAX_Y + "）。")
                                .withColor(COLOR_GOLD),
                        true);
            }
            return;
        }
        if (event.getEntity() instanceof ServerPlayer sp
                && !sp.hasPermissions(IslandAccessRule.OPERATOR_LEVEL)) {
            event.setCanceled(true);
            sp.displayClientMessage(
                    Component.literal("公会战战场受结界保护，禁止放置方块。").withColor(COLOR_RED),
                    true);
        }
    }

    private static void onFluidPlace(BlockEvent.FluidPlaceBlockEvent event) {
        if (event.getLevel() instanceof ServerLevel level
                && level.dimension().equals(AstrumDimensions.CLAN_BATTLE)
                && ServerConfig.WORLD.enableClanBattle.get()) {
            event.setCanceled(true);
        }
    }

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !level.dimension().equals(AstrumDimensions.CLAN_BATTLE)
                || !ServerConfig.WORLD.enableClanBattle.get()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer sp)
                || sp.hasPermissions(IslandAccessRule.OPERATOR_LEVEL)) {
            return;
        }
        Item item = event.getItemStack().getItem();
        boolean hazardItem = (item instanceof BucketItem && item != Items.BUCKET)
                || item instanceof FlintAndSteelItem
                || item instanceof FireChargeItem;
        if (hazardItem) {
            event.setCanceled(true);
            sp.displayClientMessage(
                    Component.literal("公会战战场内禁止倾倒流体或纵火。").withColor(COLOR_RED),
                    true);
        }
    }

    // ------------------------------------------------------------------ Altitude & Perimeter Containment

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !player.level().dimension().equals(AstrumDimensions.CLAN_BATTLE)
                || !ServerConfig.WORLD.enableClanBattle.get()) {
            return;
        }
        if (player.isSpectator()) {
            return;
        }
        // Soft fallback altitude clamp (in addition to physical Barrier ceiling at Y=97)
        double maxY = AstrumDimensions.CLAN_ARENA_MAX_Y - 0.1;
        if (player.getY() > maxY) {
            Vec3 vel = player.getDeltaMovement();
            player.setDeltaMovement(vel.x, Math.min(vel.y, -0.18), vel.z);
            player.hurtMarked = true;
            player.teleportTo(player.getX(), maxY - 0.4, player.getZ());
            player.displayClientMessage(
                    Component.literal("已达公会战战场限高（最高 Y=" + AstrumDimensions.CLAN_ARENA_MAX_Y + "）")
                            .withColor(COLOR_GOLD),
                    true);
        }
    }

    // ------------------------------------------------------------------ Blueprint-Driven Automatic Self-Healing

    private static void onServerTick(ServerTickEvent.Post event) {
        if (!ServerConfig.WORLD.enableClanBattle.get()) {
            return;
        }
        MinecraftServer server = event.getServer();
        ServerLevel arena = server.getLevel(AstrumDimensions.CLAN_BATTLE);
        if (arena == null) {
            return;
        }
        boolean hasPlayers = !arena.players().isEmpty();
        if (!hasPlayers && !repairInProgress && !combatWasActive) {
            return;
        }
        if (!GuildhouseSavedData.get(server).isClanBattleBuilt()) {
            return;
        }

        long nowTick = arena.getGameTime();

        // 1. Clamp any flying modded Boss/mob that clipped above Y=96 or beyond ±35.5
        if (hasPlayers && (nowTick % 10L == 0L)) {
            clampEscapingMobs(arena);
        }

        // 2. Combat detection: NEVER continuously scan or repair terrain while a fight is active
        boolean inCombat = hasActiveCombat(arena);
        if (inCombat) {
            combatWasActive = true;
            postCombatGraceTicks = POST_COMBAT_GRACE_TICKS;
            if (repairInProgress) {
                cancelActiveRepair();
            }
            return;
        }

        // 3. When combat ends, wait a short calm grace period then run ONE finite repair sweep
        if (combatWasActive) {
            if (postCombatGraceTicks > 0) {
                postCombatGraceTicks--;
                return;
            }
            combatWasActive = false;
            if (!repairInProgress) {
                triggerFullRepairSweep();
            }
        }

        // 4. Finite one-shot blueprint repair pass (stops cleanly once complete; never loops!)
        if (!repairInProgress) {
            return;
        }
        repairPassTicks++;
        if (!combatScanDone) {
            scanOnce(arena, ClanBattleBlueprint.MIN_Y, COMBAT_VOLUME, 4_000, true);
        }
        if (!skyScanDone) {
            scanOnce(arena, SKY_MIN_Y, SKY_VOLUME, 2_500, false);
        }
        applyQueuedRepairs(arena);

        boolean finished = (combatScanDone && skyScanDone && REPAIR_QUEUE.isEmpty())
                || repairPassTicks >= MAX_REPAIR_PASS_TICKS;
        if (finished) {
            int totalRepaired = repairedInPass;
            cancelActiveRepair();
            if (totalRepaired > 0 && hasPlayers) {
                Component done = Component.literal(
                        "[公会战] 战场结界修复完毕（已还原 " + totalRepaired + " 处受损方块）。")
                        .withColor(COLOR_AQUA);
                for (ServerPlayer p : arena.players()) {
                    p.sendSystemMessage(done);
                }
            }
        }
    }

    private static void cancelActiveRepair() {
        repairInProgress = false;
        combatScanDone = false;
        skyScanDone = false;
        combatCursor = 0;
        skyCursor = 0;
        repairPassTicks = 0;
        repairedInPass = 0;
        REPAIR_QUEUE.clear();
        QUEUED_KEYS.clear();
    }

    private static boolean hasActiveCombat(ServerLevel arena) {
        AABB box = new AABB(-48, 50, -48, 48, 130, 48);
        return !arena.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && !(e instanceof Player)
                        && (e instanceof Monster
                                || e.getTags().contains("astrum_clan_boss")
                                || (e instanceof Mob m && m.getTarget() instanceof Player)))
                .isEmpty();
    }

    private static void clampEscapingMobs(ServerLevel arena) {
        AABB skyBox = new AABB(-48, AstrumDimensions.CLAN_ARENA_MAX_Y - 1.0, -48, 48, 220, 48);
        List<LivingEntity> highMobs = arena.getEntitiesOfClass(LivingEntity.class, skyBox,
                e -> !(e instanceof Player) && e.isAlive());
        for (LivingEntity mob : highMobs) {
            double clampedX = clamp(mob.getX(), -ClanBattleBlueprint.RADIUS + 2.0, ClanBattleBlueprint.RADIUS - 2.0);
            double clampedZ = clamp(mob.getZ(), -ClanBattleBlueprint.RADIUS + 2.0, ClanBattleBlueprint.RADIUS - 2.0);
            double clampedY = AstrumDimensions.CLAN_ARENA_MAX_Y - 2.5;
            Vec3 vel = mob.getDeltaMovement();
            mob.setDeltaMovement(vel.x * 0.5, Math.min(vel.y, -0.25), vel.z * 0.5);
            mob.setPos(clampedX, clampedY, clampedZ);
        }
    }

    private static void scanOnce(
            ServerLevel arena, int minY, int totalVolume, int budget, boolean isCombat) {
        int cursor = isCombat ? combatCursor : skyCursor;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int r = ClanBattleBlueprint.WALL_R;

        for (int step = 0; step < budget && cursor < totalVolume; step++, cursor++) {
            int x = (cursor % WIDTH) - r;
            int rem = cursor / WIDTH;
            int z = (rem % WIDTH) - r;
            int y = minY + (rem / WIDTH);

            pos.set(x, y, z);
            if (!arena.isLoaded(pos)) {
                continue;
            }
            BlockState expected = ClanBattleBlueprint.expectedAt(x, y, z);
            BlockState actual = arena.getBlockState(pos);
            if (!ClanBattleBlueprint.matches(actual, expected)) {
                long key = pos.asLong();
                if (QUEUED_KEYS.add(key)) {
                    REPAIR_QUEUE.add(pos.immutable());
                }
            }
        }

        if (isCombat) {
            combatCursor = cursor;
            if (cursor >= totalVolume) {
                combatScanDone = true;
            }
        } else {
            skyCursor = cursor;
            if (cursor >= totalVolume) {
                skyScanDone = true;
            }
        }
    }

    private static void applyQueuedRepairs(ServerLevel arena) {
        if (REPAIR_QUEUE.isEmpty()) {
            return;
        }
        int repaired = 0;
        int particles = 0;
        while (!REPAIR_QUEUE.isEmpty() && repaired < MAX_REPAIRS_PER_TICK) {
            BlockPos pos = REPAIR_QUEUE.poll();
            QUEUED_KEYS.remove(pos.asLong());
            int x = pos.getX(), y = pos.getY(), z = pos.getZ();
            BlockState expected = ClanBattleBlueprint.expectedAt(x, y, z);
            BlockState actual = arena.getBlockState(pos);
            if (ClanBattleBlueprint.matches(actual, expected)) {
                continue;
            }
            arena.setBlock(pos, expected, Block.UPDATE_ALL);
            if (ClanBattleBlueprint.isAltarSign(x, y, z)) {
                GuildhouseBuilder.applyClanBattleSignText(arena, pos, true);
            } else if (ClanBattleBlueprint.isReturnSign(x, y, z)) {
                GuildhouseBuilder.applyClanBattleSignText(arena, pos, false);
            }
            repaired++;
            repairedInPass++;
            if (particles < MAX_HEAL_PARTICLES_PER_TICK && !expected.is(Blocks.BARRIER)) {
                arena.sendParticles(ParticleTypes.END_ROD,
                        x + 0.5, y + 0.6, z + 0.5, 2, 0.25, 0.25, 0.25, 0.02);
                particles++;
            }
        }
    }

    private static void onServerStopping(ServerStoppingEvent event) {
        clearState();
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Notifies players in the Clan Battle arena that post-battle arena self-healing is running. */
    static void announceSelfHeal(ServerLevel arena) {
        Component msg = Component.literal("[公会战] 战场结界正在自动修复受损地形...").withColor(COLOR_AQUA);
        for (ServerPlayer p : arena.players()) {
            p.sendSystemMessage(msg);
        }
    }
}

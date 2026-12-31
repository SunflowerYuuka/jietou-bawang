package com.astrum.pcrd.impl.weapon;

import com.astrum.pcrd.Astrum;
import com.astrum.pcrd.impl.config.ServerConfig;
import com.astrum.pcrd.impl.item.AstrumDataComponents;
import com.astrum.pcrd.impl.item.AstrumItems;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.ApiStatus;

/**
 * Anti-strip / soulbound guard for signature weapons equipped in the dedicated Curios
 * {@code astrum_weapon} slot.
 *
 * <p>Many external boss mods (e.g., Nether Apollyon / hostile strip effects) forcibly confiscate,
 * clear, or shrink a player's Curios slots during combat without consulting standard unequip checks.
 * This guard defends against both polite and forceful stripping:
 * <ol>
 *   <li>Intercepts Curios {@code CurioCanUnequipEvent}, {@code CurioDropsEvent}, and
 *       {@code CurioChangeEvent} via soft reflection when Curios is installed.</li>
 *   <li>Maintains a lightweight per-player server anchor snapshot checked every tick so even direct
 *       {@code setStackInSlot(EMPTY)} or {@code shrink(1)} confiscation is undone immediately.</li>
 *   <li>Allows smooth manual swapping whenever the player actually has a container/Curios screen
 *       open ({@code player.containerMenu != player.inventoryMenu}), and cleans up any duplicated
 *       copies dropped on the ground or moved into inventory during a blocked strip to prevent item
 *       duplication.</li>
 * </ol>
 */
@ApiStatus.Internal
public final class WeaponAntiStripGuard {

    public static final String KEY_ANTI_STRIP = "astrum.weapon.anti_strip";

    /** Grace window (ticks) after closing a container/Curios screen for normal swap packets to settle. */
    static final long UI_GRACE_TICKS = 4L;
    private static final long NOTIFY_COOLDOWN_TICKS = 60L;
    private static final double DUPLICATE_SWEEP_RADIUS = 16.0;
    private static final int COLOR_SHIELD = 0x88E8FF;

    private static final Map<UUID, ItemStack> ANCHORED = new HashMap<>();
    private static final Map<UUID, Long> LAST_UI_OPEN_TICK = new HashMap<>();
    private static final Map<UUID, Long> LAST_NOTIFY_TICK = new HashMap<>();

    private WeaponAntiStripGuard() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(WeaponAntiStripGuard::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(WeaponAntiStripGuard::onPlayerClone);
        NeoForge.EVENT_BUS.addListener(WeaponAntiStripGuard::onLoggedOut);
        NeoForge.EVENT_BUS.addListener(WeaponAntiStripGuard::onServerStopping);
        CuriosWeaponCompat.registerAntiStripListeners(
                WeaponAntiStripGuard::isAntiStripEnabled,
                WeaponAntiStripGuard::isManualUnequipAllowed,
                WeaponAntiStripGuard::restoreStrippedWeapon);
    }

    /** {@return whether signature weapon anti-strip protection is enabled in server config (default true)} */
    public static boolean isAntiStripEnabled() {
        return ServerConfig.SPEC.isLoaded() ? ServerConfig.WEAPON.antiStrip.get() : true;
    }

    /** {@return whether signature weapon anti-silence protection is enabled in server config (default true)} */
    public static boolean isAntiSilenceEnabled() {
        return ServerConfig.SPEC.isLoaded() ? ServerConfig.WEAPON.antiSilence.get() : true;
    }

    /**
     * {@return the server-anchored signature weapon stack for {@code player} if anti-silence is active,
     * allowing resonance, attributes, and active skills to keep working even when an external mod
     * silences/masks Curios queries}
     */
    public static ItemStack anchoredWeapon(Player player) {
        if (!(player instanceof ServerPlayer sp) || !sp.isAlive() || !isAntiSilenceEnabled()) {
            return ItemStack.EMPTY;
        }
        ItemStack anchored = ANCHORED.get(sp.getUUID());
        return isSignatureWeapon(anchored) ? anchored : ItemStack.EMPTY;
    }

    /**
     * Pure decision helper: returns {@code true} only when the player is actively interacting with a
     * non-default container/Curios menu (or within the short grace window right after closing it).
     */
    public static boolean isLegitimateUnequip(boolean customMenuOpen, long gameTime, long lastMenuOpenTick) {
        if (customMenuOpen) {
            return true;
        }
        return lastMenuOpenTick > 0L && (gameTime - lastMenuOpenTick) <= UI_GRACE_TICKS;
    }

    private static boolean isManualUnequipAllowed(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        long now = player.level().getGameTime();
        boolean menuOpen = isCustomMenuOpen(player);
        if (menuOpen) {
            LAST_UI_OPEN_TICK.put(player.getUUID(), now);
        }
        long lastUi = LAST_UI_OPEN_TICK.getOrDefault(player.getUUID(), 0L);
        return isLegitimateUnequip(menuOpen, now, lastUi);
    }

    private static boolean isCustomMenuOpen(ServerPlayer player) {
        return player.containerMenu != null && player.containerMenu != player.inventoryMenu;
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !CuriosWeaponCompat.isCuriosLoaded()) {
            return;
        }
        UUID uuid = player.getUUID();
        long now = player.level().getGameTime();
        boolean menuOpen = isCustomMenuOpen(player);
        if (menuOpen) {
            LAST_UI_OPEN_TICK.put(uuid, now);
        }

        ItemStack current = CuriosWeaponCompat.getEquippedWeapon(player);
        boolean hasWeaponNow = isSignatureWeapon(current);

        if (hasWeaponNow) {
            ANCHORED.put(uuid, current.copy());
            return;
        }

        ItemStack anchored = ANCHORED.get(uuid);
        if (anchored == null || anchored.isEmpty()) {
            return;
        }

        // Player died — let Curios ALWAYS_KEEP handle persistence; restore on clone/respawn if needed.
        if (!player.isAlive()) {
            return;
        }

        long lastUi = LAST_UI_OPEN_TICK.getOrDefault(uuid, 0L);
        if (isLegitimateUnequip(menuOpen, now, lastUi)) {
            // Player legitimately opened the Curios UI to unequip/swap their signature weapon.
            ANCHORED.remove(uuid);
            return;
        }

        if (isAntiStripEnabled()) {
            // Forced external confiscation detected outside of Curios UI! Restore immediately.
            restoreStrippedWeapon(player, anchored);
            return;
        }

        // Anti-strip is OFF: only preserve the anchor if Curios itself is masked/silenced by an
        // external mod while anti-silence is ON; otherwise honor the external unequip.
        if (!isAntiSilenceEnabled() || CuriosWeaponCompat.isSlotAccessible(player)) {
            ANCHORED.remove(uuid);
        }
    }

    private static void restoreStrippedWeapon(ServerPlayer player, ItemStack expectedWeapon) {
        if (player == null || !isAntiStripEnabled() || !isSignatureWeapon(expectedWeapon)) {
            return;
        }
        UUID uuid = player.getUUID();
        ItemStack copy = expectedWeapon.copy();

        // If the hostile mod shoved a foreign item into our slot, return it to inventory first.
        ItemStack intruder = CuriosWeaponCompat.getEquippedWeapon(player);
        if (!intruder.isEmpty() && !isSignatureWeapon(intruder)) {
            player.getInventory().add(intruder.copy());
        }

        if (!CuriosWeaponCompat.setEquippedWeapon(player, copy)) {
            return;
        }
        ANCHORED.put(uuid, copy.copy());

        // Anti-duplication sweep: remove any identical copy ejected into inventory or nearby ground.
        ResourceLocation charId = copy.get(AstrumDataComponents.WEAPON_CHARACTER_ID.get());
        if (charId != null) {
            purgeDuplicateFromInventory(player, charId);
            purgeDuplicateNearbyDrops(player, charId);
        }

        long now = player.level().getGameTime();
        long lastNotified = LAST_NOTIFY_TICK.getOrDefault(uuid, -NOTIFY_COOLDOWN_TICKS);
        if (now - lastNotified >= NOTIFY_COOLDOWN_TICKS) {
            LAST_NOTIFY_TICK.put(uuid, now);
            player.displayClientMessage(
                    Component.translatable(KEY_ANTI_STRIP, copy.getHoverName()).withColor(COLOR_SHIELD),
                    true);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.75F, 1.35F);
            Astrum.LOGGER.debug("astrum: blocked forced Curios strip of {} on {}",
                    charId, player.getGameProfile().getName());
        }
    }

    private static void purgeDuplicateFromInventory(ServerPlayer player, ResourceLocation charId) {
        // Also check carried cursor item just in case a mod moved it there.
        if (player.containerMenu != null && matchesWeapon(player.containerMenu.getCarried(), charId)) {
            player.containerMenu.setCarried(ItemStack.EMPTY);
            return;
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (matchesWeapon(s, charId)) {
                inv.setItem(i, ItemStack.EMPTY);
                return; // Remove at most one confiscated copy per restore event.
            }
        }
    }

    private static void purgeDuplicateNearbyDrops(ServerPlayer player, ResourceLocation charId) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        AABB box = player.getBoundingBox().inflate(DUPLICATE_SWEEP_RADIUS);
        for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, box)) {
            if (entity.isAlive() && entity.getAge() <= 20 && matchesWeapon(entity.getItem(), charId)) {
                entity.discard();
                return;
            }
        }
    }

    private static boolean isSignatureWeapon(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(AstrumItems.CHARACTER_WEAPON.get());
    }

    private static boolean matchesWeapon(ItemStack stack, ResourceLocation charId) {
        if (!isSignatureWeapon(stack)) {
            return false;
        }
        return Objects.equals(charId, stack.get(AstrumDataComponents.WEAPON_CHARACTER_ID.get()));
    }

    private static void onPlayerClone(PlayerEvent.Clone event) {
        if (!(event.getEntity() instanceof ServerPlayer newPlayer)
                || !CuriosWeaponCompat.isCuriosLoaded()
                || !isAntiStripEnabled()) {
            return;
        }
        ItemStack anchored = ANCHORED.get(newPlayer.getUUID());
        if (anchored == null || anchored.isEmpty()) {
            return;
        }
        if (!isSignatureWeapon(CuriosWeaponCompat.getEquippedWeapon(newPlayer))) {
            CuriosWeaponCompat.setEquippedWeapon(newPlayer, anchored.copy());
        }
    }

    private static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        ANCHORED.remove(uuid);
        LAST_UI_OPEN_TICK.remove(uuid);
        LAST_NOTIFY_TICK.remove(uuid);
    }

    private static void onServerStopping(ServerStoppingEvent event) {
        ANCHORED.clear();
        LAST_UI_OPEN_TICK.clear();
        LAST_NOTIFY_TICK.clear();
    }
}

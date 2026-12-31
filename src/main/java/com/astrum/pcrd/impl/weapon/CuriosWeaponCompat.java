package com.astrum.pcrd.impl.weapon;

import com.astrum.pcrd.Astrum;
import com.astrum.pcrd.impl.item.AstrumItems;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import org.jetbrains.annotations.ApiStatus;

/**
 * Reflection-based soft compatibility bridge to Curios ({@code curios}) for the dedicated
 * {@value #SLOT_ID} signature weapon slot.
 *
 * <p>Keeps {@code Astrum} strictly free of a compile-time or hard runtime dependency on Curios:
 * when Curios is installed, reads/restores the item in slot {@code astrum_weapon}[0] and hooks
 * Curios's anti-strip / keep-on-death events; when Curios is absent, degrades cleanly.
 */
@ApiStatus.Internal
public final class CuriosWeaponCompat {

    /** Dedicated Curios slot identifier declared in {@code data/astrum/curios/slots/astrum_weapon.json}. */
    public static final String SLOT_ID = "astrum_weapon";

    private static volatile boolean initialized;
    private static volatile boolean available;
    private static Method getCuriosInventoryMethod;
    private static Method getStacksHandlerMethod;
    private static Method getStacksMethod;
    private static Method getSlotsMethod;
    private static Method growMethod;
    private static Method getStackInSlotMethod;
    private static Method setStackInSlotMethod;
    private static Method setPreviousStackInSlotMethod;

    private CuriosWeaponCompat() {
    }

    /** {@return whether Curios is loaded in this runtime} */
    public static boolean isCuriosLoaded() {
        ensureInit();
        return available;
    }

    /**
     * {@return the {@link ItemStack} currently equipped in the dedicated {@code astrum_weapon} Curios
     * slot on {@code entity}, or {@link ItemStack#EMPTY} if Curios is absent or the slot is empty}
     */
    public static ItemStack getEquippedWeapon(LivingEntity entity) {
        if (entity == null) {
            return ItemStack.EMPTY;
        }
        ensureInit();
        if (!available) {
            return ItemStack.EMPTY;
        }
        try {
            Object stacks = resolveDynamicStacks(entity);
            if (stacks == null) {
                return ItemStack.EMPTY;
            }
            int slots = (Integer) getSlotsMethod.invoke(stacks);
            if (slots <= 0) {
                return ItemStack.EMPTY;
            }
            Object stackObj = getStackInSlotMethod.invoke(stacks, 0);
            return stackObj instanceof ItemStack stack ? stack : ItemStack.EMPTY;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Astrum.LOGGER.debug("astrum: Curios slot lookup failed for {}: {}", SLOT_ID, e.toString());
            return ItemStack.EMPTY;
        }
    }

    /**
     * Restores {@code stack} into slot {@code astrum_weapon}[0], growing the slot back to size 1 if
     * an external mod shrank or cleared the slot handler.
     */
    public static boolean setEquippedWeapon(LivingEntity entity, ItemStack stack) {
        if (entity == null || stack == null) {
            return false;
        }
        ensureInit();
        if (!available) {
            return false;
        }
        try {
            Object stacks = resolveDynamicStacks(entity);
            if (stacks == null) {
                return false;
            }
            int slots = (Integer) getSlotsMethod.invoke(stacks);
            if (slots <= 0) {
                growMethod.invoke(stacks, 1);
            }
            setStackInSlotMethod.invoke(stacks, 0, stack);
            if (setPreviousStackInSlotMethod != null) {
                setPreviousStackInSlotMethod.invoke(stacks, 0, stack.copy());
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Astrum.LOGGER.debug("astrum: Curios slot restore failed for {}: {}", SLOT_ID, e.toString());
            return false;
        }
    }

    /**
     * {@return whether the player's Curios inventory & {@code astrum_weapon} slot handler are currently
     * reachable (returns {@code false} if an external curio-silence mixin masks Curios API queries)}
     */
    public static boolean isSlotAccessible(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        ensureInit();
        if (!available) {
            return false;
        }
        try {
            Object stacks = resolveDynamicStacks(entity);
            if (stacks == null) {
                return false;
            }
            return (Integer) getSlotsMethod.invoke(stacks) > 0;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    /**
     * Soft-registers listeners on Curios's NeoForge game-bus events to block forced unequipping,
     * confiscation, and death-dropping of signature weapons when Curios is installed.
     */
    @SuppressWarnings("unchecked")
    public static void registerAntiStripListeners(
            BooleanSupplier antiStripEnabled,
            Predicate<ServerPlayer> allowManualUnequip,
            BiConsumer<ServerPlayer, ItemStack> onForcedStrip) {
        ensureInit();
        if (!available) {
            return;
        }
        try {
            // 1. CurioCanUnequipEvent — reject external unequip requests outside player UI
            Class<? extends Event> canUnequipCls = (Class<? extends Event>) Class.forName(
                    "top.theillusivec4.curios.api.event.CurioCanUnequipEvent");
            Method cuGetStack = canUnequipCls.getMethod("getStack");
            Method cuGetEntity = canUnequipCls.getMethod("getEntity");
            Method cuSetResult = canUnequipCls.getMethod("setUnequipResult", TriState.class);
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, canUnequipCls, event -> {
                if (!antiStripEnabled.getAsBoolean()) {
                    return;
                }
                try {
                    Object stackObj = cuGetStack.invoke(event);
                    Object entityObj = cuGetEntity.invoke(event);
                    if (stackObj instanceof ItemStack stack && isSignatureWeapon(stack)
                            && entityObj instanceof ServerPlayer player
                            && !allowManualUnequip.test(player)) {
                        cuSetResult.invoke(event, TriState.FALSE);
                    }
                } catch (Throwable ignored) {
                }
            });

            // 2. CurioDropsEvent — never drop signature weapons on death
            Class<? extends Event> dropsCls = (Class<? extends Event>) Class.forName(
                    "top.theillusivec4.curios.api.event.CurioDropsEvent");
            Method cdGetDrops = dropsCls.getMethod("getDrops");
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, dropsCls, event -> {
                if (!antiStripEnabled.getAsBoolean()) {
                    return;
                }
                try {
                    Object dropsObj = cdGetDrops.invoke(event);
                    if (dropsObj instanceof Collection<?> drops) {
                        drops.removeIf(obj -> obj instanceof ItemEntity ie && isSignatureWeapon(ie.getItem()));
                    }
                } catch (Throwable ignored) {
                }
            });

            // 3. CurioChangeEvent — immediate same-tick recovery if forcibly cleared/confiscated
            Class<? extends Event> changeCls = (Class<? extends Event>) Class.forName(
                    "top.theillusivec4.curios.api.event.CurioChangeEvent");
            Method ccGetId = changeCls.getMethod("getIdentifier");
            Method ccGetFrom = changeCls.getMethod("getFrom");
            Method ccGetTo = changeCls.getMethod("getTo");
            Method ccGetEntity = changeCls.getMethod("getEntity");
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, changeCls, event -> {
                if (!antiStripEnabled.getAsBoolean()) {
                    return;
                }
                try {
                    Object idObj = ccGetId.invoke(event);
                    if (!SLOT_ID.equals(idObj)) {
                        return;
                    }
                    Object entityObj = ccGetEntity.invoke(event);
                    Object fromObj = ccGetFrom.invoke(event);
                    Object toObj = ccGetTo.invoke(event);
                    if (entityObj instanceof ServerPlayer player
                            && player.isAlive()
                            && fromObj instanceof ItemStack from && isSignatureWeapon(from)
                            && (!(toObj instanceof ItemStack to) || !isSignatureWeapon(to))
                            && !allowManualUnequip.test(player)) {
                        onForcedStrip.accept(player, from.copy());
                    }
                } catch (Throwable ignored) {
                }
            });

            Astrum.LOGGER.info("astrum: Curios anti-strip listeners armed for '{}'", SLOT_ID);
        } catch (Throwable t) {
            Astrum.LOGGER.warn("astrum: failed to arm Curios anti-strip listeners; tick-anchor guard still active: {}",
                    t.toString());
        }
    }

    private static Object resolveDynamicStacks(LivingEntity entity) throws ReflectiveOperationException {
        Object invOptObj = getCuriosInventoryMethod.invoke(null, entity);
        if (!(invOptObj instanceof Optional<?> invOpt) || invOpt.isEmpty()) {
            return null;
        }
        Object inv = invOpt.get();
        Object handlerOptObj = getStacksHandlerMethod.invoke(inv, SLOT_ID);
        if (!(handlerOptObj instanceof Optional<?> handlerOpt) || handlerOpt.isEmpty()) {
            return null;
        }
        return getStacksMethod.invoke(handlerOpt.get());
    }

    private static boolean isSignatureWeapon(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(AstrumItems.CHARACTER_WEAPON.get());
    }

    private static void ensureInit() {
        if (initialized) {
            return;
        }
        synchronized (CuriosWeaponCompat.class) {
            if (initialized) {
                return;
            }
            try {
                if (ModList.get() != null && ModList.get().isLoaded("curios")) {
                    Class<?> curiosApi = Class.forName("top.theillusivec4.curios.api.CuriosApi");
                    Class<?> invClass = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
                    Class<?> stacksHandlerClass = Class.forName("top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler");
                    Class<?> dynamicStacksClass = Class.forName("top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler");
                    getCuriosInventoryMethod = curiosApi.getMethod("getCuriosInventory", LivingEntity.class);
                    getStacksHandlerMethod = invClass.getMethod("getStacksHandler", String.class);
                    getStacksMethod = stacksHandlerClass.getMethod("getStacks");
                    getSlotsMethod = dynamicStacksClass.getMethod("getSlots");
                    growMethod = dynamicStacksClass.getMethod("grow", int.class);
                    getStackInSlotMethod = dynamicStacksClass.getMethod("getStackInSlot", int.class);
                    setStackInSlotMethod = dynamicStacksClass.getMethod("setStackInSlot", int.class, ItemStack.class);
                    setPreviousStackInSlotMethod = dynamicStacksClass.getMethod(
                            "setPreviousStackInSlot", int.class, ItemStack.class);
                    available = true;
                    Astrum.LOGGER.info("astrum: Curios detected — dedicated '{}' signature weapon slot active", SLOT_ID);
                }
            } catch (Throwable t) {
                available = false;
                Astrum.LOGGER.warn("astrum: Curios detected but reflection bind failed; falling back cleanly: {}", t.toString());
            } finally {
                initialized = true;
            }
        }
    }
}

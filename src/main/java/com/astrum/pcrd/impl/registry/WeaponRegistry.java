package com.astrum.pcrd.impl.registry;

import com.astrum.pcrd.Astrum;
import com.astrum.pcrd.api.v1.AstrumApi;
import com.astrum.pcrd.api.v1.RegistryKeys;
import com.astrum.pcrd.api.v1.WeaponDef;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.Lifecycle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;
import org.jetbrains.annotations.ApiStatus;

/**
 * Bootstrap and defensive loading of the {@code astrum:weapon} datapack registry.
 *
 * <p>Mirrors {@link CharacterRegistry}: lenient codec prevents one broken weapon JSON from aborting
 * world load, and valid entries are published to {@link AstrumApi#weapons()} on both server and client.
 */
@ApiStatus.Internal
public final class WeaponRegistry {

    public static final WeaponDef INVALID = new WeaponDef(
            0,
            ResourceLocation.fromNamespaceAndPath(Astrum.MOD_ID, "invalid"),
            "<invalid>",
            "",
            WeaponDef.Style.MELEE,
            new WeaponDef.Stats(0.0, -2.4, 0.0, 0.0, 0.0, 0.0, 14, "#FFD452"),
            WeaponDef.Resonance.NEUTRAL,
            List.of());

    public static final Codec<WeaponDef> LENIENT_CODEC =
            Codec.of(WeaponDef.CODEC, WeaponRegistry::decodeLenient);

    private WeaponRegistry() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(DataPackRegistryEvent.NewRegistry.class, WeaponRegistry::onNewRegistry);
        NeoForge.EVENT_BUS.addListener(TagsUpdatedEvent.class, WeaponRegistry::onTagsUpdated);
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, WeaponRegistry::onServerStopped);
    }

    private static void onNewRegistry(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(RegistryKeys.WEAPONS, LENIENT_CODEC, LENIENT_CODEC);
    }

    private static void onTagsUpdated(TagsUpdatedEvent event) {
        event.getRegistryAccess().registry(RegistryKeys.WEAPONS).ifPresent(loaded -> {
            Salvage salvage = salvage(loaded.entrySet());
            if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
                for (ResourceLocation skipped : salvage.skipped()) {
                    Astrum.LOGGER.warn("astrum: weapon {} skipped: invalid definition", skipped);
                }
                Astrum.LOGGER.info("astrum: {} signature weapon(s) loaded", salvage.valid().size());
            }
            AstrumApi.bindWeapons(salvage.skipped().isEmpty() ? loaded : copyOf(salvage.valid()));
        });
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        AstrumApi.unbindWeapons();
    }

    public static Salvage salvage(Collection<Map.Entry<ResourceKey<WeaponDef>, WeaponDef>> entries) {
        Map<ResourceKey<WeaponDef>, WeaponDef> valid = new LinkedHashMap<>();
        List<ResourceLocation> skipped = new ArrayList<>();
        for (Map.Entry<ResourceKey<WeaponDef>, WeaponDef> entry : entries) {
            if (isInvalid(entry.getValue())) {
                skipped.add(entry.getKey().location());
            } else {
                valid.put(entry.getKey(), entry.getValue());
            }
        }
        return new Salvage(valid, skipped);
    }

    private static boolean isInvalid(WeaponDef def) {
        return def == null || def == INVALID || INVALID.equals(def) || def.schemaVersion() <= 0
                || def.displayName().isBlank();
    }

    private static Registry<WeaponDef> copyOf(Map<ResourceKey<WeaponDef>, WeaponDef> entries) {
        MappedRegistry<WeaponDef> registry = new MappedRegistry<>(RegistryKeys.WEAPONS, Lifecycle.stable());
        entries.forEach((key, def) -> registry.register(key, def, RegistrationInfo.BUILT_IN));
        return registry.freeze();
    }

    private static <T> DataResult<Pair<WeaponDef, T>> decodeLenient(DynamicOps<T> ops, T input) {
        DataResult<Pair<WeaponDef, T>> strict = WeaponDef.CODEC.decode(ops, input);
        if (strict.error().isEmpty()) {
            return strict;
        }
        Astrum.LOGGER.debug("astrum: weapon entry failed to decode: {}",
                strict.error().map(DataResult.Error::message).orElse("unknown error"));
        return DataResult.success(Pair.of(INVALID, input));
    }

    public record Salvage(Map<ResourceKey<WeaponDef>, WeaponDef> valid, List<ResourceLocation> skipped) {
    }
}

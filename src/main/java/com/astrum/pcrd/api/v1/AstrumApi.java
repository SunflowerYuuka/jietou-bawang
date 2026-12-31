package com.astrum.pcrd.api.v1;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * The single facade of {@code api.v1} (spec §9.2 A4).
 *
 * <p>The character registry is a NeoForge datapack registry, so it only exists while a world is
 * loaded. What {@link #characters()} returns therefore tracks the world lifecycle exactly:
 *
 * <ul>
 *   <li><b>Before any world has loaded</b> — {@link Optional#empty()}, never {@code null} and never
 *       a half-built registry.</li>
 *   <li><b>While a world is loaded</b> — the registry the implementation bound, containing only
 *       definitions that decoded cleanly (spec §9.2 A6).</li>
 *   <li><b>After the world is left or the server stops</b> — {@link Optional#empty()} again. The
 *       binding is dropped rather than left pointing at a closed world's data, so a caller that
 *       read {@code empty()} knows to wait for the next load instead of acting on stale entries.</li>
 * </ul>
 *
 * <p>Callers should treat {@link Optional#empty()} as "no character data right now", not as an
 * error, and re-read the facade rather than caching it across worlds.
 */
@ApiStatus.Experimental
public final class AstrumApi {

    private static volatile Registry<CharacterDef> characters;
    private static volatile Registry<WeaponDef> weapons;
    private static volatile Map<ResourceLocation, WeaponDef> weaponsByCharacter = Map.of();

    private AstrumApi() {
    }

    /**
     * {@return every character definition loaded in the current world, or empty outside one}
     *
     * <p>The registry only ever contains definitions that decoded cleanly: entries whose JSON was
     * broken are skipped and logged, never surfaced here (spec §9.2 A6). Note that this covers
     * <em>semantic</em> problems only — see {@code CharacterRegistry.LENIENT_CODEC} for the exact
     * boundary.
     */
    public static Optional<Registry<CharacterDef>> characters() {
        return Optional.ofNullable(characters);
    }

    /**
     * {@return every weapon definition loaded in the current world, or empty outside one}
     */
    public static Optional<Registry<WeaponDef>> weapons() {
        return Optional.ofNullable(weapons);
    }

    /**
     * {@return the signature weapon bound to {@code characterId}, if loaded}
     *
     * @param characterId the character's registry id, e.g. {@code astrum:pecorine}
     */
    public static Optional<WeaponDef> weaponForCharacter(ResourceLocation characterId) {
        if (characterId == null) {
            return Optional.empty();
        }
        WeaponDef direct = weaponsByCharacter.get(characterId);
        if (direct != null) {
            return Optional.of(direct);
        }
        Registry<WeaponDef> reg = weapons;
        return reg == null ? Optional.empty() : Optional.ofNullable(reg.get(characterId));
    }

    /**
     * Publishes the loaded character registry to {@link #characters()}.
     *
     * <p>Implementation detail, called by {@code impl.registry} after each datapack load.
     *
     * @param registry the freshly loaded registry, never {@code null}
     */
    @ApiStatus.Internal
    public static void bind(Registry<CharacterDef> registry) {
        characters = Objects.requireNonNull(registry, "registry");
    }

    /**
     * Publishes the loaded signature weapon registry to {@link #weapons()}.
     */
    @ApiStatus.Internal
    public static void bindWeapons(Registry<WeaponDef> registry) {
        Registry<WeaponDef> nonNull = Objects.requireNonNull(registry, "registry");
        Map<ResourceLocation, WeaponDef> index = new java.util.LinkedHashMap<>();
        nonNull.entrySet().forEach(e -> {
            WeaponDef def = e.getValue();
            if (def != null && def.characterId() != null) {
                index.put(def.characterId(), def);
            }
        });
        weaponsByCharacter = Map.copyOf(index);
        weapons = nonNull;
    }

    /**
     * Drops the published registries, so {@link #characters()} and {@link #weapons()} are empty again.
     */
    @ApiStatus.Internal
    public static void unbind() {
        characters = null;
        unbindWeapons();
    }

    /**
     * Drops the published weapon registry.
     */
    @ApiStatus.Internal
    public static void unbindWeapons() {
        weapons = null;
        weaponsByCharacter = Map.of();
    }
}

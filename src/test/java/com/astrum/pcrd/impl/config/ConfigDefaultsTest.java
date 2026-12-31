package com.astrum.pcrd.impl.config;

import com.astrum.pcrd.impl.client.WheelGeometry;
import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.io.ParsingMode;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.electronwill.nightconfig.toml.TomlWriter;
import net.neoforged.neoforge.common.ModConfigSpec;
import java.io.StringWriter;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins the <b>first write</b> of the two config files: what NeoForge produces when no TOML exists
 * yet, and whether every key from spec §8.2 / §8.3 is there with the documented default.
 *
 * <h2>Why this is a real test and not a formality</h2>
 * {@code ConfigTracker.createDefaultConfig} calls {@code IConfigSpec.correct(config)} on an
 * <em>empty</em> config, and {@code correct} probes each option with {@code test(null)} before
 * deciding it is missing. Anything in a validator that cannot survive {@code null} therefore throws
 * during world start-up, before the file is written:
 *
 * <pre>
 * java.lang.NullPointerException: Exception in server tick loop
 *   at java.util.ImmutableCollections$ListN.indexOf
 *   at net.neoforged.neoforge.common.ModConfigSpec$ValueSpec.test
 *   at net.neoforged.neoforge.common.ModConfigSpec.correct
 *   at net.neoforged.fml.config.ConfigTracker.createDefaultConfig
 * </pre>
 *
 * That is exactly what {@code Builder#defineInList(path, default, List.of(...))} does, because
 * {@code List.of(...).contains(null)} throws instead of answering {@code false}. It is invisible to
 * any test that only reads defaults, since {@code get()} never consults a validator — hence this
 * test drives {@code correct} the same way the loader does.
 *
 * <p>The defaults are asserted through a TOML round-trip rather than through {@code .get()}: the
 * round-trip proves the value that actually lands in the file an operator opens, which is the thing
 * spec §8.2 describes.
 */
class ConfigDefaultsTest {

    /** The config as NeoForge builds it for a save that has no {@code astrum-server.toml} yet. */
    private static CommentedConfig writtenDefaults(net.neoforged.neoforge.common.ModConfigSpec spec) {
        // Same container type and the same call as ConfigTracker.createDefaultConfig.
        CommentedConfig config = TomlFormat.instance().createConfig();
        spec.correct(config);
        return config;
    }

    private static String toToml(CommentedConfig config) {
        StringWriter out = new StringWriter();
        new TomlWriter().write(config, out);
        return out.toString();
    }

    /** Re-reads the generated text so assertions see what an operator's file really says. */
    private static CommentedConfig reload(String text) {
        CommentedConfig config = TomlFormat.instance().createConfig();
        TomlFormat.instance().createParser().parse(
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), config, ParsingMode.REPLACE);
        return config;
    }

    @Test
    void freshServerConfigIsWrittenWithoutThrowing() {
        assertDoesNotThrow(() -> writtenDefaults(ServerConfig.SPEC),
                "写默认配置时不得抛异常：ConfigTracker 用空配置调 correct()，校验器必须容忍 null");
    }

    @Test
    void freshClientConfigIsWrittenWithoutThrowing() {
        assertDoesNotThrow(() -> writtenDefaults(ClientConfig.SPEC));
    }

    @Test
    void serverTomlHasEverySpecSection() {
        String text = toToml(writtenDefaults(ServerConfig.SPEC));
        for (String section : new String[] { "[balance]", "[ub]", "[multiplayer]", "[world]" }) {
            assertTrue(text.contains(section), "生成的 toml 缺少小节 " + section + "\n" + text);
        }
    }

    @Test
    void clientTomlHasEverySpecSection() {
        String text = toToml(writtenDefaults(ClientConfig.SPEC));
        for (String section : new String[] { "[wheel]", "[hud]", "[effect]" }) {
            assertTrue(text.contains(section), "生成的 toml 缺少小节 " + section + "\n" + text);
        }
    }

    @Test
    void serverDefaultsMatchSpec() {
        CommentedConfig toml = reload(toToml(writtenDefaults(ServerConfig.SPEC)));

        assertEquals(true, toml.get("balance.enableDiminishingReturns"));
        assertEquals(0.7, toml.<Number>get("balance.diminishingBase").doubleValue(), 1e-9);

        assertEquals(100, toml.<Number>get("ub.ubGlobalCooldownTicks").intValue());
        assertEquals(1.0, toml.<Number>get("ub.ubChargePerDamage").doubleValue(), 1e-9);
        assertEquals(0.33, toml.<Number>get("ub.ubChargePerDamageTaken").doubleValue(), 1e-9);
        assertEquals(20.0, toml.<Number>get("ub.ubChargePerKill").doubleValue(), 1e-9);
        assertEquals(0.2, toml.<Number>get("ub.ubChargePerSecond").doubleValue(), 1e-9);

        assertEquals("ALL_PLAYERS", toml.get("multiplayer.allyMode"));
        assertEquals(20, toml.<Number>get("multiplayer.areaChargePairCooldownTicks").intValue());
        assertEquals(6.0, toml.<Number>get("multiplayer.areaChargeReceiveCapPerSecond").doubleValue(), 1e-9);

        assertEquals(100, toml.<Number>get("balance.stackTtlTicks").intValue());
        assertEquals(40, toml.<Number>get("balance.comboWindowTicks").intValue());

        assertEquals(true, toml.get("world.enableGuildhouse"));
        assertEquals(true, toml.get("world.enableClanBattle"));
        assertEquals(60, toml.<Number>get("world.teleportWarmupTicks").intValue());
        assertEquals(true, toml.get("world.guildhouseProtection"));
        assertEquals(true, toml.get("world.autoClaimFtbChunks"));
        assertEquals(true, toml.get("world.singlePlayerSleepRefresh"));
    }

    @Test
    void clientDefaultsMatchSpec() {
        CommentedConfig toml = reload(toToml(writtenDefaults(ClientConfig.SPEC)));

        // Spec §5.5/§8.3 after the 2026-11-12 playtest: 0.27 radius (was 0.40), then alpha 0.75 (was
        // 0.55, and 0.30 before that) after the second look at it in a real game — 0.55 still read as
        // transparent over a busy background, and the clamp window is now the declared 0.00 ~ 1.00.
        assertEquals(0.27, toml.<Number>get("wheel.wheelScale").doubleValue(), 1e-9);
        assertEquals(0.75, toml.<Number>get("wheel.wheelOpacity").doubleValue(), 1e-9);
        // The player picks the layout (spec §5.5); the shipped default is the filled disc the human chose.
        assertEquals("DISC", toml.get("wheel.wheelMode"));

        // [hud] holds spec §7's "位置可配置、可整体关闭" — not in §8.3's sketch, added with the HUD itself.
        assertEquals(true, toml.get("hud.enableUbHud"));
        assertEquals("BOTTOM_LEFT", toml.get("hud.hudAnchor"));
        assertEquals(0, toml.<Number>get("hud.hudOffsetX").intValue());
        assertEquals(0, toml.<Number>get("hud.hudOffsetY").intValue());

        // [effect] is the 2026-11-13 addition: 使用UB仅展示特效. On by default, because the effect *is*
        // the ultimate's visible half now that no entity is drawn.
        assertEquals(true, toml.get("effect.enableUbCastEffect"));
        assertEquals(true, toml.get("effect.enableUbBanner"));
    }

    /**
     * The declared range of a numeric option must be the range the code actually honours (spec §8.3:
     * 配置声明的范围必须等于代码实际允许的范围，否则界面会骗人).
     *
     * <p>This is the assertion the {@code wheelOpacity} defect was missing and that {@code wheelScale}
     * then repeated: the file declared {@code 0.0 ~ 1.0} while {@code WheelGeometry.clampRadiusFraction}
     * rewrote everything into 0.20–0.33, so a player who typed {@code 0.8} silently got {@code 0.33}.
     * The clamp window is a deliberate §5.5 design decision, so the declaration is what moves — and it
     * now moves to <em>the clamp's own constants</em>, so the two cannot drift apart again.
     *
     * <p>Read out of the spec through {@code ValueSpec.getRange()}, i.e. the range NeoForge itself
     * enforces when the file is loaded, not a copy of the numbers in a comment.
     */
    @Test
    void theDeclaredWheelScaleWindowIsTheOneTheClampEnforces() {
        ModConfigSpec.Range<Double> range = ClientConfig.WHEEL.wheelScale.getSpec().getRange();
        assertEquals(WheelGeometry.RADIUS_FRACTION_MIN, range.getMin(), 1e-9,
                "wheelScale must declare the clamp's own lower bound");
        assertEquals(WheelGeometry.RADIUS_FRACTION_MAX, range.getMax(), 1e-9,
                "wheelScale must declare the clamp's own upper bound");
        // Both ends of the declared window are legal values and must arrive unchanged: that is exactly
        // what "the declaration is the truth" means.
        assertEquals(0.20, WheelGeometry.clampRadiusFraction(0.20), 1e-9);
        assertEquals(0.33, WheelGeometry.clampRadiusFraction(0.33), 1e-9);
        assertEquals(0.27, WheelGeometry.clampRadiusFraction(
                        (Double) ClientConfig.WHEEL.wheelScale.getSpec().getDefault()), 1e-9,
                "the default has to be inside the window it is declared in");
    }

    /** The same rule for the other double, which was fixed in the previous round (0.00 ~ 1.00). */
    @Test
    void theDeclaredWheelOpacityWindowIsTheOneTheClampEnforces() {
        ModConfigSpec.Range<Double> range = ClientConfig.WHEEL.wheelOpacity.getSpec().getRange();
        assertEquals(WheelGeometry.BAND_ALPHA_MIN, range.getMin(), 1e-9);
        assertEquals(WheelGeometry.BAND_ALPHA_MAX, range.getMax(), 1e-9);
        assertEquals(0.0, WheelGeometry.clampAlpha(range.getMin()), 1e-9);
        assertEquals(1.0, WheelGeometry.clampAlpha(range.getMax()), 1e-9);
    }

    /**
     * Every leaf key the server file contains, exactly — not just the sections.
     *
     * <p>This is the strict half of the spec check: an accidental extra option anywhere in the file is
     * as much a spec violation as a missing one, and a section-only comparison would happily accept a
     * new key inside {@code [balance]}. Adding {@code stackTtlTicks} and {@code comboWindowTicks} to
     * spec §8.2 therefore required this list to grow too, in that order: spec first, then the test.
     */
    @Test
    void theServerConfigHasExactlyTheSpecKeys() {
        assertEquals(Set.of(
                "balance.enableDiminishingReturns",
                "balance.diminishingBase",
                "balance.stackTtlTicks",
                "balance.comboWindowTicks",
                "ub.ubGlobalCooldownTicks",
                "ub.ubChargePerDamage",
                "ub.ubChargePerDamageTaken",
                "ub.ubChargePerKill",
                "ub.ubChargePerSecond",
                "multiplayer.allyMode",
                "multiplayer.areaChargePairCooldownTicks",
                "multiplayer.areaChargeReceiveCapPerSecond",
                "world.enableGuildhouse",
                "world.enableClanBattle",
                "world.teleportWarmupTicks",
                "world.guildhouseProtection",
                "world.autoClaimFtbChunks",
                "world.singlePlayerSleepRefresh",
                "weapon.antiStrip",
                "weapon.antiSilence"),
                leafKeys(writtenDefaults(ServerConfig.SPEC)));
    }

    /**
     * The client file, key for key.
     *
     * <p>The counterpart of {@link #theServerConfigHasExactlyTheSpecKeys()}, and the reason
     * {@code [camera]} can no longer come back: a section that promises a mechanism nobody implemented
     * (there is no camera code at all) is a key the config screen shows and the game ignores, which is
     * exactly what this project calls a lie in the UI. Adding one has to fail here first.
     */
    @Test
    void theClientConfigHasExactlyTheSpecKeys() {
        assertEquals(Set.of(
                "wheel.wheelScale",
                "wheel.wheelOpacity",
                "wheel.wheelMode",
                "hud.enableUbHud",
                "hud.hudAnchor",
                "hud.hudOffsetX",
                "hud.hudOffsetY",
                "effect.enableUbCastEffect",
                "effect.enableUbBanner"),
                leafKeys(writtenDefaults(ClientConfig.SPEC)));
    }

    @Test
    void noKeysBeyondSpec() {
        assertEquals(Set.of("balance", "ub", "multiplayer", "world", "weapon"),
                topLevelKeys(writtenDefaults(ServerConfig.SPEC)));
        assertEquals(Set.of("wheel", "hud", "effect"),
                topLevelKeys(writtenDefaults(ClientConfig.SPEC)));
    }

    /**
     * {@return the dotted paths of every leaf (non-table) key of a config}
     *
     * <p>Walks {@code entrySet()} recursively rather than {@code valueMap()}, which is deprecated in
     * nightconfig 3.8.3 — using it would put a warning in the build output.
     */
    private static Set<String> leafKeys(CommentedConfig config) {
        Set<String> keys = new TreeSet<>();
        collectLeaves("", config, keys);
        return keys;
    }

    private static void collectLeaves(String prefix, CommentedConfig config, Set<String> into) {
        for (var entry : config.entrySet()) {
            String path = prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey();
            if (entry.getValue() instanceof CommentedConfig child) {
                collectLeaves(path, child, into);
            } else {
                into.add(path);
            }
        }
    }

    /**
     * {@return the top-level key names of a config}
     *
     * <p>Walks {@code entrySet()} rather than {@code valueMap()}, which is deprecated in
     * nightconfig 3.8.3 — using it would put a warning in the build output.
     */
    private static Set<String> topLevelKeys(CommentedConfig config) {
        Set<String> keys = new TreeSet<>();
        for (var entry : config.entrySet()) {
            keys.add(entry.getKey());
        }
        return keys;
    }
}

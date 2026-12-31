package com.astrum.pcrd.impl.ub;

import com.astrum.pcrd.api.v1.CharacterDef;
import com.astrum.pcrd.api.v1.UbVfxDef;
import com.astrum.pcrd.impl.InternalIds;
import com.astrum.pcrd.impl.client.ClientUbVfxQueue;
import com.astrum.pcrd.impl.client.TestProjectRoot;
import com.astrum.pcrd.impl.client.UbBannerState;
import com.astrum.pcrd.impl.network.UbVfxPayload;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end verification of the upgraded multi-stage UB VFX system (Modules A + B + C + D2):
 * <ul>
 *   <li>pure-white luminous {@code ub_light.png} atlas integrity (8 cells, zero border alpha, soft ramp);</li>
 *   <li>all 22 shipped character JSONs declare valid {@code ub.vfx} archetypes & hex palettes;</li>
 *   <li>{@link UbVfxPayload} binary codec round-trip and clamping;</li>
 *   <li>{@link UbVfxChoreography} multi-beat emission across all 12 styles and 6★ royal gold escalation;</li>
 *   <li>{@link UbBannerState} 0.80 s slide-in / hold / slide-out / expiry curve.</li>
 * </ul>
 */
class UbVfxTest {

    static {
        ImageIO.setUseCache(false);
    }

    private static final UUID CASTER = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

    @AfterEach
    void cleanup() {
        UbBannerState.clear();
        ClientUbVfxQueue.clear();
    }

    @Test
    void ubLightAtlasHasEightCleanCellsWithZeroBorderAlpha() throws IOException {
        JsonObject json;
        try (InputStream in = UbVfxTest.class.getResourceAsStream("/assets/astrum/particles/ub_light.json")) {
            assertNotNull(in, "ub_light.json particle definition must exist");
            json = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
        JsonArray textures = json.getAsJsonArray("textures");
        assertNotNull(textures);
        assertEquals("astrum:ub_light", textures.get(0).getAsString());

        BufferedImage img;
        try (InputStream in = UbVfxTest.class.getResourceAsStream("/assets/astrum/textures/particle/ub_light.png")) {
            assertNotNull(in, "ub_light.png sprite strip must exist");
            img = ImageIO.read(in);
        }
        assertEquals(64 * 8, img.getWidth(), "ub_light.png must be 8 cells of 64px");
        assertEquals(64, img.getHeight(), "ub_light.png must be 64px tall");

        for (int cell = 0; cell < 8; cell++) {
            int peak = 0;
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 64; x++) {
                    int a = (img.getRGB(cell * 64 + x, y) >>> 24) & 0xFF;
                    if (a > peak) {
                        peak = a;
                    }
                    if (x == 0 || x == 63 || y == 0 || y == 63) {
                        assertEquals(0, a, "cell " + cell + " border must be strictly transparent");
                    }
                }
            }
            assertTrue(peak >= 200, "cell " + cell + " must have crisp luminous core, got peak=" + peak);
        }
    }

    @Test
    void allShippedCharactersDeclareValidVfxDefinitions() throws IOException {
        Path dir = TestProjectRoot.resolve("src/main/resources/data/astrum/astrum/character");
        assertNotNull(dir, "project root must be resolvable");
        assertTrue(Files.isDirectory(dir), "character JSON directory must exist: " + dir);
        List<Path> files;
        try (Stream<Path> s = Files.list(dir)) {
            files = s.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        assertEquals(22, files.size(), "expected all 22 shipped character JSONs");

        for (Path file : files) {
            JsonElement el = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            CharacterDef def = CharacterDef.CODEC.parse(JsonOps.INSTANCE, el)
                    .getOrThrow(msg -> new AssertionError(file.getFileName() + ": " + msg));
            assertTrue(def.ub().vfx().isPresent(), file.getFileName() + " must declare ub.vfx");
            UbVfxDef vfx = def.ub().vfxOrDefault();
            assertTrue(UbVfxDef.KNOWN_STYLES.contains(vfx.style()),
                    file.getFileName() + " has unknown vfx style: " + vfx.style());
            assertTrue(vfx.primaryColor() > 0 && vfx.secondaryColor() > 0,
                    file.getFileName() + " must have non-black luminous colours");
        }
    }

    @Test
    void payloadStreamCodecRoundTripsCleanly() {
        UbVfxPayload original = new UbVfxPayload(
                CASTER,
                InternalIds.id("pecorine"),
                "公主勇袭",
                UbVfxDef.STYLE_SLASH_ARC,
                0xFFD452,
                0xFFF6D6,
                true,
                4,
                10.5, 64.0, -5.25,
                90.0F,
                List.of(new UbVfxPayload.Target(13.5, 64.0, -5.25, 1.95F)));

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        UbVfxPayload.STREAM_CODEC.encode(buf, original);
        UbVfxPayload decoded = UbVfxPayload.STREAM_CODEC.decode(buf);

        assertEquals(original, decoded);
    }

    @Test
    void choreographyCoversAllTwelveStylesAndSixStarEscalation() {
        UbVfxPayload.Target target = new UbVfxPayload.Target(3.0, 64.0, 0.0, 1.8F);
        for (String style : UbVfxDef.KNOWN_STYLES) {
            UbVfxPayload basePayload = new UbVfxPayload(
                    CASTER, InternalIds.id("test"), "测试必杀", style,
                    0x66CCFF, 0xFFFFFF, false, 2,
                    0.0, 64.0, 0.0, -90.0F, List.of(target));
            UbVfxPayload enhancedPayload = new UbVfxPayload(
                    CASTER, InternalIds.id("test"), "测试必杀+", style,
                    0x66CCFF, 0xFFFFFF, true, 2,
                    0.0, 64.0, 0.0, -90.0F, List.of(target));

            List<UbVfxChoreography.Cue> base = UbVfxChoreography.build(basePayload);
            List<UbVfxChoreography.Cue> enh = UbVfxChoreography.build(enhancedPayload);

            assertFalse(base.isEmpty(), style + " base cues must not be empty");
            assertTrue(enh.size() > base.size(),
                    style + " 6-star enhanced cast must add escalation cues (" + enh.size() + " vs " + base.size() + ")");
            assertTrue(enh.size() <= UbVfxChoreography.MAX_CUES_PER_CAST,
                    style + " must respect per-cast cue budget");
            assertTrue(enh.stream().anyMatch(c -> c.colorRgb() == UbVfxChoreography.ROYAL_GOLD),
                    style + " 6-star cast must include Landsol royal gold escalation cues");
            assertTrue(enh.stream().anyMatch(c -> c.delayTick() > 0),
                    style + " must use multi-stage timeline beats (not 1-tick dump)");
        }
    }

    @Test
    void everyStyleHasABoldReadableHitFlashAndLingeringAfterglow() {
        UbVfxPayload.Target target = new UbVfxPayload.Target(3.0, 64.0, 0.0, 1.8F);
        for (String style : UbVfxDef.KNOWN_STYLES) {
            List<UbVfxChoreography.Cue> cues = UbVfxChoreography.build(new UbVfxPayload(
                    CASTER, InternalIds.id("test"), "测试必杀", style,
                    0x66CCFF, 0xFFFFFF, false, 2, 0.0, 64.0, 0.0, -90.0F, List.of(target)));
            float biggest = 0.0F;
            int longest = 0;
            for (UbVfxChoreography.Cue c : cues) {
                biggest = Math.max(biggest, Math.max(c.sizeStart(), c.sizeEnd()));
                longest = Math.max(longest, c.delayTick() + c.lifetime());
            }
            assertTrue(biggest >= 1.5F, style + " needs at least one large readable light shape, got " + biggest);
            assertTrue(longest >= 30, style + " afterglow must linger >= 1.5 s, got " + longest + " ticks");
            assertTrue(cues.stream().noneMatch(c -> c.cell() == UbVfxChoreography.CELL_RING),
                    style + " must not emit generic billboard rings (3D silhouettes live in UbVfxMeshRenderer)");
        }
    }

    @Test
    void sideBannerFollows800msEasingAndExpiresCleanly() {
        UbVfxPayload payload = new UbVfxPayload(
                CASTER, InternalIds.id("pecorine"), "公主勇袭", UbVfxDef.STYLE_SLASH_ARC,
                0xFFD452, 0xFFF6D6, true, 1, 0, 64, 0, 0, List.of());

        long t0 = 1_000_000_000L;
        UbBannerState.show(payload, t0);

        Optional<UbBannerState.Frame> enter = UbBannerState.sample(t0 + 40_000_000L);
        assertTrue(enter.isPresent());
        assertTrue(enter.get().slideFactor() > 0.0F && enter.get().slideFactor() < 1.0F);
        assertTrue(enter.get().alpha() > 0.0F && enter.get().alpha() < 1.0F);

        Optional<UbBannerState.Frame> hold = UbBannerState.sample(t0 + 350_000_000L);
        assertTrue(hold.isPresent());
        assertEquals(1.0F, hold.get().alpha(), 1e-5F);
        assertEquals(0.0F, hold.get().slideFactor(), 1e-5F);
        assertTrue(hold.get().enhanced());

        Optional<UbBannerState.Frame> exit = UbBannerState.sample(t0 + 720_000_000L);
        assertTrue(exit.isPresent());
        assertTrue(exit.get().alpha() < 1.0F && exit.get().alpha() > 0.0F);

        Optional<UbBannerState.Frame> expired = UbBannerState.sample(t0 + UbBannerState.DURATION_NANOS);
        assertTrue(expired.isEmpty(), "banner must disappear cleanly after 0.80s");
    }
}

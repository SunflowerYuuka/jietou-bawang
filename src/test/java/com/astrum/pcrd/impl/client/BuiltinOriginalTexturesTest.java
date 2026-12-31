package com.astrum.pcrd.impl.client;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the 100% original built-in textures shipped in {@code src/main/builtin_resources} so that the
 * core mod renders complete, cohesive art with zero placeholder screens or missing-texture checkerboards
 * even when {@code astrum-assets.zip} is not installed.
 */
class BuiltinOriginalTexturesTest {

    static {
        ImageIO.setUseCache(false);
    }

    private static Path builtinTexturesRoot() {
        Path root = TestProjectRoot.resolve("src/main/builtin_resources/assets/astrum/textures");
        assertNotNull(root, "builtin_resources textures directory must exist");
        assertTrue(Files.isDirectory(root), "expected directory: " + root);
        return root;
    }

    private static Path officialTexturesRoot() {
        return TestProjectRoot.resolve("src/main/resources/assets/astrum/textures");
    }

    private static String sha256(Path file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(Files.readAllBytes(file));
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void builtinArtCoversAllPackOnlySurfacesWithValidDimensions() throws IOException {
        Path root = builtinTexturesRoot();
        long portraits;
        try (var s = Files.list(root.resolve("gui/portrait"))) {
            portraits = s.filter(p -> p.toString().endsWith(".png")).count();
        }
        assertEquals(88, portraits, "22 characters x 4 portrait variants (base, 1, 3, 6)");

        long stills;
        try (var s = Files.list(root.resolve("gui/still"))) {
            stills = s.filter(p -> p.toString().endsWith(".png")).count();
        }
        assertEquals(44, stills, "22 characters x 2 stills (3*, 6*)");

        long skillIcons;
        try (var s = Files.list(root.resolve("gui/skillicon"))) {
            skillIcons = s.filter(p -> p.toString().endsWith(".png")).count();
        }
        assertEquals(88, skillIcons, "22 characters x 4 skill icons in builtin_resources");

        long cards;
        try (var s = Files.list(root.resolve("item"))) {
            cards = s.filter(p -> p.getFileName().toString().startsWith("card_") && p.toString().endsWith(".png")).count();
        }
        assertEquals(22, cards, "22 per-character card icons");

        assertImageSize(root.resolve("item/character_card.png"), 64, 64);
        assertImageSize(root.resolve("item/memory_token.png"), 32, 32);
        assertImageSize(root.resolve("mob_effect/counter.png"), 16, 16);
        assertImageSize(root.resolve("mob_effect/spirit.png"), 16, 16);
        assertImageSize(root.resolve("gui/book_panel.png"), 48, 48);
        assertImageSize(root.resolve("gui/ub_gauge_track.png"), 256, 24);
        assertImageSize(root.resolve("gui/ub_gauge_fill.png"), 256, 24);
        assertImageSize(root.resolve("particle/ub_mote.png"), 384, 64);
        assertImageSize(root.resolve("particle/ub_spark.png"), 640, 64);
    }

    @Test
    void builtinParticlesHaveSoftTransparentBorders() throws IOException {
        Path root = builtinTexturesRoot();
        for (String name : List.of("ub_mote", "ub_spark")) {
            BufferedImage img = ImageIO.read(root.resolve("particle/" + name + ".png").toFile());
            assertNotNull(img, name);
            int cells = img.getWidth() / 64;
            for (int c = 0; c < cells; c++) {
                int peak = 0;
                for (int y = 0; y < 64; y++) {
                    for (int x = 0; x < 64; x++) {
                        int a = (img.getRGB(c * 64 + x, y) >>> 24) & 0xFF;
                        if (x == 0 || x == 63 || y == 0 || y == 63) {
                            assertEquals(0, a, name + " cell " + c + " border must be transparent");
                        }
                        if (x == 1 || x == 62 || y == 1 || y == 62 || x == 2 || x == 61 || y == 2 || y == 61) {
                            assertTrue(a <= 24, name + " cell " + c + " outer fade ring too opaque: " + a);
                        }
                        if (a > peak) {
                            peak = a;
                        }
                    }
                }
                assertTrue(peak >= 96, name + " cell " + c + " peak alpha too low: " + peak);
            }
        }
    }

    @Test
    void builtinArtIsOriginalAndNeverCopiesOfficialTextures() throws IOException {
        Path builtin = builtinTexturesRoot();
        Path official = officialTexturesRoot();
        if (official == null || !Files.isDirectory(official)) {
            return;
        }
        int compared = 0;
        try (var stream = Files.walk(builtin)) {
            for (Path file : stream.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".png")).toList()) {
                Path rel = builtin.relativize(file);
                Path counterpart = official.resolve(rel);
                if (Files.isRegularFile(counterpart)) {
                    assertNotEquals(sha256(counterpart), sha256(file),
                            "builtin original art must never duplicate official Cygames art: " + rel);
                    compared++;
                }
            }
        }
        assertTrue(compared > 0 || !Files.exists(official.resolve("gui/book_panel.png")));
    }

    private static void assertImageSize(Path file, int w, int h) throws IOException {
        assertTrue(Files.isRegularFile(file), "missing builtin texture: " + file);
        BufferedImage img = ImageIO.read(file.toFile());
        assertNotNull(img, "invalid PNG: " + file);
        assertEquals(w, img.getWidth(), file + " width");
        assertEquals(h, img.getHeight(), file + " height");
    }
}

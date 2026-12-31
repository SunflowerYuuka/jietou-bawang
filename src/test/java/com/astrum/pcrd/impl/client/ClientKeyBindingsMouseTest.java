package com.astrum.pcrd.impl.client;

import com.mojang.blaze3d.platform.InputConstants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins that binding UB cast / preset / config keys to mouse buttons — specifically side buttons
 * {@code GLFW_MOUSE_BUTTON_4} and {@code GLFW_MOUSE_BUTTON_5} — matches through
 * {@code matches*Mouse} and does not falsely match keyboard keys (and vice versa).
 */
class ClientKeyBindingsMouseTest {

    @AfterEach
    void restoreDefaults() {
        ClientKeyBindings.UB_CAST.setKey(ClientKeyBindings.UB_CAST.getDefaultKey());
        ClientKeyBindings.UB_PRESET.setKey(ClientKeyBindings.UB_PRESET.getDefaultKey());
        ClientKeyBindings.CONFIG_SCREEN.setKey(ClientKeyBindings.CONFIG_SCREEN.getDefaultKey());
    }

    @Test
    void mouseSideButtonMatchesCastMouseAndNotKey() {
        ClientKeyBindings.UB_CAST.setKey(
                InputConstants.Type.MOUSE.getOrCreate(GLFW.GLFW_MOUSE_BUTTON_4));

        assertTrue(ClientKeyBindings.matchesCastMouse(GLFW.GLFW_MOUSE_BUTTON_4));
        assertFalse(ClientKeyBindings.matchesCastMouse(GLFW.GLFW_MOUSE_BUTTON_5));
        assertFalse(ClientKeyBindings.matchesCast(GLFW.GLFW_MOUSE_BUTTON_4, 0));
    }

    @Test
    void mouseSideButtonMatchesPresetMouse() {
        ClientKeyBindings.UB_PRESET.setKey(
                InputConstants.Type.MOUSE.getOrCreate(GLFW.GLFW_MOUSE_BUTTON_5));

        assertTrue(ClientKeyBindings.matchesPresetMouse(GLFW.GLFW_MOUSE_BUTTON_5));
        assertFalse(ClientKeyBindings.matchesPresetMouse(GLFW.GLFW_MOUSE_BUTTON_4));
        assertFalse(ClientKeyBindings.matchesPreset(GLFW.GLFW_MOUSE_BUTTON_5, 0));
    }

    @Test
    void mouseButtonMatchesConfigMouse() {
        ClientKeyBindings.CONFIG_SCREEN.setKey(
                InputConstants.Type.MOUSE.getOrCreate(GLFW.GLFW_MOUSE_BUTTON_4));

        assertTrue(ClientKeyBindings.matchesConfigMouse(GLFW.GLFW_MOUSE_BUTTON_4));
        assertFalse(ClientKeyBindings.matchesConfigMouse(GLFW.GLFW_MOUSE_BUTTON_5));
    }

    @Test
    void defaultKeyboardBindingsDoNotMatchMouseButtons() {
        assertFalse(ClientKeyBindings.matchesCastMouse(GLFW.GLFW_MOUSE_BUTTON_4));
        assertFalse(ClientKeyBindings.matchesPresetMouse(GLFW.GLFW_MOUSE_BUTTON_5));
        assertFalse(ClientKeyBindings.matchesConfigMouse(GLFW.GLFW_MOUSE_BUTTON_4));
        assertTrue(ClientKeyBindings.matchesCast(GLFW.GLFW_KEY_V, 0));
    }
}

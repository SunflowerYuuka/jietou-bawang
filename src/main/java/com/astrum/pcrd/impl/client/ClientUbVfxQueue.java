package com.astrum.pcrd.impl.client;

import com.astrum.pcrd.impl.network.UbVfxPayload;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.ApiStatus;

/**
 * Common-safe client-side inbox for incoming {@link UbVfxPayload} messages.
 *
 * <p>Deliberately imports no {@code net.minecraft.client} types so {@code AstrumNetwork} can reference it
 * directly from common payload registration without pulling client-only classes onto a dedicated server.
 */
@ApiStatus.Internal
public final class ClientUbVfxQueue {

    private static final int MAX_QUEUED = 32;
    private static final ArrayDeque<UbVfxPayload> PENDING = new ArrayDeque<>();

    private ClientUbVfxQueue() {
    }

    /** Records an incoming payload on the client main thread. */
    public static void accept(UbVfxPayload payload) {
        if (payload == null) {
            return;
        }
        synchronized (PENDING) {
            while (PENDING.size() >= MAX_QUEUED) {
                PENDING.pollFirst();
            }
            PENDING.addLast(payload);
        }
    }

    /** Drains all queued payloads for the client tick to dispatch into the VFX engine and side banner. */
    public static List<UbVfxPayload> drain() {
        synchronized (PENDING) {
            if (PENDING.isEmpty()) {
                return List.of();
            }
            List<UbVfxPayload> out = new ArrayList<>(PENDING);
            PENDING.clear();
            return out;
        }
    }

    /** Drops any queued payloads when leaving a world. */
    public static void clear() {
        synchronized (PENDING) {
            PENDING.clear();
        }
    }
}

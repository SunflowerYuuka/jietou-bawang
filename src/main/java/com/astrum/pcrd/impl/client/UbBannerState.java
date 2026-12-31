package com.astrum.pcrd.impl.client;

import com.astrum.pcrd.impl.network.UbVfxPayload;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * Pure timing and easing state for the slim 0.8s right-edge UB skill banner (Module D2).
 *
 * <p>Uses monotonic wall-clock nanoseconds and imports no {@code net.minecraft.client} types so its
 * slide-in, hold, slide-out, alpha envelope, and expiration are 100% unit-testable.
 */
@ApiStatus.Internal
public final class UbBannerState {

    /** Total visibility duration: 0.80 seconds (800 ms). */
    public static final long DURATION_NANOS = 800_000_000L;

    private static final double ENTER_END = 0.17;
    private static final double EXIT_START = 0.76;

    /** Immutable snapshot of the active banner for one render frame. */
    public record Frame(
            ResourceLocation characterId,
            String ubName,
            int primaryColor,
            int secondaryColor,
            boolean enhanced,
            float alpha,
            float slideFactor,
            float shimmerProgress) {
    }

    private record Active(
            ResourceLocation characterId,
            String ubName,
            int primaryColor,
            int secondaryColor,
            boolean enhanced,
            long startNanos) {
    }

    private static volatile Active current;

    private UbBannerState() {
    }

    /** Displays (or replaces) the active banner for a local player's UB cast. */
    public static void show(UbVfxPayload payload, long nowNanos) {
        if (payload == null) {
            return;
        }
        String name = payload.ubName().isBlank() ? payload.characterId().getPath() : payload.ubName();
        current = new Active(
                payload.characterId(),
                name,
                payload.primaryColor(),
                payload.secondaryColor(),
                payload.enhanced(),
                nowNanos);
    }

    /** {@return the interpolated render frame at {@code nowNanos}, or empty once 0.80 s has elapsed} */
    public static Optional<Frame> sample(long nowNanos) {
        Active active = current;
        if (active == null) {
            return Optional.empty();
        }
        long elapsed = nowNanos - active.startNanos();
        if (elapsed < 0L || elapsed >= DURATION_NANOS) {
            if (elapsed >= DURATION_NANOS) {
                current = null;
            }
            return Optional.empty();
        }
        double p = (double) elapsed / (double) DURATION_NANOS;
        float alpha;
        float slideFactor; // 0.0 = resting position, 1.0 = offscreen right
        if (p < ENTER_END) {
            double t = p / ENTER_END;
            double easeOut = 1.0 - Math.pow(1.0 - t, 3.0);
            alpha = (float) easeOut;
            slideFactor = (float) (1.0 - easeOut);
        } else if (p > EXIT_START) {
            double t = (p - EXIT_START) / (1.0 - EXIT_START);
            double easeIn = t * t;
            alpha = (float) (1.0 - easeIn);
            slideFactor = (float) (easeIn * 0.35);
        } else {
            alpha = 1.0F;
            slideFactor = 0.0F;
        }
        float shimmer = (float) Math.min(1.0, Math.max(0.0, (p - 0.12) / 0.45));
        return Optional.of(new Frame(
                active.characterId(),
                active.ubName(),
                active.primaryColor(),
                active.secondaryColor(),
                active.enhanced(),
                Math.max(0.0F, Math.min(1.0F, alpha)),
                Math.max(0.0F, Math.min(1.0F, slideFactor)),
                shimmer));
    }

    /** Clears any active banner on disconnect. */
    public static void clear() {
        current = null;
    }
}

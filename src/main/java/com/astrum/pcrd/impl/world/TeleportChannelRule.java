package com.astrum.pcrd.impl.world;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Pure state machine for stationary teleport warmups (preventing players from teleporting away to
 * dodge combat damage).
 */
@ApiStatus.Internal
public final class TeleportChannelRule {

    /** Squared movement tolerance (0.25 blocks) before a teleport channel cancels. */
    public static final double MOVE_CANCEL_DIST_SQ = 0.0625;

    private TeleportChannelRule() {
    }

    public enum TargetKind {
        GUILDHOUSE,
        OVERWORLD,
        CLAN_BATTLE
    }

    public enum StepOutcome {
        CONTINUE,
        COMPLETE,
        CANCEL_MOVED,
        CANCEL_HURT,
        CANCEL_INVALID
    }

    /** Immutable snapshot of one player's active teleport channel. */
    public record ChannelState(
            TargetKind targetKind,
            String label,
            @Nullable HomeStoneBinding targetBinding,
            int ticksLeft,
            String startDimensionId,
            double startX,
            double startY,
            double startZ,
            float lastHealth
    ) {
        public ChannelState withTicksAndHealth(int nextTicks, float nextHealth) {
            return new ChannelState(
                    targetKind, label, targetBinding, nextTicks,
                    startDimensionId, startX, startY, startZ, nextHealth);
        }
    }

    /** Result of advancing one server tick on an active channel. */
    public record StepResult(StepOutcome outcome, @Nullable ChannelState nextState) {
    }

    /**
     * Advances {@code state} by one server tick given the player's current vital & spatial snapshot.
     */
    public static StepResult step(
            ChannelState state,
            boolean alive,
            String currentDimensionId,
            double x,
            double y,
            double z,
            float currentHealth) {
        if (!alive || !state.startDimensionId().equals(currentDimensionId)) {
            return new StepResult(StepOutcome.CANCEL_INVALID, null);
        }
        if (currentHealth < state.lastHealth()) {
            return new StepResult(StepOutcome.CANCEL_HURT, null);
        }
        double dx = x - state.startX();
        double dy = y - state.startY();
        double dz = z - state.startZ();
        if ((dx * dx + dy * dy + dz * dz) > MOVE_CANCEL_DIST_SQ) {
            return new StepResult(StepOutcome.CANCEL_MOVED, null);
        }
        int nextTicks = state.ticksLeft() - 1;
        if (nextTicks <= 0) {
            return new StepResult(StepOutcome.COMPLETE, null);
        }
        return new StepResult(StepOutcome.CONTINUE, state.withTicksAndHealth(nextTicks, currentHealth));
    }

    /** {@return whole seconds remaining for countdown HUD display (minimum 1 while active)} */
    public static int secondsRemaining(int ticksLeft) {
        return Math.max(1, (ticksLeft + 19) / 20);
    }
}

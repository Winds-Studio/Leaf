package org.dreeam.leaf.util;

import org.jspecify.annotations.Nullable;

/** Conservative landing prediction using actual, recent keepalive round trips. */
public final class KnockbackPrediction {

    public static final double MAX_GROUND_DISTANCE = 1.3;
    public static final int MIN_LATENCY_MILLIS = 25;
    private static final int MAX_PREDICTION_TICKS = 8;
    private static final int MAX_LATENCY_MILLIS = 425;
    private static final int MAX_SAMPLE_DELTA_MILLIS = 50;
    private static final long MAX_SAMPLE_AGE_NANOS = 3_000_000_000L;
    private static final double AIR_DRAG = 0.98;

    private KnockbackPrediction() {
    }

    // Published as one immutable snapshot from the keepalive handler.
    public record LatencySamples(int latest, int previous, long receivedAt) {
        public static LatencySamples record(final @Nullable LatencySamples old, final long roundTripMillis, final long now) {
            final int latest = roundTripMillis >= 0 && roundTripMillis <= MAX_LATENCY_MILLIS ? (int) roundTripMillis : -1;
            final int previous = old != null && now - old.receivedAt <= MAX_SAMPLE_AGE_NANOS ? old.latest : -1;
            return new LatencySamples(latest, previous, now);
        }

        public int stableLatency(final long now) {
            if (latest < 0 || previous < 0 || now - receivedAt > MAX_SAMPLE_AGE_NANOS
                || Math.abs(latest - previous) > MAX_SAMPLE_DELTA_MILLIS) {
                return -1;
            }
            return Math.min(latest, previous);
        }
    }

    public static boolean predictsLanding(double verticalVelocity, final double groundDistance,
                                          final double gravity, final int latencyMillis, final float tickRate) {
        if (!Double.isFinite(verticalVelocity) || !(groundDistance > 0 && groundDistance <= MAX_GROUND_DISTANCE)
            || !(gravity > 0 && Double.isFinite(gravity)) || latencyMillis <= MIN_LATENCY_MILLIS
            || latencyMillis > MAX_LATENCY_MILLIS || !(tickRate > 0 && Float.isFinite(tickRate))) {
            return false;
        }

        // Do not round partial latency ticks up into an extra predicted physics tick.
        final int ticks = Math.min(MAX_PREDICTION_TICKS,
            (int) ((latencyMillis - MIN_LATENCY_MILLIS) * (double) tickRate / 1000));
        double height = groundDistance;
        for (int tick = 0; tick < ticks; tick++) {
            height += verticalVelocity;
            if (height <= 0) {
                return true;
            }
            verticalVelocity = (verticalVelocity - gravity) * AIR_DRAG;
        }
        return false;
    }
}

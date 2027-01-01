package org.dreeam.leaf.world;

public final class WorldTickStats {
    private WorldTickStats() {}

    /** Averages recorded ticks only; unfilled slots in a new world's sample window are zero. */
    public static double averageMillis(final long[] times) {
        long total = 0L;
        int count = 0;
        for (final long value : times) {
            if (value > 0L) {
                total += value;
                ++count;
            }
        }
        return count == 0 ? 0.0 : (double) total / count * 1.0E-6D;
    }
}

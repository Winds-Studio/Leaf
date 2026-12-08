package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;

public final class PlayerMovementPacketInterval extends ConfigModule {
    public static volatile int ticks = 2;

    public String basePath() {
        return ConfigCategory.PERF.basePath();
    }

    @Override
    public void onLoaded() {
        final int configured = globalConfig.getInt(basePath() + ".player-movement-packet-interval-ticks", 2,
            globalConfig.pickStringRegionBased("Player movement tracking: 1 = every tick (up to 20 Hz); 2 = existing tracker cadence. Other values use the existing cadence.",
                "Player movement tracking: 1 = every tick (up to 20 Hz); 2 = existing tracker cadence."));
        ticks = configured == 1 ? 1 : 2;
    }
}

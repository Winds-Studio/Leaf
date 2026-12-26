package org.dreeam.leaf.config.modules.gameplay;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;

public final class CrystalAnchorSync extends ConfigModule {

    public static volatile boolean crystalSpawnFlush = false;
    public static volatile boolean crystalRemovalFlush = false;
    public static volatile boolean crystalPlacementSync = false;
    public static volatile boolean anchorBlockSync = false;

    public String basePath() {
        return ConfigCategory.GAMEPLAY.basePath() + ".combat";
    }

    @Override
    public void onLoaded() {
        crystalSpawnFlush = globalConfig.getBoolean(basePath() + ".crystals.immediate-spawn-flush", false);
        crystalRemovalFlush = globalConfig.getBoolean(basePath() + ".crystals.immediate-removal-flush", false);
        crystalPlacementSync = globalConfig.getBoolean(basePath() + ".crystals.immediate-placement-sync", false);
        anchorBlockSync = globalConfig.getBoolean(basePath() + ".anchors.immediate-block-sync", false);
    }
}

package org.dreeam.leaf.config;

import io.github.thatsmusic99.configurationmaster.api.ConfigFile;
import org.jspecify.annotations.Nullable;
import org.dreeam.leaf.config.modules.fixes.world.Fixes;
import org.dreeam.leaf.config.modules.gameplay.world.EnderDragonRespawn;
import org.dreeam.leaf.config.modules.gameplay.world.HideFlamesOnEntitiesWithFireResistance;
import org.dreeam.leaf.config.modules.gameplay.world.RandomStrollIntoNonTickingChunks;
import org.dreeam.leaf.config.modules.opt.world.EntityWakeUpDurationRatio;
import org.dreeam.leaf.config.modules.opt.world.LoadChunks;
import org.dreeam.leaf.config.modules.opt.world.MaxProjectileChunkLoads;
import org.dreeam.leaf.config.modules.opt.world.OptimizedSheepOffspringColor;
import org.dreeam.leaf.config.modules.opt.world.ReducedIntervals;
import org.dreeam.leaf.config.modules.opt.world.SaveFireworks;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

public final class LeafWorldConfig extends LeafConfigAccessor {

    private final Source source;
    private @Nullable Map<Field, Object> initialValues;

    public SaveFireworks saveFireworks = new SaveFireworks();
    public OptimizedSheepOffspringColor optimizedSheepOffspringColor = new OptimizedSheepOffspringColor();
    public MaxProjectileChunkLoads maxProjectileChunkLoads = new MaxProjectileChunkLoads();
    public ReducedIntervals reducedIntervals = new ReducedIntervals();
    public LoadChunks loadChunks = new LoadChunks();
    public Fixes fixes = new Fixes();
    public RandomStrollIntoNonTickingChunks randomStrollIntoNonTickingChunks = new RandomStrollIntoNonTickingChunks();
    public EntityWakeUpDurationRatio entityWakeUpDurationRatio = new EntityWakeUpDurationRatio();
    public HideFlamesOnEntitiesWithFireResistance hideFlamesOnEntitiesWithFireResistance = new HideFlamesOnEntitiesWithFireResistance();
    public EnderDragonRespawn enderDragonRespawn = new EnderDragonRespawn();

    LeafWorldConfig(ConfigFile configFile, Source source) {
        super(configFile);
        this.source = source;
    }

    @Nullable Map<Field, Object> initialValues() {
        return this.initialValues;
    }

    Map<Field, Object> initialValuesForCapture() {
        if (this.initialValues == null) {
            this.initialValues = new HashMap<>();
        }
        return this.initialValues;
    }

    public boolean isWorldDefaults() {
        return this.source == Source.WORLD_DEFAULTS;
    }

    enum Source {
        WORLD_DEFAULTS,
        WORLD_OVERRIDE
    }
}

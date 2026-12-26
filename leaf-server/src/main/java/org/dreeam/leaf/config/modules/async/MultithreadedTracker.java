package org.dreeam.leaf.config.modules.async;

import org.dreeam.leaf.async.tracker.AsyncTracker;
import org.dreeam.leaf.config.*;
import org.dreeam.leaf.config.annotations.*;

@HotReloadUnsupported
@ConfigClassInfo(category = ConfigCategory.ASYNC, name = "async-entity-tracker", comments = {
    """
        ** Experimental Feature **
        Make entity tracking asynchronously, can improve performance significantly,
        especially in some massive entities in small area situations.""",
    """
        ** 实验性功能 **
        异步实体跟踪,
        在实体数量多且密集的情况下效果明显."""
})
public class MultithreadedTracker implements ConfigModule {

    @Experimental
    @ConfigInfo(name = "enabled")
    public static boolean enabled = false;

    @ConfigInfo(name = "threads")
    public static int rawThreads = 0;

    public static @DoNotLoad int threads;
    public static @DoNotLoad int minEntitiesPerTask = 64;

    @Override
    public void onLoaded() {
        threads = Math.max(rawThreads <= 0 ? Math.min(Runtime.getRuntime().availableProcessors() / 2, 4) : rawThreads, 1);

        if (enabled) {
            LeafConfig.LOGGER.info("Using {} threads for Async Entity Tracker", threads);
            AsyncTracker.init();
        }
    }
}

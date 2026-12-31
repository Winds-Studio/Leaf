package org.dreeam.leaf.config.modules.async;

import org.dreeam.leaf.async.world.UnsafeReadPolicy;
import org.dreeam.leaf.config.*;
import org.dreeam.leaf.config.annotations.*;

@HotReloadUnsupported
@ConfigClassInfo(category = ConfigCategory.ASYNC, name = "parallel-world-ticking", comments = {
    """
        **Experimental feature**
        Enables parallel world ticking to improve performance on multi-core systems.""",
    """
        **实验性功能**
        启用并行世界处理以提高多核 CPU 使用率."""
})
public class SparklyPaperParallelWorldTicking implements ConfigModule {

    @Experimental
    @ConfigInfo(name = "enabled")
    public static boolean enabled = false;

    @Experimental
    @ConfigInfo(name = "folia-scheduler", comments = {
        "Run region and entity tasks of plugins declaring folia-supported: true on their world threads. Requires parallel world ticking.",
        "让声明 folia-supported: true 的插件在对应世界线程执行区域和实体任务。需要启用并行世界处理。"
    })
    public static boolean foliaScheduler = false;

    public static boolean worldSchedulerEnabled() {
        return enabled && foliaScheduler;
    }

    public static boolean useWorldScheduler(final org.bukkit.plugin.Plugin plugin) {
        return worldSchedulerEnabled() && plugin.getPluginMeta().isFoliaSupported();
    }

    @ConfigInfo(name = "threads")
    public static int rawThreads = 8;

    @ConfigInfo(name = "log-container-creation-stacktraces")
    public static boolean logContainerCreationStacktraces = false;

    @ConfigInfo(name = "disable-hard-throw")
    public static boolean disableHardThrow = false;

    @ConfigInfo(name = "async-unsafe-read-handling")
    public static String rawAsyncUnsafeReadHandling = "DISABLED";

    public static @DoNotLoad UnsafeReadPolicy asyncUnsafeReadHandling = UnsafeReadPolicy.DISABLED;
    public static @DoNotLoad int threads;

    @Override
    public void onLoaded() {
        threads = enabled ? (rawThreads <= 0 ? 8 : rawThreads) : 0;

        asyncUnsafeReadHandling = UnsafeReadPolicy.fromString(rawAsyncUnsafeReadHandling);

        if (enabled) {
            LeafConfig.LOGGER.info("Using {} threads for Parallel World Ticking", threads);
        }
    }
}

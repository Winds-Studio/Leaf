package org.dreeam.leaf.config;

import io.github.thatsmusic99.configurationmaster.api.ConfigFile;
import me.earthme.luminol.utils.BufferedLinearRegionFileFlusher;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import org.bukkit.support.environment.LeafTest;
import org.dreeam.leaf.config.modules.async.AsyncPathfinding;
import org.dreeam.leaf.config.modules.async.MultithreadedTracker;
import org.dreeam.leaf.config.modules.async.SparklyPaperParallelWorldTicking;
import org.dreeam.leaf.config.modules.fixes.MCBugFix;
import org.dreeam.leaf.config.modules.gameplay.IceAndSnowChance;
import org.dreeam.leaf.config.modules.misc.AllowNonAsciiUnquotedString;
import org.dreeam.leaf.config.modules.misc.ConnectionMessage;
import org.dreeam.leaf.config.modules.misc.RegionFormatConfig;
import org.dreeam.leaf.config.modules.misc.ServerGui;
import org.dreeam.leaf.config.modules.misc.VanillaUsernameCheck;
import org.dreeam.leaf.config.modules.opt.DynamicActivationofBrain;
import org.dreeam.leaf.config.modules.opt.FastRNG;
import org.dreeam.leaf.config.modules.opt.ThrottleNaturalMobSpawning;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Module callbacks must leave the configuration fields as they were read and put derived values into
 * {@code @DoNotLoad} fields (P1-16), and the options that decide world generation must not change on reload (P1-7).
 */
@LeafTest
class ConfigModuleCallbackTest {

    @TempDir
    Path temp;

    private int fileCounter;

    private static final class TestConfig extends LeafConfigAccessor {

        TestConfig(ConfigFile file) {
            super(file);
        }
    }

    private File write(String content) throws Exception {
        File file = temp.resolve("config-" + this.fileCounter++ + ".yml").toFile();
        Files.writeString(file.toPath(), content);
        return file;
    }

    private TestConfig load(String content) throws Exception {
        return new TestConfig(ConfigFile.loadConfig(write(content)));
    }

    private static void bind(ConfigModule module, TestConfig config) throws Exception {
        ConfigBinder.bindGlobal(module, config);
        module.onLoaded();
    }

    private static void reload(ConfigModule module, TestConfig config) throws Exception {
        List<ConfigBinder.PendingValue> values = new ArrayList<>();
        ConfigBinder.collectGlobalReload(module, config, values);
        ConfigBinder.applyAll(values);
        module.onLoaded();
    }

    private static void resetSnapshots() throws Exception {
        Field field = ConfigBinder.class.getDeclaredField("INITIAL_GLOBAL_VALUES");
        field.setAccessible(true);
        ((Map<?, ?>) field.get(null)).clear();
    }

    private static void resetFastRng() throws Exception {
        resetSnapshots();
        Field decided = FastRNG.class.getDeclaredField("worldgenDecided");
        decided.setAccessible(true);
        decided.setBoolean(null, false);
        FastRNG.worldgen = false;
        FastRNG.enabled = false;
    }

    // ---- P1-7

    @Test
    void fastRngWorldgenDecisionSurvivesReload() throws Exception {
        resetFastRng();
        String on = "performance:\n  faster-random-generator:\n    enabled: true\n    enable-for-worldgen: true\n";
        String off = "performance:\n  faster-random-generator:\n    enabled: false\n    enable-for-worldgen: true\n";
        FastRNG module = new FastRNG();
        bind(module, load(on));
        ConfigBinder.captureGlobalInitialValues(module);
        assertTrue(FastRNG.enabled);
        assertTrue(FastRNG.worldgenEnabled());

        // The main switch can be turned off by a reload, the world generation random source cannot.
        File file = write(off);
        TestConfig config = new TestConfig(ConfigFile.loadConfig(file));
        reload(module, config);
        reload(module, config);
        assertFalse(FastRNG.rawEnabled);
        assertFalse(FastRNG.enabled);
        assertTrue(FastRNG.worldgenEnabled());
        config.configFile.save();
        assertEquals(false, ConfigFile.loadConfig(file).get("performance.faster-random-generator.enabled"));
    }

    @Test
    void fastRngWorldgenStaysDisabledWhenFirstDecisionWasDisabled() throws Exception {
        resetFastRng();
        FastRNG module = new FastRNG();
        bind(module, load("performance:\n  faster-random-generator:\n    enabled: false\n    enable-for-worldgen: true\n"));
        ConfigBinder.captureGlobalInitialValues(module);
        assertFalse(FastRNG.worldgenEnabled());

        reload(module, load("performance:\n  faster-random-generator:\n    enabled: true\n    enable-for-worldgen: true\n"));
        assertTrue(FastRNG.rawEnabled);
        assertTrue(FastRNG.enabled);
        assertFalse(FastRNG.worldgenEnabled());
    }

    @Test
    void fastRngDoesNotWriteDerivedStateToTheFile() throws Exception {
        resetFastRng();
        File file = write("performance:\n  faster-random-generator:\n    enabled: true\n");
        TestConfig config = new TestConfig(ConfigFile.loadConfig(file));
        bind(new FastRNG(), config);
        config.configFile.save();
        ConfigFile saved = ConfigFile.loadConfig(file);
        assertEquals(true, saved.get("performance.faster-random-generator.enabled"));
        assertFalse(saved.contains("performance.faster-random-generator.worldgen"));
        assertFalse(saved.contains("performance.faster-random-generator.active"));
    }

    // ---- P1-16

    @Test
    void asyncPathfindingKeepsOptionsAndDerivesEffectiveValues() throws Exception {
        resetSnapshots();
        AsyncPathfinding module = new AsyncPathfinding();
        File file = write("async:\n  async-pathfinding:\n    enabled: false\n    max-threads: -3\n    queue-size: -5\n");
        TestConfig config = new TestConfig(ConfigFile.loadConfig(file));
        bind(module, config);
        ConfigBinder.captureGlobalInitialValues(module);

        assertEquals(-3, AsyncPathfinding.rawMaxThreads);
        assertEquals(-5, AsyncPathfinding.rawQueueSize);
        assertEquals(0, AsyncPathfinding.maxThreads);
        assertEquals(0, AsyncPathfinding.queueSize);
        config.configFile.save();
        assertEquals(-3, ConfigFile.loadConfig(file).get("async.async-pathfinding.max-threads"));

        // The first values restored by a reload are the options as read, not the derived values.
        reload(module, load("async:\n  async-pathfinding:\n    max-threads: 7\n"));
        assertEquals(-3, AsyncPathfinding.rawMaxThreads);
    }

    @Test
    void multithreadedTrackerKeepsThreadsOption() throws Exception {
        resetSnapshots();
        MultithreadedTracker module = new MultithreadedTracker();
        bind(module, load("async:\n  async-entity-tracker:\n    enabled: false\n    threads: -2\n"));
        assertEquals(-2, MultithreadedTracker.rawThreads);
        assertEquals(Math.max(Math.min(Runtime.getRuntime().availableProcessors() / 2, 4), 1), MultithreadedTracker.threads);
    }

    @Test
    void parallelWorldTickingKeepsOptionsAndDerivesThreads() throws Exception {
        resetSnapshots();
        boolean enabled = SparklyPaperParallelWorldTicking.enabled;
        try {
            SparklyPaperParallelWorldTicking module = new SparklyPaperParallelWorldTicking();
            bind(module, load("async:\n  parallel-world-ticking:\n    enabled: true\n    threads: -1\n    disable-hard-throw: true\n"));
            assertEquals(-1, SparklyPaperParallelWorldTicking.rawThreads);
            assertEquals(8, SparklyPaperParallelWorldTicking.threads);
            assertTrue(SparklyPaperParallelWorldTicking.disableHardThrow);

            resetSnapshots();
            bind(module, load("async:\n  parallel-world-ticking:\n    enabled: false\n    threads: 4\n"));
            assertEquals(4, SparklyPaperParallelWorldTicking.rawThreads);
            assertEquals(0, SparklyPaperParallelWorldTicking.threads);
        } finally {
            SparklyPaperParallelWorldTicking.enabled = enabled;
        }
    }

    @Test
    void iceAndSnowChanceKeepsOption() throws Exception {
        IceAndSnowChance module = new IceAndSnowChance();
        File file = write("gameplay-mechanisms:\n  ice-and-snow-chance: -4\n");
        TestConfig config = new TestConfig(ConfigFile.loadConfig(file));
        bind(module, config);
        assertEquals(-4, IceAndSnowChance.rawIceAndSnowChance);
        assertEquals(48, IceAndSnowChance.iceAndSnowChance);

        // The option is not rewritten by a reload either, even when its key was deleted from the file.
        reload(module, load(""));
        assertEquals(-4, IceAndSnowChance.rawIceAndSnowChance);
        config.configFile.save();
        assertEquals(-4, ConfigFile.loadConfig(file).get("gameplay-mechanisms.ice-and-snow-chance"));
    }

    @Test
    void connectionMessageKeepsLegacyPlaceholdersInTheOption() throws Exception {
        File file = write("misc:\n  connection-message:\n    join:\n      message: '%player_name% joined'\n");
        TestConfig config = new TestConfig(ConfigFile.loadConfig(file));
        bind(new ConnectionMessage(), config);
        assertEquals("%player_name% joined", ConnectionMessage.rawJoinMessage);
        assertEquals("<player_name> joined", ConnectionMessage.joinMessage);
        assertEquals("default", ConnectionMessage.quitMessage);
        config.configFile.save();
        assertEquals("%player_name% joined", ConfigFile.loadConfig(file).get("misc.connection-message.join.message"));
    }

    @Test
    void mcBugFixKeepsMaxEntriesOption() throws Exception {
        bind(new MCBugFix(), load("fixes:\n  vanilla-bug-fix:\n    mc-301114-max-entries: 0\n"));
        assertEquals(0, MCBugFix.rawMc301114maxCombatEntries);
        assertEquals(1, MCBugFix.mc301114maxCombatEntries);
    }

    @Test
    void vanillaUsernameCheckKeepsConflictingOption() throws Exception {
        resetSnapshots();
        VanillaUsernameCheck module = new VanillaUsernameCheck();
        bind(module, load("misc:\n  vanilla-username-check:\n    remove-all-check: true\n    use-username-regex: true\n"));
        assertTrue(VanillaUsernameCheck.rawRemoveAllCheck);
        assertFalse(VanillaUsernameCheck.removeAllCheck);
        assertTrue(VanillaUsernameCheck.shouldSkipNonPlayerNameCheck());
    }

    @Test
    void invalidUsernameRegexFallsBackToTheDefault() throws Exception {
        resetSnapshots();
        VanillaUsernameCheck module = new VanillaUsernameCheck();
        String defaultRegex = "^[a-zA-Z0-9_.]*$";
        bind(module, load("misc:\n  vanilla-username-check:\n    username-regex: '^custom$'\n"));
        assertEquals("^custom$", VanillaUsernameCheck.usernameRegex.pattern());

        reload(module, load("misc:\n  vanilla-username-check:\n    username-regex: '['\n"));
        assertEquals(defaultRegex, VanillaUsernameCheck.usernameRegex.pattern());
        bind(module, load("misc:\n  vanilla-username-check:\n    username-regex: '" + defaultRegex + "'\n"));
    }

    @Test
    void dabKeepsMaxTickFreqOption() throws Exception {
        int raw = DynamicActivationofBrain.rawMaximumActivationPrio;
        int prio = DynamicActivationofBrain.maximumActivationPrio;
        try {
            bind(new DynamicActivationofBrain(), load("performance:\n  dab:\n    max-tick-freq: 0\n"));
            assertEquals(0, DynamicActivationofBrain.rawMaximumActivationPrio);
            assertEquals(1, DynamicActivationofBrain.maximumActivationPrio);
        } finally {
            DynamicActivationofBrain.rawMaximumActivationPrio = raw;
            DynamicActivationofBrain.maximumActivationPrio = prio;
        }
    }

    @Test
    void miscOptionsKeepTheirPathsAndRawTheme() throws Exception {
        boolean enabled = AllowNonAsciiUnquotedString.enabled;
        String rawTheme = ServerGui.rawTheme;
        String theme = ServerGui.theme;
        try {
            TestConfig config = load("misc:\n  allow-non-ascii-unquoted-string: true\n  gui:\n    theme: ' DaRk '\n");
            bind(new AllowNonAsciiUnquotedString(), config);
            ServerGui gui = new ServerGui();
            bind(gui, config);
            assertTrue(AllowNonAsciiUnquotedString.enabled);
            assertEquals(" DaRk ", ServerGui.rawTheme);
            assertEquals("dark", ServerGui.theme);

            reload(gui, load("misc:\n  gui:\n    theme: invalid\n"));
            assertEquals("invalid", ServerGui.rawTheme);
            assertEquals("system", ServerGui.theme);
        } finally {
            AllowNonAsciiUnquotedString.enabled = enabled;
            ServerGui.rawTheme = rawTheme;
            ServerGui.theme = theme;
        }
    }

    @Test
    void regionFormatKeepsCompressionLevelOption() throws Exception {
        resetSnapshots();
        String formatName = RegionFormatConfig.regionFormatName;
        var format = RegionFormatConfig.regionFormat;
        var flusher = RegionFormatConfig.blinearFlusher;
        int rawLevel = RegionFormatConfig.rawCompressionLevel;
        int level = RegionFormatConfig.compressionLevel;
        // Exercise B_LINEAR without starting its background flusher.
        try (var ignored = Mockito.mockConstruction(BufferedLinearRegionFileFlusher.class)) {
            bind(new RegionFormatConfig(), load("misc:\n  region-format:\n    format-name: B_LINEAR\n    compress-level: 99\n"));
            assertEquals(99, RegionFormatConfig.rawCompressionLevel);
            assertEquals(1, RegionFormatConfig.compressionLevel);
        } finally {
            RegionFormatConfig.regionFormatName = formatName;
            RegionFormatConfig.regionFormat = format;
            RegionFormatConfig.blinearFlusher = flusher;
            RegionFormatConfig.rawCompressionLevel = rawLevel;
            RegionFormatConfig.compressionLevel = level;
        }
    }

    // ---- Dynamic keys of ThrottleNaturalMobSpawning

    @Test
    void throttleMobSpawningReadsDynamicKeysAndWritesDefaultsInPercent() throws Exception {
        MobCategory[] categories = NaturalSpawner.SPAWNING_CATEGORIES;
        String custom = "performance.throttle-mob-spawning." + categories[0].getSerializedName();
        File file = write("performance:\n  throttle-mob-spawning:\n    " + categories[0].getSerializedName()
            + ":\n      min-failed: 3\n      spawn-chance: 50.0\n");
        LeafGlobalConfig global = new LeafGlobalConfig(ConfigFile.loadConfig(file), org.dreeam.leaf.config.util.ConfigVersion.Check.current());
        Field field = LeafConfig.class.getDeclaredField("globalConfig");
        field.setAccessible(true);
        field.set(null, global);

        ThrottleNaturalMobSpawning module = new ThrottleNaturalMobSpawning();
        module.onLoaded();

        assertEquals(3L, ThrottleNaturalMobSpawning.failedAttempts[0]);
        assertEquals(Math.round(0.5D * Integer.MAX_VALUE), ThrottleNaturalMobSpawning.spawnChance[0]);
        assertEquals(8L, ThrottleNaturalMobSpawning.failedAttempts[1]); // deleted key: the code default
        assertEquals(Math.round(0.25D * Integer.MAX_VALUE), ThrottleNaturalMobSpawning.spawnChance[1]);

        global.configFile.save();
        ConfigFile saved = ConfigFile.loadConfig(file);
        assertEquals(3, saved.get(custom + ".min-failed"));
        assertEquals(50.0D, saved.get(custom + ".spawn-chance")); // the file unit is a percentage
        String other = "performance.throttle-mob-spawning." + categories[1].getSerializedName();
        assertEquals(8, saved.get(other + ".min-failed"));
        assertEquals(25.0D, saved.get(other + ".spawn-chance"));
    }
}

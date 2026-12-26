package org.dreeam.leaf.config;

import io.github.thatsmusic99.configurationmaster.api.ConfigFile;
import org.dreeam.leaf.config.annotations.ConfigClassInfo;
import org.dreeam.leaf.config.annotations.ConfigInfo;
import org.dreeam.leaf.config.annotations.DoNotLoad;
import org.dreeam.leaf.config.annotations.HotReloadUnsupported;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Binder behavior: candidate values, fallbacks, value checks and the first-value snapshots. */
@Tag("LeafTest")
class ConfigBinderReloadTest {

    @TempDir
    Path temp;

    private int fileCounter;

    private enum Mode {
        FIRST, SECOND
    }

    /** A bare configuration view; only the binder is under test. */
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

    // ---- Modules

    @ConfigClassInfo(category = ConfigCategory.MISC, name = "binder-test", comments = {"section comment"})
    static final class Scalars implements ConfigModule {

        @ConfigInfo(name = "flag", comments = {"flag comment"})
        static boolean flag = true;
        @ConfigInfo(name = "count")
        static int count = 5;
        @ConfigInfo(name = "big")
        static long big = 6L;
        @ConfigInfo(name = "ratio")
        static double ratio = 1.5D;
        @ConfigInfo(name = "text")
        static String text = "default";
        @ConfigInfo(name = "items")
        static List<String> items = new ArrayList<>(List.of("a"));
        @ConfigInfo(name = "mode")
        static Mode mode = Mode.FIRST;
        @DoNotLoad
        static int derived = 11;

        static void reset() {
            flag = true;
            count = 5;
            big = 6L;
            ratio = 1.5D;
            text = "default";
            items = new ArrayList<>(List.of("a"));
            mode = Mode.FIRST;
            derived = 11;
        }
    }

    @ConfigClassInfo(category = ConfigCategory.MISC, name = "reload-test")
    static final class Reloadable implements ConfigModule {

        @ConfigInfo(name = "value")
        static int value = 1;
        @ConfigInfo(name = "other")
        static int other = 2;
    }

    @ConfigClassInfo(category = ConfigCategory.MISC, name = "field-fixed")
    static final class FieldFixed implements ConfigModule {

        @HotReloadUnsupported
        @ConfigInfo(name = "fixed")
        static int fixed = 1;
        @ConfigInfo(name = "free")
        static int free = 1;
    }

    @HotReloadUnsupported
    @ConfigClassInfo(category = ConfigCategory.MISC, name = "class-fixed")
    static final class ClassFixed implements ConfigModule {

        @ConfigInfo(name = "first")
        static int first = 1;
        @ConfigInfo(name = "second")
        static List<String> second = new ArrayList<>(List.of("x"));
    }

    @ConfigClassInfo(category = ConfigCategory.MISC, name = "world-test")
    static final class WorldOptions implements WorldConfigModule {

        @ConfigInfo(name = "plain")
        int plain = 1;
        @HotReloadUnsupported
        @ConfigInfo(name = "fixed")
        int fixed = 2;
        @ConfigInfo(name = "items")
        List<String> items = new ArrayList<>(List.of("a"));
    }

    @ConfigClassInfo(category = ConfigCategory.MISC, name = "world-plain")
    static final class PlainWorldOptions implements WorldConfigModule {

        @ConfigInfo(name = "plain")
        int plain = 1;
    }

    private static List<ConfigBinder.PendingValue> collectGlobalReload(Object module, TestConfig config) throws Exception {
        List<ConfigBinder.PendingValue> values = new ArrayList<>();
        ConfigBinder.collectGlobalReload(module, config, values);
        return values;
    }

    private static LeafWorldConfig worldContainer(TestConfig config) {
        return new LeafWorldConfig(config.configFile, LeafWorldConfig.Source.WORLD_DEFAULTS);
    }

    // ---- Startup binding

    @Test
    void bindsEveryTypeFromFile() throws Exception {
        Scalars.reset();
        TestConfig config = load("""
            misc:
              binder-test:
                flag: false
                count: 9
                big: 10000000000
                ratio: 2.5
                text: hello
                items: [x, y]
                mode: second
            """);
        ConfigBinder.bindGlobal(new Scalars(), config);

        assertFalse(Scalars.flag);
        assertEquals(9, Scalars.count);
        assertEquals(10_000_000_000L, Scalars.big);
        assertEquals(2.5D, Scalars.ratio);
        assertEquals("hello", Scalars.text);
        assertEquals(List.of("x", "y"), Scalars.items);
        assertEquals(Mode.SECOND, Scalars.mode);
        assertEquals(11, Scalars.derived); // @DoNotLoad fields are never touched
    }

    @Test
    void missingAndNullOptionsUseCodeDefaultsAndAreWritten() throws Exception {
        Scalars.reset();
        File file = write("misc:\n  binder-test:\n    count:\n");
        TestConfig config = new TestConfig(ConfigFile.loadConfig(file));
        ConfigBinder.bindGlobal(new Scalars(), config);

        assertEquals(5, Scalars.count);
        assertEquals("default", Scalars.text);
        config.configFile.save();
        ConfigFile saved = ConfigFile.loadConfig(file);
        assertEquals(5, saved.get("misc.binder-test.count"));
        assertEquals("default", saved.get("misc.binder-test.text"));
        assertEquals("FIRST", saved.get("misc.binder-test.mode"));
        assertFalse(saved.contains("misc.binder-test.derived"));
        String yaml = Files.readString(file.toPath());
        assertTrue(yaml.contains("# section comment"));
        assertTrue(yaml.contains("# flag comment"));
    }

    /** P1-8: a value written to the in-memory file before binding (a migrated option) must not be replaced by the default. */
    @Test
    void valueWrittenBeforeBindingSurvivesDefaultRegistration() throws Exception {
        Scalars.reset();
        File file = write("misc:\n  binder-test:\n    flag: true\n");
        TestConfig config = new TestConfig(ConfigFile.loadConfig(file));
        config.configFile.set("misc.binder-test.count", 7); // as a migration does, the option is not in the file
        config.configFile.set("misc.binder-test.flag", false); // an option that is in the file, overwritten
        ConfigBinder.bindGlobal(new Scalars(), config);

        assertEquals(7, Scalars.count);
        assertFalse(Scalars.flag);
        config.configFile.save();
        ConfigFile saved = ConfigFile.loadConfig(file);
        assertEquals(7, saved.get("misc.binder-test.count"));
        assertEquals(false, saved.get("misc.binder-test.flag"));
    }

    // ---- P2-7, P2-9: value checks

    @Test
    void acceptsQuotedNumbersAndCaseInsensitiveBooleans() throws Exception {
        Scalars.reset();
        TestConfig config = load("misc:\n  binder-test:\n    count: '10'\n    flag: FALSE\n    ratio: 3\n");
        ConfigBinder.bindGlobal(new Scalars(), config);

        assertEquals(10, Scalars.count);
        assertFalse(Scalars.flag);
        assertEquals(3.0D, Scalars.ratio);
    }

    @Test
    void rejectsUnparsableScalarsWithFilePathAndType() throws Exception {
        String[][] cases = {
            {"count: abc", "misc.binder-test.count", "int"},
            {"count: 1.5", "misc.binder-test.count", "int"},
            {"big: nope", "misc.binder-test.big", "long"},
            {"ratio: x", "misc.binder-test.ratio", "double"},
            {"flag: oops", "misc.binder-test.flag", "boolean"},
            {"mode: third", "misc.binder-test.mode", "one of"},
        };
        for (String[] testCase : cases) {
            Scalars.reset();
            File file = write("misc:\n  binder-test:\n    " + testCase[0] + "\n");
            TestConfig config = new TestConfig(ConfigFile.loadConfig(file));
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> ConfigBinder.bindGlobal(new Scalars(), config), testCase[0]);
            assertTrue(exception.getMessage().contains(testCase[1]), exception.getMessage());
            assertTrue(exception.getMessage().contains(testCase[2]), exception.getMessage());
            assertTrue(exception.getMessage().contains(file.getName()), exception.getMessage());
            assertEquals(5, Scalars.count, "no field is applied when a value is rejected");
        }
    }

    @Test
    void rejectsValuesWithTheWrongStructure() throws Exception {
        String[] cases = {
            "text: [a, b]",
            "text:\n      inner: 1",
            "flag: [true]",
            "count:\n      inner: 1",
            "mode: [first]",
            "items: scalar",
            "items:\n      inner: 1",
        };
        for (String testCase : cases) {
            Scalars.reset();
            TestConfig config = load("misc:\n  binder-test:\n    " + testCase + "\n");
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> ConfigBinder.bindGlobal(new Scalars(), config), testCase);
            assertTrue(exception.getMessage().contains("misc.binder-test."), exception.getMessage());
        }
    }

    // ---- Reload candidates

    @Test
    void reloadCandidateDoesNotTouchFieldsUntilApplied() throws Exception {
        Reloadable.value = 1;
        Reloadable.other = 2;
        TestConfig config = load("misc:\n  reload-test:\n    value: 8\n    other: bad\n");
        assertThrows(IllegalArgumentException.class, () -> collectGlobalReload(new Reloadable(), config));
        assertEquals(1, Reloadable.value);

        TestConfig valid = load("misc:\n  reload-test:\n    value: 8\n");
        List<ConfigBinder.PendingValue> values = collectGlobalReload(new Reloadable(), valid);
        assertEquals(1, Reloadable.value);
        ConfigBinder.applyAll(values);
        assertEquals(8, Reloadable.value);
    }

    @Test
    void globalReloadKeepsCurrentValueForMissingOptionsAndWritesItBack() throws Exception {
        Reloadable.value = 40;
        Reloadable.other = 50;
        File file = write("misc:\n  reload-test:\n    value: 9\n");
        TestConfig config = new TestConfig(ConfigFile.loadConfig(file));
        ConfigBinder.applyAll(collectGlobalReload(new Reloadable(), config));

        assertEquals(9, Reloadable.value);
        assertEquals(50, Reloadable.other); // deleted from the file: the running value, not the code default 2
        config.configFile.save();
        assertEquals(50, ConfigFile.loadConfig(file).get("misc.reload-test.other"));
    }

    @Test
    void listsAreIndependentCopies() throws Exception {
        Scalars.reset();
        TestConfig config = load("misc:\n  binder-test:\n    items: [x]\n");
        ConfigBinder.bindGlobal(new Scalars(), config);
        List<String> bound = Scalars.items;
        bound.add("mutated");
        TestConfig again = load("misc:\n  binder-test:\n    items: [x]\n");
        ConfigBinder.bindGlobal(new Scalars(), again);
        assertEquals(List.of("x"), Scalars.items);
        assertFalse(bound == Scalars.items);
    }

    // ---- First-value snapshots

    @Test
    void fieldLevelUnsupportedOptionsRestoreTheirFirstValue() throws Exception {
        FieldFixed.fixed = 1;
        FieldFixed.free = 1;
        TestConfig first = load("misc:\n  field-fixed:\n    fixed: 3\n    free: 3\n");
        ConfigBinder.bindGlobal(new FieldFixed(), first);
        ConfigBinder.captureGlobalInitialValues(new FieldFixed());
        assertEquals(3, FieldFixed.fixed);

        File file = write("misc:\n  field-fixed:\n    fixed: 8\n    free: 8\n");
        TestConfig reload = new TestConfig(ConfigFile.loadConfig(file));
        ConfigBinder.applyAll(collectGlobalReload(new FieldFixed(), reload));
        assertEquals(3, FieldFixed.fixed);
        assertEquals(8, FieldFixed.free);
        // The new value is still written to the file for the next start.
        reload.configFile.save();
        assertEquals(8, ConfigFile.loadConfig(file).get("misc.field-fixed.fixed"));
    }

    @Test
    void classLevelUnsupportedModulesRestoreAllOptions() throws Exception {
        TestConfig first = load("misc:\n  class-fixed:\n    first: 3\n    second: [y]\n");
        ConfigBinder.bindGlobal(new ClassFixed(), first);
        ConfigBinder.captureGlobalInitialValues(new ClassFixed());
        List<String> captured = ClassFixed.second;

        TestConfig reload = load("misc:\n  class-fixed:\n    first: 8\n    second: [z]\n");
        ConfigBinder.applyAll(collectGlobalReload(new ClassFixed(), reload));
        assertEquals(3, ClassFixed.first);
        assertEquals(List.of("y"), ClassFixed.second);
        assertFalse(captured == ClassFixed.second, "the restored list is a copy");
    }

    @Test
    void worldSnapshotsBelongToTheirConfiguration() throws Exception {
        // Two worlds are first bound with different values for an option that cannot be reloaded.
        TestConfig defaultsConfig = load("misc:\n  world-test:\n    fixed: 2\n");
        LeafWorldConfig defaultsHolder = worldContainer(defaultsConfig);
        WorldOptions defaults = new WorldOptions();
        ConfigBinder.bindWorldDefaults(defaults, defaults, defaultsConfig);
        ConfigBinder.captureWorldInitialValues(defaults, defaultsHolder);

        LeafWorldConfig worldA = worldContainer(load("misc:\n  world-test:\n    fixed: 2\n"));
        WorldOptions a = new WorldOptions();
        ConfigBinder.applyWorldDefaults(a, defaults);
        ConfigBinder.bindWorldOverride(a, defaults, load("misc:\n  world-test:\n    fixed: 2\n"));
        ConfigBinder.captureWorldInitialValues(a, worldA);

        LeafWorldConfig worldB = worldContainer(load(""));
        WorldOptions b = new WorldOptions();
        ConfigBinder.applyWorldDefaults(b, defaults);
        ConfigBinder.bindWorldOverride(b, defaults, load("misc:\n  world-test:\n    fixed: 4\n"));
        ConfigBinder.captureWorldInitialValues(b, worldB);
        assertEquals(2, a.fixed);
        assertEquals(4, b.fixed);

        // Both override files now say 8; reloading twice keeps each world at its first value.
        for (int round = 0; round < 2; round++) {
            for (WorldOptions[] world : new WorldOptions[][]{{a}, {b}}) {
                WorldOptions active = world[0];
                LeafWorldConfig holder = active == a ? worldA : worldB;
                WorldOptions candidate = new WorldOptions();
                ConfigBinder.applyWorldDefaults(candidate, defaults);
                ConfigBinder.bindWorldOverride(candidate, defaults, load("misc:\n  world-test:\n    fixed: 8\n"));
                List<ConfigBinder.PendingValue> values = new ArrayList<>();
                ConfigBinder.collectWorldReload(active, candidate, holder.initialValues(), values);
                ConfigBinder.applyAll(values);
            }
        }
        assertEquals(2, a.fixed);
        assertEquals(4, b.fixed);

        // A world that is unloaded and loaded again starts from the current override.
        LeafWorldConfig worldBAgain = worldContainer(load(""));
        WorldOptions bAgain = new WorldOptions();
        ConfigBinder.applyWorldDefaults(bAgain, defaults);
        ConfigBinder.bindWorldOverride(bAgain, defaults, load("misc:\n  world-test:\n    fixed: 8\n"));
        ConfigBinder.captureWorldInitialValues(bAgain, worldBAgain);
        assertEquals(8, bAgain.fixed);
        assertEquals(8, worldBAgain.initialValues().values().iterator().next());
    }

    @Test
    void worldConfigurationWithoutUnsupportedOptionsAllocatesNoSnapshot() throws Exception {
        TestConfig config = load("");
        LeafWorldConfig holder = worldContainer(config);
        PlainWorldOptions module = new PlainWorldOptions();
        ConfigBinder.bindWorldDefaults(module, module, config);
        ConfigBinder.captureWorldInitialValues(module, holder);
        assertNull(holder.initialValues());
    }

    @Test
    void worldDefaultsReloadFallsBackToTheActiveModuleAndOverridesInheritDefaults() throws Exception {
        WorldOptions active = new WorldOptions();
        active.plain = 40;
        active.items = new ArrayList<>(List.of("kept"));

        // The candidate defaults file lacks both options: the active values are kept and written back.
        File file = write("misc:\n  world-test:\n    fixed: 2\n");
        TestConfig defaultsConfig = new TestConfig(ConfigFile.loadConfig(file));
        WorldOptions candidate = new WorldOptions();
        ConfigBinder.bindWorldDefaults(candidate, active, defaultsConfig);
        assertEquals(40, candidate.plain);
        assertEquals(List.of("kept"), candidate.items);
        assertFalse(candidate.items == active.items);
        defaultsConfig.configFile.save();
        assertEquals(40, ConfigFile.loadConfig(file).get("misc.world-test.plain"));

        // An override that only defines one option inherits the rest from the candidate defaults and
        // does not complete its file.
        File overrideFile = write("misc:\n  world-test:\n    plain: 5\n");
        TestConfig overrideConfig = new TestConfig(ConfigFile.loadConfig(overrideFile));
        WorldOptions world = new WorldOptions();
        ConfigBinder.applyWorldDefaults(world, candidate);
        ConfigBinder.bindWorldOverride(world, candidate, overrideConfig);
        assertEquals(5, world.plain);
        assertEquals(List.of("kept"), world.items);
        assertFalse(world.items == candidate.items);
        overrideConfig.configFile.save();
        ConfigFile savedOverride = ConfigFile.loadConfig(overrideFile);
        assertFalse(savedOverride.contains("misc.world-test.items"));
    }

    @Test
    void worldOverrideRejectsInvalidValues() throws Exception {
        WorldOptions defaults = new WorldOptions();
        WorldOptions world = new WorldOptions();
        ConfigBinder.applyWorldDefaults(world, defaults);
        TestConfig config = load("misc:\n  world-test:\n    plain: abc\n");
        assertThrows(IllegalArgumentException.class, () -> ConfigBinder.bindWorldOverride(world, defaults, config));
        assertEquals(1, world.plain);
    }

    @Test
    void sameWorldConfigIsReturnedForEveryCapture() throws Exception {
        TestConfig config = load("");
        LeafWorldConfig holder = worldContainer(config);
        WorldOptions module = new WorldOptions();
        ConfigBinder.captureWorldInitialValues(module, holder);
        assertSame(holder.initialValues(), holder.initialValuesForCapture());
    }
}

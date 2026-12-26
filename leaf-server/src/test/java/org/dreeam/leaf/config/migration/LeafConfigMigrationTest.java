package org.dreeam.leaf.config.migration;

import io.github.classgraph.ClassGraph;
import io.github.classgraph.ClassInfo;
import io.github.classgraph.ScanResult;
import io.github.thatsmusic99.configurationmaster.api.ConfigFile;
import org.dreeam.leaf.config.LeafConfig;
import org.dreeam.leaf.config.LogCapture;
import org.dreeam.leaf.config.WorldConfigModule;
import org.dreeam.leaf.config.annotations.ConfigInfo;
import org.dreeam.leaf.config.migration.ConfigMigrationContext.Scope;
import org.dreeam.leaf.config.modules.network.OptimizeNonFlushPacketSending;
import org.dreeam.leaf.config.modules.opt.OptimizeBlockEntities;
import org.dreeam.leaf.config.util.ConfigPaths;
import org.dreeam.leaf.config.util.ConfigVersion;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Version comparison, the migration declarations of the real modules, and how declarations are applied. */
@Tag("LeafTest")
class LeafConfigMigrationTest {

    private static final ConfigVersion OLD = ConfigVersion.parse("0");

    @TempDir
    Path temp;

    private int fileCounter;

    private File file(String content) throws Exception {
        File file = temp.resolve("config-" + this.fileCounter++ + ".yml").toFile();
        Files.writeString(file.toPath(), content);
        return file;
    }

    private ConfigFile load(String content) throws Exception {
        return ConfigFile.loadConfig(file(content));
    }

    // ---- Versions

    @Test
    void versionsCompareByNumber() {
        assertTrue(ConfigVersion.parse("3.9").compareTo(ConfigVersion.parse("3.10")) < 0);
        assertEquals(0, ConfigVersion.parse("3").compareTo(ConfigVersion.parse("3.0")));
        assertTrue(ConfigVersion.parse("3.1.1").compareTo(ConfigVersion.parse("3.1")) > 0);
        assertThrows(IllegalArgumentException.class, () -> ConfigVersion.parse("3.x"));
        assertThrows(IllegalArgumentException.class, () -> ConfigVersion.parse("3..1"));
        assertThrows(IllegalArgumentException.class, () -> ConfigVersion.parse("-1"));
        assertThrows(IllegalArgumentException.class, () -> ConfigVersion.parse(" "));
        assertTrue(ConfigVersion.isBefore("3.9", "3.10"));
        assertTrue(ConfigVersion.isAtLeast("3.10", "3.9"));
    }

    // ---- Declarations of the real modules

    private static List<Class<?>> realModules() {
        List<Class<?>> modules = new ArrayList<>();
        try (ScanResult scan = new ClassGraph().acceptPackages("org.dreeam.leaf.config.modules").enableClassInfo().scan()) {
            for (ClassInfo info : scan.getAllClasses()) {
                if (!info.isInterface() && !info.isAbstract() && !info.isInnerClass()) {
                    modules.add(info.loadClass());
                }
            }
        }
        return modules;
    }

    private record Endpoint(Scope scope, String path) {

        boolean overlaps(Endpoint other) {
            return this.scope == other.scope
                && (this.path.equals(other.path) || this.path.startsWith(other.path + ".") || other.path.startsWith(this.path + "."));
        }
    }

    /** Declarations are not checked at runtime; this is where a wrong one is found. */
    @Test
    void declaredMigrationsAreConsistent() throws Exception {
        List<ConfigMigrationContext.Operation> operations = LeafConfigMigration.collect(OLD, realModules()).operations();
        assertFalse(operations.isEmpty());

        Map<Endpoint, Endpoint> targetOfSource = new HashMap<>();
        for (ConfigMigrationContext.Operation operation : operations) {
            assertFalse(operation.oldPath().isBlank());
            assertFalse(operation.newPath().isBlank());
            Endpoint source = new Endpoint(operation.source(), operation.oldPath());
            Endpoint target = new Endpoint(operation.target(), operation.newPath());
            assertFalse(source.equals(target), "A migration must change the file or the path: " + operation);
            assertFalse(source.overlaps(target), "Paths of one migration must not overlap: " + operation);
            Endpoint previous = targetOfSource.putIfAbsent(source, target);
            assertTrue(previous == null || previous.equals(target), "One source has two targets: " + source);
        }
        for (int first = 0; first < operations.size(); first++) {
            for (int second = first + 1; second < operations.size(); second++) {
                ConfigMigrationContext.Operation one = operations.get(first);
                ConfigMigrationContext.Operation two = operations.get(second);
                Endpoint[] oneEnds = {new Endpoint(one.source(), one.oldPath()), new Endpoint(one.target(), one.newPath())};
                Endpoint[] twoEnds = {new Endpoint(two.source(), two.oldPath()), new Endpoint(two.target(), two.newPath())};
                for (Endpoint a : oneEnds) {
                    for (Endpoint b : twoEnds) {
                        // Equal endpoints chain or share one operation, only partial overlaps are wrong
                        assertFalse(a.overlaps(b) && !a.equals(b), "Paths of two migrations overlap: " + one + " and " + two);
                    }
                }
            }
        }
    }

    /** A value that is moved to a path no module reads is lost. */
    @Test
    void declaredMigrationsEndAtAnExistingOption() throws Exception {
        Set<Endpoint> options = new HashSet<>();
        for (Class<?> module : LeafConfig.getClasses("org.dreeam.leaf.config.modules")) {
            Scope scope = WorldConfigModule.class.isAssignableFrom(module) ? Scope.WORLD_DEFAULTS : Scope.GLOBAL;
            for (Field field : module.getDeclaredFields()) {
                if (field.isAnnotationPresent(ConfigInfo.class)) {
                    options.add(new Endpoint(scope, ConfigPaths.fieldPath(module, field)));
                }
            }
        }

        List<ConfigMigrationContext.Operation> operations = LeafConfigMigration.collect(OLD, realModules()).operations();
        Set<Endpoint> sources = new HashSet<>();
        for (ConfigMigrationContext.Operation operation : operations) {
            sources.add(new Endpoint(operation.source(), operation.oldPath()));
        }
        for (ConfigMigrationContext.Operation operation : operations) {
            Endpoint target = new Endpoint(operation.target(), operation.newPath());
            // The target of a chained migration is the source of the next one
            assertTrue(options.contains(target) || sources.contains(target), "No option at the target of " + operation);
        }
    }

    @Test
    void nonFlushPacketSendingKeepsItsValueFrom30() throws Exception {
        ConfigFile global = load("network:\n  OptimizeNonFlushPacketSending: true\n");
        LeafConfigMigration.migrate(global, load(""), List.of(OptimizeNonFlushPacketSending.class), ConfigVersion.parse("3.0"), ConfigVersion.parse("3.0"));
        assertEquals(true, global.get("network.optimize-non-flush-packet-sending"));
    }

    @Test
    void migrationsOnlyRunForOlderFiles() throws Exception {
        assertEquals(2, LeafConfigMigration.collect(ConfigVersion.parse("3.0"), List.of(OptimizeBlockEntities.class, org.dreeam.leaf.config.modules.opt.OptimizeRandomTick.class)).operations().size());
        assertEquals(0, LeafConfigMigration.collect(ConfigVersion.parse("3.1"), realModules()).operations().size());
        assertEquals(0, LeafConfigMigration.collect(ConfigVersion.parse("3.10"), realModules()).operations().size());
    }

    // ---- Applying migrations

    public static final class RenameModule {

        public static void migrate(ConfigMigrationContext migrations) {
            if (migrations.isBefore("2.0")) {
                migrations.migrate(Scope.GLOBAL, "a.old", Scope.GLOBAL, "a.new");
                migrations.migrate(Scope.GLOBAL, "defaults.old", Scope.WORLD_DEFAULTS, "defaults.new");
                migrations.migrate(Scope.WORLD_DEFAULTS, "toGlobal.old", Scope.GLOBAL, "toGlobal.new");
                migrations.migrate(Scope.WORLD_DEFAULTS, "worldA.old", Scope.WORLD_DEFAULTS, "worldA.new");
            }
        }
    }

    public static final class ChainModule {

        // Chains work in the order they are declared.
        public static void migrate(ConfigMigrationContext migrations) {
            migrations.migrate(Scope.GLOBAL, "chain.a", Scope.GLOBAL, "chain.b");
            migrations.migrate(Scope.GLOBAL, "chain.b", Scope.GLOBAL, "chain.c");
        }
    }

    public static final class SectionSourceModule {

        public static void migrate(ConfigMigrationContext migrations) {
            migrations.migrate(Scope.GLOBAL, "section", Scope.GLOBAL, "target");
        }
    }

    public static final class SectionTargetModule {

        public static void migrate(ConfigMigrationContext migrations) {
            migrations.migrate(Scope.GLOBAL, "source", Scope.GLOBAL, "target");
        }
    }

    @Test
    void movesOptionsBetweenFilesWhenTheVersionIsOlder() throws Exception {
        ConfigFile global = load("a:\n  old: 1\ndefaults:\n  old: 2\n");
        ConfigFile defaults = load("toGlobal:\n  old: 3\nworldA:\n  old: 4\n");
        LeafConfigMigration.migrate(global, defaults, List.of(RenameModule.class), ConfigVersion.parse("1.9"), ConfigVersion.parse("1.9"));

        assertEquals(1, global.get("a.new"));
        assertEquals(2, defaults.get("defaults.new"));
        assertEquals(3, global.get("toGlobal.new"));
        assertEquals(4, defaults.get("worldA.new"));
    }

    @Test
    void everyFileIsMigratedByItsOwnVersion() throws Exception {
        // Global is current, the defaults are old (for example a restored backup): only what starts in the defaults moves.
        ConfigFile global = load("a:\n  old: 1\ndefaults:\n  old: 2\n");
        ConfigFile defaults = load("toGlobal:\n  old: 3\nworldA:\n  old: 4\n");
        LeafConfigMigration.migrate(global, defaults, List.of(RenameModule.class), ConfigVersion.parse("2.0"), ConfigVersion.parse("1.0"));
        assertFalse(global.contains("a.new"));
        assertFalse(defaults.contains("defaults.new"));
        assertEquals(3, global.get("toGlobal.new"));
        assertEquals(4, defaults.get("worldA.new"));

        // And the other way round: the global file is old, the defaults are current.
        ConfigFile oldGlobal = load("a:\n  old: 1\ndefaults:\n  old: 2\n");
        ConfigFile currentDefaults = load("toGlobal:\n  old: 3\nworldA:\n  old: 4\n");
        LeafConfigMigration.migrate(oldGlobal, currentDefaults, List.of(RenameModule.class), ConfigVersion.parse("1.0"), ConfigVersion.parse("2.0"));
        assertEquals(1, oldGlobal.get("a.new"));
        assertEquals(2, currentDefaults.get("defaults.new"));
        assertFalse(oldGlobal.contains("toGlobal.new"));
        assertFalse(currentDefaults.contains("worldA.new"));
    }

    @Test
    void doesNothingWhenTheVersionIsCurrent() throws Exception {
        ConfigFile global = load("a:\n  old: 1\n");
        ConfigFile defaults = load("");
        LeafConfigMigration.migrate(global, defaults, List.of(RenameModule.class), ConfigVersion.parse("2.0"), ConfigVersion.parse("2.0"));
        assertFalse(global.contains("a.new"));
        LeafConfigMigration.migrate(global, defaults, List.of(RenameModule.class), ConfigVersion.parse("2.1"), ConfigVersion.parse("2.1"));
        assertFalse(global.contains("a.new"));
    }

    @Test
    void worldOverridesOnlyGetOptionsMovedWithinTheWorldDefaults() throws Exception {
        File file = file("worldA:\n  old: 4\na:\n  old: 1\ntoGlobal:\n  old: 3\n");
        ConfigFile override = ConfigFile.loadConfig(file);
        try (LogCapture log = new LogCapture("LeafConfigMigration")) {
            assertTrue(LeafConfigMigration.migrateWorldOverride(override, ConfigVersion.parse("1.0"), List.of(RenameModule.class)));
            // The option that moved to the global file can no longer be overridden and is reported
            assertEquals(1, log.warnings().size());
            assertTrue(log.warnings().get(0).contains("toGlobal.old"), log.warnings().get(0));
        }
        assertEquals(4, override.get("worldA.new"));
        assertFalse(override.contains("a.new"));

        ConfigFile current = load("worldA:\n  old: 4\n");
        assertFalse(LeafConfigMigration.migrateWorldOverride(current, ConfigVersion.parse("2.0"), List.of(RenameModule.class)));
    }

    @Test
    void chainedMigrationsRunInOrderAndKeepOnlyTheLastOption() throws Exception {
        File file = file("chain:\n  a: 42\n");
        ConfigFile global = ConfigFile.loadConfig(file);
        LeafConfigMigration.migrate(global, load(""), List.of(ChainModule.class), OLD, OLD);
        global.save();

        ConfigFile saved = ConfigFile.loadConfig(file);
        assertEquals(42, saved.get("chain.c"));
        assertFalse(saved.contains("chain.a"));
        assertFalse(saved.contains("chain.b"));
    }

    @Test
    void newOptionWinsAndOnlyADifferentOldValueIsReported() throws Exception {
        ConfigFile different = load("a:\n  old: 1\n  new: 2\n");
        try (LogCapture log = new LogCapture("LeafConfigMigration")) {
            LeafConfigMigration.migrate(different, load(""), List.of(RenameModule.class), OLD, OLD);
            assertEquals(2, different.get("a.new"));
            assertEquals(1, log.warnings().size());
            assertTrue(log.warnings().get(0).contains("a.old") && log.warnings().get(0).contains("a.new"), log.warnings().get(0));
        }

        ConfigFile same = load("a:\n  old: 2\n  new: 2\n");
        try (LogCapture log = new LogCapture("LeafConfigMigration")) {
            LeafConfigMigration.migrate(same, load(""), List.of(RenameModule.class), OLD, OLD);
            assertEquals(2, same.get("a.new"));
            assertEquals(List.of(), log.warnings());
        }
    }

    @Test
    void rejectsOldOptionsThatAreNullOrSectionsAndTargetsThatAreSections() throws Exception {
        assertThrows(IllegalStateException.class, () -> LeafConfigMigration.migrate(
            load("source:\n"), load(""), List.of(SectionTargetModule.class), OLD, OLD));
        assertThrows(IllegalStateException.class, () -> LeafConfigMigration.migrate(
            load("section:\n  inner: 1\n"), load(""), List.of(SectionSourceModule.class), OLD, OLD));
        assertThrows(IllegalStateException.class, () -> LeafConfigMigration.migrate(
            load("source: 1\ntarget:\n  inner: 1\n"), load(""), List.of(SectionTargetModule.class), OLD, OLD));
    }
}

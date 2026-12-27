package org.dreeam.leaf.config.migration.gale;

import io.github.thatsmusic99.configurationmaster.api.ConfigFile;
import org.dreeam.leaf.config.LogCapture;
import org.dreeam.leaf.config.migration.ConfigBackupSession;
import org.dreeam.leaf.config.util.ConfigPaths;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Gale global and world defaults stages (Gale world overrides are covered by LeafWorldOverrideMigrationTest). */
@Tag("LeafTest")
class GaleConfigMigrationTest {

    // Gale option -> Leaf option, one boolean, one int and one world option
    private static final String BOOK_GALE = "gameplay-mechanics.enable-book-writing";
    private static final String BOOK_LEAF = "gameplay-mechanisms.book-writing.enabled";
    private static final String TIMEOUT_GALE = "misc.premium-account-slow-login-timeout";
    private static final String TIMEOUT_LEAF = "network.premium-account-slow-login-timeout";
    private static final String PER_TICK_GALE = "small-optimizations.max-projectile-chunk-loads.per-tick";
    private static final String PER_TICK_LEAF = "performance.max-projectile-chunk-loads.per-tick";

    @TempDir
    Path temp;

    private Path galeGlobal(String content) throws Exception {
        Path path = temp.resolve("gale-global.yml");
        Files.writeString(path, content);
        return path;
    }

    private ConfigFile leaf(String name, String content) throws Exception {
        File file = temp.resolve(name).toFile();
        Files.writeString(file.toPath(), content);
        return ConfigFile.loadConfig(file);
    }

    private void migrate(ConfigFile global, ConfigFile defaults) {
        GaleConfigMigration.migrate(temp, global, defaults, ConfigBackupSession.create(temp));
    }

    // ---- Definitions

    private static Map<String, String> targets(List<GaleConfigMigration.Mapping> mappings) throws Exception {
        Map<String, String> targets = new HashMap<>();
        for (GaleConfigMigration.Mapping mapping : mappings) {
            Field field = mapping.moduleClass().getDeclaredField(mapping.fieldName());
            String target = ConfigPaths.fieldPath(mapping.moduleClass(), field);
            String previous = targets.putIfAbsent(mapping.oldPath(), target);
            // The same registration twice is harmless, a source with two targets is not
            assertTrue(previous == null || previous.equals(target), "Gale option " + mapping.oldPath() + " has two targets");
        }
        return targets;
    }

    @Test
    void registeredMappingsHaveOneTargetPerSource() throws Exception {
        assertFalse(targets(GaleConfigMigration.registerGlobalMappings()).isEmpty());
        assertFalse(targets(GaleConfigMigration.registerWorldMappings()).isEmpty());
    }

    @Test
    void definitionCheckSeesTwoTargetsOfOneSourceEvenWhenTheResolvedMapWouldHideIt() {
        List<GaleConfigMigration.Mapping> mappings = List.of(
            new GaleConfigMigration.Mapping("a.b", org.dreeam.leaf.config.modules.gameplay.BookWriting.class, "enabled"),
            new GaleConfigMigration.Mapping("a.b", org.dreeam.leaf.config.modules.network.Keepalive.class, "sendMultiple")
        );
        assertThrows(AssertionError.class, () -> targets(mappings));
    }

    @Test
    void everyMappingTargetResolvesWhenMigrating() throws Exception {
        // migrate() resolves all targets even when there is nothing to import; a defective target throws
        migrate(leaf("global.yml", ""), leaf("defaults.yml", ""));
    }

    // ---- Values

    @Test
    void importsMissingValuesConvertedToTheirOptionType() throws Exception {
        galeGlobal("gameplay-mechanics:\n  enable-book-writing: 'no'\nmisc:\n  premium-account-slow-login-timeout: 40.0\n");
        ConfigFile global = leaf("global.yml", "");
        migrate(global, leaf("defaults.yml", ""));

        assertEquals(false, global.get(BOOK_LEAF)); // "no" is a valid false
        assertEquals(40, global.get(TIMEOUT_LEAF));
    }

    @Test
    void worldDefaultsAreImportedFromTheirOwnFile() throws Exception {
        Files.writeString(temp.resolve("gale-world-defaults.yml"),
            "small-optimizations:\n  max-projectile-chunk-loads:\n    per-tick: 3\n");
        ConfigFile global = leaf("global.yml", "");
        ConfigFile defaults = leaf("defaults.yml", "");
        migrate(global, defaults);

        assertEquals(3, defaults.get(PER_TICK_LEAF));
        assertFalse(global.contains(PER_TICK_LEAF));
    }

    @Test
    void nullValuesAreMissingValues() throws Exception {
        galeGlobal("gameplay-mechanics:\n  enable-book-writing:\nmisc:\n  premium-account-slow-login-timeout: ~\n");
        ConfigFile global = leaf("global.yml", "");
        migrate(global, leaf("defaults.yml", ""));

        assertFalse(global.contains(BOOK_LEAF));
        assertFalse(global.contains(TIMEOUT_LEAF));
    }

    @Test
    void invalidMappedValueFailsAndNothingIsImported() throws Exception {
        Path gale = galeGlobal("gameplay-mechanics:\n  enable-book-writing: false\nmisc:\n  premium-account-slow-login-timeout: abc\n");
        ConfigFile global = leaf("global.yml", "");
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
            () -> migrate(global, leaf("defaults.yml", "")));

        assertTrue(exception.getMessage().contains(TIMEOUT_GALE), exception.getMessage());
        assertTrue(exception.getMessage().contains("gale-global.yml"), exception.getMessage());
        assertFalse(global.contains(BOOK_LEAF), "values of the same file are not imported partially");
        assertTrue(Files.exists(gale));

        // "maybe" is no boolean either
        galeGlobal("gameplay-mechanics:\n  enable-book-writing: maybe\n");
        assertThrows(IllegalArgumentException.class, () -> migrate(leaf("global2.yml", ""), leaf("defaults2.yml", "")));
    }

    @Test
    void existingLeafValuesWinAndOnlyDifferentGaleValuesAreReported() throws Exception {
        galeGlobal("gameplay-mechanics:\n  enable-book-writing: false\nmisc:\n  premium-account-slow-login-timeout: 40\n");
        ConfigFile global = leaf("global.yml", "gameplay-mechanisms:\n  book-writing:\n    enabled: true\nnetwork:\n  premium-account-slow-login-timeout: 40\n");
        try (LogCapture log = new LogCapture("GaleConfigMigration")) {
            migrate(global, leaf("defaults.yml", ""));

            assertEquals(true, global.get(BOOK_LEAF));
            assertEquals(40, global.get(TIMEOUT_LEAF));
            assertEquals(1, log.warnings().size(), log.warnings().toString());
            assertTrue(log.warnings().get(0).contains(BOOK_LEAF), log.warnings().get(0));
        }

        // Running it again, as after a failed archive, changes nothing
        migrate(global, leaf("defaults.yml", ""));
        assertEquals(true, global.get(BOOK_LEAF));
    }

    @Test
    void valueWrittenByLeafMigrationCountsAsALeafValue() throws Exception {
        galeGlobal("gameplay-mechanics:\n  enable-book-writing: false\n");
        ConfigFile global = leaf("global.yml", "");
        global.set(BOOK_LEAF, true); // as a Leaf rename that ran earlier does
        migrate(global, leaf("defaults.yml", ""));
        assertEquals(true, global.get(BOOK_LEAF));
    }

    // ---- Unmapped options

    @Test
    void unmappedOptionsAreListedInOneWarning() throws Exception {
        galeGlobal("_version: 1\ngameplay-mechanics:\n  enable-book-writing: true\n  unknown-option: 1\nsomething:\n  else:\n    deep: 2\n");
        try (LogCapture log = new LogCapture("GaleConfigMigration")) {
            migrate(leaf("global.yml", ""), leaf("defaults.yml", ""));
            assertEquals(1, log.warnings().size(), log.warnings().toString());
            String warning = log.warnings().get(0);
            assertTrue(warning.contains("gameplay-mechanics.unknown-option") && warning.contains("something.else.deep"), warning);
            assertFalse(warning.contains("_version") || warning.contains("enable-book-writing"), warning);
        }
    }

    @Test
    void versionOnlyOrFullyMappedFilesDoNotWarn() throws Exception {
        galeGlobal("_version: 1\ngameplay-mechanics:\n  enable-book-writing: true\n");
        try (LogCapture log = new LogCapture("GaleConfigMigration")) {
            migrate(leaf("global.yml", ""), leaf("defaults.yml", ""));
            assertEquals(List.of(), log.warnings());
        }
    }

    @Test
    void missingSourcesDoNothing() throws Exception {
        ConfigFile global = leaf("global.yml", "");
        migrate(global, leaf("defaults.yml", ""));
        assertNull(global.get(BOOK_LEAF));
    }
}

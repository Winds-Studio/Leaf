package org.dreeam.leaf.config;

import io.github.thatsmusic99.configurationmaster.api.ConfigFile;
import io.github.thatsmusic99.configurationmaster.api.ConfigSection;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins down the ConfigurationMaster {@code v2.0.0-rc.3} behavior that the Leaf configuration framework
 * relies on. A failure here means the library changed and the binder, migration and IO assumptions
 * documented in plans/leaf-config-refactor must be re-checked.
 */
@Tag("LeafTest")
class ConfigLibraryBehaviorTest {

    @TempDir
    Path temp;

    private File write(String content) throws Exception {
        File file = temp.resolve("config.yml").toFile();
        Files.writeString(file.toPath(), content);
        return file;
    }

    /** Walking sections with getKeys(false, true) lists every key; deep listings leave nested keys out. */
    @Test
    void sectionsCanBeWalkedForTheirKeys() throws Exception {
        ConfigFile config = ConfigFile.loadConfig(write("_version: 1\na:\n  b: 1\n  c:\n    d: 2\ne: x\nn:\nempty: {}\n"));
        assertEquals(List.of("_version", "a", "e", "n", "empty"), config.getKeys(false, true));
        ConfigSection section = assertInstanceOf(ConfigSection.class, config.get("a"));
        assertEquals(List.of("b", "c"), section.getKeys(false, true));
        ConfigSection nested = assertInstanceOf(ConfigSection.class, section.get("c"));
        assertEquals(List.of("d"), nested.getKeys(false, true));
        assertEquals(2, config.get("a.c.d"));
        assertNull(config.get("n"));
    }

    /** P1-9: loading a missing file creates it immediately. */
    @Test
    void loadingMissingFileCreatesIt() throws Exception {
        File file = temp.resolve("missing.yml").toFile();
        assertFalse(file.exists());
        ConfigFile.loadConfig(file);
        assertTrue(file.exists());
    }

    /** P1-9: constructing a ConfigFile directly neither creates nor reads the file, and it saves like a loaded one. */
    @Test
    void constructingConfigFileDoesNotCreateIt() throws Exception {
        File file = temp.resolve("nested").resolve("fresh.yml").toFile();
        ConfigFile config = new ConfigFile(file);
        assertFalse(file.exists());
        assertFalse(file.getParentFile().exists());
        config.addDefault("a", 1, "comment");
        file.getParentFile().mkdirs();
        config.save();
        assertTrue(file.exists());
        ConfigFile reloaded = ConfigFile.loadConfig(file);
        assertEquals(1, reloaded.get("a"));
        assertTrue(Files.readString(file.toPath()).contains("# comment"));
    }

    /** P1-8: addDefault replaces a value written by set() with the loaded value or the default. */
    @Test
    void addDefaultOverwritesValuesSetAfterLoad() throws Exception {
        ConfigFile config = ConfigFile.loadConfig(write("known: 3\n"));

        config.set("migrated", 9);
        config.addDefault("migrated", 1);
        assertEquals(1, config.get("migrated")); // migrated value lost, replaced by the default

        config.set("known", 5);
        assertEquals(5, config.get("known"));
        config.addDefault("known", 0);
        assertEquals(3, config.get("known")); // replaced by the value loaded from the file

        // The value can be restored by writing it again after registration, comments survive.
        config.set("migrated", 9);
        config.set("known", 5);
        config.addComment("known", "known comment");
        assertEquals(9, config.get("migrated"));
        assertEquals(5, config.get("known"));
    }

    /** P1-8: set(path, null) does not hide a value loaded from the file. */
    @Test
    void setNullDoesNotHideLoadedValue() throws Exception {
        ConfigFile config = ConfigFile.loadConfig(write("old: 9\n"));
        config.set("old", null);
        assertTrue(config.contains("old"));
        assertEquals(9, config.get("old"));

        config.set("runtime", 1);
        config.set("runtime", null);
        assertFalse(config.contains("runtime"));
    }

    /** P1-11, P2-17: save writes only registered or explicitly set keys; unregistered loaded keys are dropped. */
    @Test
    void saveWritesOnlyRegisteredKeys() throws Exception {
        File file = write("known: 1\nextra: 2\nsec:\n  inner: 3\n  other: 4\n");
        ConfigFile config = ConfigFile.loadConfig(file);
        assertTrue(config.contains("extra"));
        config.addDefault("known", 0, "known comment");
        config.addDefault("sec.inner", 0);
        config.set("explicit", 8);
        config.save();

        ConfigFile reloaded = ConfigFile.loadConfig(file);
        assertEquals(1, reloaded.get("known"));
        assertEquals(3, reloaded.get("sec.inner"));
        assertEquals(8, reloaded.get("explicit"));
        assertFalse(reloaded.contains("extra"));
        assertFalse(reloaded.contains("sec.other"));
        assertTrue(Files.readString(file.toPath()).contains("# known comment"));
    }

    /** Explicit null: still contained, reads as null, and is not replaced by addDefault. */
    @Test
    void explicitNullIsPresentButNotReplacedByDefault() throws Exception {
        ConfigFile config = ConfigFile.loadConfig(write("n:\nm: abc\n"));
        assertTrue(config.contains("n"));
        assertNull(config.get("n"));
        config.addDefault("n", 5);
        assertNull(config.get("n"));
        config.set("n", 5);
        assertEquals(5, config.get("n"));
    }

    /** P2-7: the library's fallback getters hide unparsable scalars. */
    @Test
    void fallbackGettersHideUnparsableScalars() throws Exception {
        ConfigFile config = ConfigFile.loadConfig(write("m: abc\nd: 1.5\nq: '10'\nb: oops\nT: TRUE\n"));
        assertEquals(42, config.getInteger("m", 42));
        assertEquals(42L, config.getLong("m", 42L));
        assertEquals(4.5D, config.getDouble("m", 4.5D));
        assertEquals(42, config.getInteger("d", 42));
        assertEquals(10, config.getInteger("q", 42));
        assertEquals(true, config.getBoolean("b", true));
        assertEquals(false, config.getBoolean("b", false));
    }

    /** P2-9: raw values keep their structure; getString stringifies lists. */
    @Test
    void rawValuesKeepStructure() throws Exception {
        ConfigFile config = ConfigFile.loadConfig(write("l: [a, b]\nsec:\n  k: v\n"));
        assertInstanceOf(List.class, config.get("l"));
        assertInstanceOf(ConfigSection.class, config.get("sec"));
        assertEquals("[a, b]", config.getString("l", "d"));
    }
}

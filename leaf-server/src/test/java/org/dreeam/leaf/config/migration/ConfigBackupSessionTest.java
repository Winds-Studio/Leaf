package org.dreeam.leaf.config.migration;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("LeafTest")
class ConfigBackupSessionTest {

    @TempDir
    Path temp;

    private static ConfigBackupSession sessionAt(Path directory) throws Exception {
        Constructor<ConfigBackupSession> constructor = ConfigBackupSession.class.getDeclaredConstructor(Path.class);
        constructor.setAccessible(true);
        return constructor.newInstance(directory);
    }

    @Test
    void noDirectoryIsCreatedUntilSomethingIsMoved() throws Exception {
        Path config = temp.resolve("config");
        Files.createDirectories(config);
        ConfigBackupSession.create(config);
        try (Stream<Path> entries = Files.list(config)) {
            assertEquals(0, entries.count());
        }
    }

    @Test
    void createdDirectoryIsNamedAfterTheStartAndLivesInTheConfigDirectory() throws Exception {
        Path config = temp.resolve("config");
        ConfigBackupSession session = ConfigBackupSession.create(config);
        assertEquals(config, session.directory().getParent());
        assertTrue(session.directory().getFileName().toString().matches("backup-\\d{6}-\\d{6}"));
    }

    @Test
    void everyMoveSharesOneBackupRoot() throws Exception {
        Path root = temp.resolve("backup-test");
        ConfigBackupSession session = sessionAt(root);
        Path first = Files.writeString(temp.resolve("first.yml"), "a: 1\n");
        Path second = Files.writeString(temp.resolve("second.yml"), "b: 2\n");

        session.move(first, Path.of("first.yml"));
        session.move(second, Path.of("nested/dir/second.yml"));

        assertFalse(Files.exists(first));
        assertFalse(Files.exists(second));
        assertEquals("a: 1\n", Files.readString(root.resolve("first.yml")));
        assertEquals("b: 2\n", Files.readString(root.resolve("nested/dir/second.yml")));
        assertEquals(root, session.directory());
    }

    @Test
    void existingDirectoryGetsASuffix() throws Exception {
        Path root = temp.resolve("backup-test");
        Files.createDirectories(root);
        Files.createDirectories(temp.resolve("backup-test-1"));
        ConfigBackupSession session = sessionAt(root);
        Path source = Files.writeString(temp.resolve("source.yml"), "a: 1\n");

        session.move(source, Path.of("source.yml"));

        assertEquals(temp.resolve("backup-test-2"), session.directory());
        assertTrue(Files.isRegularFile(temp.resolve("backup-test-2/source.yml")));
        // The directory is chosen once, later moves keep using it.
        Path other = Files.writeString(temp.resolve("other.yml"), "b: 2\n");
        session.move(other, Path.of("other.yml"));
        assertTrue(Files.isRegularFile(temp.resolve("backup-test-2/other.yml")));
    }

    @Test
    void invalidTargetsAreRejectedAndTheSourceStays() throws Exception {
        ConfigBackupSession session = sessionAt(temp.resolve("backup-test"));
        Path source = Files.writeString(temp.resolve("source.yml"), "a: 1\n");

        assertThrows(IOException.class, () -> session.move(source, Path.of("..").resolve("escape.yml")));
        assertThrows(IOException.class, () -> session.move(source, temp.resolve("absolute.yml").toAbsolutePath()));
        assertTrue(Files.isRegularFile(source));
        assertFalse(Files.exists(temp.resolve("escape.yml")));
    }

    @Test
    void failedMoveKeepsTheSource() throws Exception {
        Path root = temp.resolve("backup-test");
        ConfigBackupSession session = sessionAt(root);
        Path source = Files.writeString(temp.resolve("source.yml"), "a: 1\n");
        Path first = Files.writeString(temp.resolve("first.yml"), "b: 2\n");
        session.move(first, Path.of("target.yml"));

        assertThrows(IOException.class, () -> session.move(source, Path.of("target.yml"))); // already exists
        assertEquals("a: 1\n", Files.readString(source));
    }
}

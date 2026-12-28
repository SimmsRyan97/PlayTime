package com.whiteiverson.minecraft.playtime_plugin.Database;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Driver;
import java.util.logging.Logger;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

public class ArtifactSmokeTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void packagedPluginDownloadsOnlyTheSelectedDriver() throws Exception {
        assumeTrue("Run against the packaged JAR without external JDBC drivers",
                Boolean.getBoolean("playtime.artifactSmoke"));
        Path root = folder.getRoot().toPath();
        Path lib = root.resolve("lib");
        Logger logger = Logger.getAnonymousLogger();
        YamlConfiguration config = new YamlConfiguration();
        DatabaseManager manager = new DatabaseManager(config, logger, folder.getRoot());
        manager.connect();
        assertFalse(Files.exists(lib));
        config.set("database.enabled", true);
        config.set("database.type", "SQLite");
        try {
            manager.connect();
            UserDataManager users = new UserDataManager(manager);
            users.saveUser("00000000-0000-0000-0000-000000000001", "Player", "27.12.2026", 12.5, 0);
            assertEquals(12.5, users.getPlaytime("00000000-0000-0000-0000-000000000001"), 0.001);
            assertTrue(Files.exists(lib.resolve("sqlite-jdbc-3.42.0.0.jar")));
            assertFalse(Files.exists(lib.resolve("mysql-connector-j-8.0.33.jar")));
        } finally {
            manager.close();
        }

        Path mysqlRoot = folder.newFolder("mysql").toPath();
        JdbcDriverLoader loader = new JdbcDriverLoader(mysqlRoot, logger);
        try {
            Driver driver = loader.load("mysql");
            assertTrue(driver.acceptsURL("jdbc:mysql://localhost/playtime"));
            assertTrue(Files.exists(mysqlRoot.resolve("lib").resolve("mysql-connector-j-8.0.33.jar")));
            assertFalse(Files.exists(mysqlRoot.resolve("lib").resolve("sqlite-jdbc-3.42.0.0.jar")));
        } finally {
            loader.close();
        }
    }
}

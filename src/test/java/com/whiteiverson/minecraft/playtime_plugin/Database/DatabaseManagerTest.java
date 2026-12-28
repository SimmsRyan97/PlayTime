package com.whiteiverson.minecraft.playtime_plugin.Database;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

public class DatabaseManagerTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void mysqlDriverIsAvailable() throws Exception {
        assertNotNull(Class.forName("com.mysql.cj.jdbc.Driver"));
    }

    @Test
    public void sqlitePersistsUsersAndRewardsAcrossReconnects() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.set("database.enabled", true);
        config.set("database.type", "SQLite");
        config.set("database.sqlite.file", "playtime.db");
        DatabaseManager manager = new DatabaseManager(config, Logger.getAnonymousLogger(), folder.getRoot());
        String uuid = UUID.randomUUID().toString();
        try {
            manager.connect();
            exerciseUserData(manager, uuid);
            manager.close();
            assertFalse(manager.isEnabled());
            manager.connect();
            UserDataManager users = new UserDataManager(manager);
            assertEquals(123.5, users.getPlaytime(uuid), 0.001);
            assertEquals(8.5, users.getAfkTime(uuid), 0.001);
            assertEquals(Boolean.TRUE, users.getRewards(uuid).get("First reward"));
        } finally {
            manager.close();
        }
    }

    @Test
    public void invalidDatabaseDoesNotChangeConfiguration() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.set("database.enabled", true);
        config.set("database.type", "invalid");
        DatabaseManager manager = new DatabaseManager(config, Logger.getAnonymousLogger(), folder.getRoot());
        try {
            manager.connect();
            fail("Invalid database type should fail");
        } catch (SQLException expected) {
            assertFalse(manager.isEnabled());
            assertTrue(config.getBoolean("database.enabled"));
        } finally {
            manager.close();
        }
    }

    @Test
    public void connectionFailureLeavesDatabaseDisabledForSession() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.set("database.enabled", true);
        config.set("database.type", "SQLite");
        config.set("database.sqlite.file", new File("missing-directory", "playtime.db").getPath());
        DatabaseManager manager = new DatabaseManager(config, Logger.getAnonymousLogger(), folder.getRoot());
        try {
            manager.connect();
            fail("Missing SQLite directory should fail");
        } catch (SQLException expected) {
            assertFalse(manager.isEnabled());
            assertTrue(config.getBoolean("database.enabled"));
        } finally {
            manager.close();
        }
    }

    @Test
    public void mysqlPersistsUsersAndRewardsWhenTestDatabaseIsProvided() throws Exception {
        String host = System.getenv("PLAYTIME_TEST_MYSQL_HOST");
        assumeTrue("Set PLAYTIME_TEST_MYSQL_HOST and database credentials to run MySQL integration test", host != null);
        YamlConfiguration config = new YamlConfiguration();
        config.set("database.enabled", true);
        config.set("database.type", "MySQL");
        config.set("database.mysql.host", host);
        config.set("database.mysql.port", Integer.parseInt(System.getenv().getOrDefault("PLAYTIME_TEST_MYSQL_PORT", "3306")));
        config.set("database.mysql.database_name", System.getenv("PLAYTIME_TEST_MYSQL_DATABASE"));
        config.set("database.mysql.username", System.getenv("PLAYTIME_TEST_MYSQL_USER"));
        config.set("database.mysql.password", System.getenv("PLAYTIME_TEST_MYSQL_PASSWORD"));
        DatabaseManager manager = new DatabaseManager(config, Logger.getAnonymousLogger(), folder.getRoot());
        String uuid = UUID.randomUUID().toString();
        try {
            manager.connect();
            exerciseUserData(manager, uuid);
        } finally {
            if (manager.isEnabled()) {
                try (Connection connection = manager.getConnection()) {
                    for (String table : new String[] {"PlayTime_Rewards", "PlayTime_Users"}) {
                        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM " + table + " WHERE uuid = ?")) {
                            statement.setString(1, uuid);
                            statement.executeUpdate();
                        }
                    }
                }
            }
            manager.close();
        }
    }

    private void exerciseUserData(DatabaseManager manager, String uuid) throws SQLException {
        UserDataManager users = new UserDataManager(manager);
        users.saveUser(uuid, "Player", "27.12.2026", 12, 3);
        assertEquals("27.12.2026", users.loadUser(uuid).get("joined"));
        users.updateUserField(uuid, "username", "Renamed");
        users.updateUserField(uuid, "playtime", 123.5);
        users.updateUserField(uuid, "afk-time", 8.5);
        users.updateReward(uuid, "First reward", false);
        users.updateReward(uuid, "First reward", true);
        assertEquals("Renamed", users.loadUser(uuid).get("username"));
        assertEquals(123.5, users.getPlaytime(uuid), 0.001);
        assertEquals(8.5, users.getAfkTime(uuid), 0.001);
        assertEquals(Boolean.TRUE, users.getRewards(uuid).get("First reward"));
        assertTrue(users.getAllUserUUIDs().contains(uuid));
    }
}

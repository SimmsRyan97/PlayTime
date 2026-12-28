package com.whiteiverson.minecraft.playtime_plugin.Database;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

public class DatabaseManagerTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void disabledDatabaseDoesNotCreateDriverCache() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        DatabaseManager manager = new DatabaseManager(config, Logger.getAnonymousLogger(), folder.getRoot());
        try {
            manager.connect();
            assertFalse(manager.isEnabled());
            assertFalse(new File(folder.getRoot(), "lib").exists());
        } finally {
            manager.close();
        }
    }

    @Test
    public void availableServerDriverIsUsedWithoutCreatingCache() throws Exception {
        JdbcDriverLoader loader = new JdbcDriverLoader(folder.getRoot().toPath(), Logger.getAnonymousLogger());
        try {
            Driver driver = loader.load("sqlite");
            assertSame(Class.forName("org.sqlite.JDBC").getClassLoader(), driver.getClass().getClassLoader());
            assertFalse(new File(folder.getRoot(), "lib").exists());
        } finally {
            loader.close();
        }
    }

    @Test
    public void datasourcePassesMysqlCredentialsAndTimeoutToDriver() throws Exception {
        AtomicReference<Properties> captured = new AtomicReference<>();
        Connection connection = (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{Connection.class}, (proxy, method, args) -> null);
        Driver driver = (Driver) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{Driver.class}, (proxy, method, args) -> {
                    if ("connect".equals(method.getName())) {
                        captured.set((Properties) args[1]);
                        return connection;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        JdbcDataSource source = new JdbcDataSource(driver, "jdbc:mysql://localhost/playtime");
        source.setLoginTimeout(7);
        assertSame(connection, source.getConnection("test-user", "test-password"));
        assertEquals("test-user", captured.get().getProperty("user"));
        assertEquals("test-password", captured.get().getProperty("password"));
        assertEquals("7000", captured.get().getProperty("connectTimeout"));
    }

    @Test
    public void cachedMysqlDriverLoadsWithoutSqlite() throws Exception {
        cacheDriver("com.mysql.cj.jdbc.Driver", "mysql-connector-j-8.0.33.jar");
        JdbcDriverLoader loader = isolatedLoader("com.mysql.");
        try {
            Driver driver = loader.load("mysql");
            assertNotSame(Class.forName("com.mysql.cj.jdbc.Driver").getClassLoader(), driver.getClass().getClassLoader());
            assertTrue(driver.acceptsURL("jdbc:mysql://localhost/playtime"));
            assertFalse(new File(folder.getRoot(), "lib/sqlite-jdbc-3.42.0.0.jar").exists());
        } finally {
            loader.close();
        }
    }

    @Test
    public void cachedSqliteDriverSupportsDatabaseAndReconnects() throws Exception {
        cacheDriver("org.sqlite.JDBC", "sqlite-jdbc-3.42.0.0.jar");
        YamlConfiguration config = new YamlConfiguration();
        config.set("database.enabled", true);
        config.set("database.type", "SQLite");
        config.set("database.sqlite.file", "cached.db");
        DatabaseManager manager = new DatabaseManager(config, Logger.getAnonymousLogger(), folder.getRoot(),
                isolatedLoader("org.sqlite."));
        String uuid = UUID.randomUUID().toString();
        try {
            manager.connect();
            exerciseUserData(manager, uuid);
            manager.close();
            manager.connect();
            assertEquals(123.5, new UserDataManager(manager).getPlaytime(uuid), 0.001);
            assertFalse(new File(folder.getRoot(), "lib/mysql-connector-j-8.0.33.jar").exists());
        } finally {
            manager.close();
        }
    }

    @Test
    public void downloadsOnlySelectedDriverAndReplacesInvalidCacheWhenEnabled() throws Exception {
        assumeTrue("Set -Dplaytime.testDriverDownloads=true to test Maven Central downloads",
                Boolean.getBoolean("playtime.testDriverDownloads"));
        Path lib = folder.getRoot().toPath().resolve("lib");
        Files.createDirectories(lib);
        Path sqlite = lib.resolve("sqlite-jdbc-3.42.0.0.jar");
        Files.write(sqlite, new byte[]{1, 2, 3});
        JdbcDriverLoader sqliteLoader = isolatedLoader("org.sqlite.");
        try {
            assertTrue(sqliteLoader.load("sqlite").acceptsURL("jdbc:sqlite::memory:"));
            assertTrue(Files.size(sqlite) > 1024);
            assertFalse(Files.exists(lib.resolve("mysql-connector-j-8.0.33.jar")));
        } finally {
            sqliteLoader.close();
        }
        JdbcDriverLoader mysqlLoader = isolatedLoader("com.mysql.");
        try {
            assertTrue(mysqlLoader.load("mysql").acceptsURL("jdbc:mysql://localhost/playtime"));
            assertTrue(Files.exists(lib.resolve("mysql-connector-j-8.0.33.jar")));
        } finally {
            mysqlLoader.close();
        }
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
    public void driverCacheFailureLeavesDatabaseDisabledForSession() throws Exception {
        Files.write(folder.getRoot().toPath().resolve("lib"), new byte[]{1});
        YamlConfiguration config = new YamlConfiguration();
        config.set("database.enabled", true);
        config.set("database.type", "SQLite");
        DatabaseManager manager = new DatabaseManager(config, Logger.getAnonymousLogger(), folder.getRoot(),
                isolatedLoader("org.sqlite."));
        try {
            manager.connect();
            fail("A file in place of the driver directory should fail");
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

    private void cacheDriver(String className, String fileName) throws Exception {
        Path lib = folder.getRoot().toPath().resolve("lib");
        Files.createDirectories(lib);
        Path source = new File(Class.forName(className, false, getClass().getClassLoader())
                .getProtectionDomain().getCodeSource().getLocation().toURI()).toPath();
        Files.copy(source, lib.resolve(fileName), StandardCopyOption.REPLACE_EXISTING);
    }

    private JdbcDriverLoader isolatedLoader(String hiddenPrefix) {
        ClassLoader parent = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith(hiddenPrefix)) {
                    throw new ClassNotFoundException(name);
                }
                return super.loadClass(name, resolve);
            }
        };
        return new JdbcDriverLoader(folder.getRoot().toPath(), Logger.getAnonymousLogger(), parent);
    }
}

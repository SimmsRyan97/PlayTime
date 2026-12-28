package com.whiteiverson.minecraft.playtime_plugin.Database;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.logging.Logger;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertTrue;

public class DatabaseManagerTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void connectsToSqliteAndCreatesTables() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.set("database.enabled", true);
        config.set("database.type", "sqlite");
        config.set("database.sqlite.file", "playtime.db");

        DatabaseManager manager = new DatabaseManager(config, Logger.getLogger("DatabaseManagerTest"), temporaryFolder.getRoot());
        try {
            manager.connect();
            try (Statement statement = manager.getConnection().createStatement();
                 ResultSet tables = statement.executeQuery(
                         "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'PlayTime_Users'")) {
                assertTrue(tables.next());
            }
        } finally {
            manager.close();
        }
    }

    @Test
    public void mysqlDriverIsAvailable() throws Exception {
        Class.forName("com.mysql.cj.jdbc.Driver");
    }
}

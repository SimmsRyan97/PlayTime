package com.whiteiverson.minecraft.playtime_plugin.Database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.configuration.file.FileConfiguration;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.logging.Logger;

public class DatabaseManager {
    private HikariDataSource dataSource;
    private final FileConfiguration config;
    private final Logger logger;
    private final File dataFolder;
    private final JdbcDriverLoader driverLoader;
    private String dbType;

    public DatabaseManager(FileConfiguration config, Logger logger, File dataFolder) {
        this(config, logger, dataFolder, new JdbcDriverLoader(dataFolder.toPath(), logger));
    }

    DatabaseManager(FileConfiguration config, Logger logger, File dataFolder, JdbcDriverLoader driverLoader) {
        this.config = config;
        this.logger = logger;
        this.dataFolder = dataFolder;
        this.driverLoader = driverLoader;
    }

    public void connect() throws SQLException {
        if (!config.getBoolean("database.enabled", false)) {
            return;
        }
        dbType = config.getString("database.type", "MySQL").toLowerCase(Locale.ROOT);
        HikariConfig pool = new HikariConfig();
        if ("mysql".equals(dbType)) {
            String host = config.getString("database.mysql.host", "localhost");
            int port = config.getInt("database.mysql.port", 3306);
            String dbName = config.getString("database.mysql.database_name", "playtime_db");
            int timeout = config.getInt("database.database_options.connection_timeout", 30);
            if (timeout < 1 || timeout > Integer.MAX_VALUE / 1000) {
                throw new SQLException("database.database_options.connection_timeout must be between 1 and 2147483 seconds");
            }
            pool.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + dbName
                    + "?autoReconnect=" + config.getBoolean("database.database_options.auto_reconnect", true)
                    + "&connectTimeout=" + (timeout * 1000));
            pool.setUsername(config.getString("database.mysql.username", "root"));
            pool.setPassword(config.getString("database.mysql.password", ""));
            pool.setMaximumPoolSize(10);
            pool.setMinimumIdle(1);
            pool.setConnectionTimeout(timeout * 1000L);
        } else if ("sqlite".equals(dbType)) {
            File dbFile = new File(dataFolder, config.getString("database.sqlite.file", "playtime_data.db"));
            pool.setJdbcUrl("jdbc:sqlite:" + dbFile.getAbsolutePath());
            pool.setMaximumPoolSize(1);
            logger.info("SQLite database location: " + dbFile.getAbsolutePath());
        } else {
            throw new SQLException("Unsupported database type: " + dbType);
        }

        try {
            String jdbcUrl = pool.getJdbcUrl();
            pool.setJdbcUrl(null);
            pool.setDataSource(new JdbcDataSource(driverLoader.load(dbType), jdbcUrl));
            dataSource = new HikariDataSource(pool);
            try (Connection connection = dataSource.getConnection()) {
                createTables(connection);
            }
            logger.info("Database connected successfully.");
        } catch (SQLException | RuntimeException e) {
            close();
            throw new SQLException("Could not initialize " + dbType + " database: " + e.getMessage(), e);
        }
    }

    private void createTables(Connection connection) throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            if ("mysql".equals(dbType)) {
                stmt.executeUpdate("CREATE TABLE IF NOT EXISTS PlayTime_Users ("
                        + "uuid VARCHAR(36) PRIMARY KEY, username VARCHAR(16) NOT NULL, joined DATE NOT NULL,"
                        + "playtime DOUBLE NOT NULL DEFAULT 0, afk_time DOUBLE NOT NULL DEFAULT 0)");
                stmt.executeUpdate("CREATE TABLE IF NOT EXISTS PlayTime_Rewards ("
                        + "id INT AUTO_INCREMENT PRIMARY KEY, uuid VARCHAR(36) NOT NULL,"
                        + "reward_name VARCHAR(255) NOT NULL, claimed BOOLEAN NOT NULL DEFAULT FALSE,"
                        + "UNIQUE KEY unique_reward (uuid, reward_name),"
                        + "FOREIGN KEY (uuid) REFERENCES PlayTime_Users(uuid) ON DELETE CASCADE)");
            } else {
                stmt.executeUpdate("CREATE TABLE IF NOT EXISTS PlayTime_Users ("
                        + "uuid TEXT PRIMARY KEY, username TEXT NOT NULL, joined TEXT NOT NULL,"
                        + "playtime REAL NOT NULL DEFAULT 0, afk_time REAL NOT NULL DEFAULT 0)");
                stmt.executeUpdate("CREATE TABLE IF NOT EXISTS PlayTime_Rewards ("
                        + "id INTEGER PRIMARY KEY AUTOINCREMENT, uuid TEXT NOT NULL,"
                        + "reward_name TEXT NOT NULL, claimed INTEGER NOT NULL DEFAULT 0,"
                        + "UNIQUE(uuid, reward_name),"
                        + "FOREIGN KEY (uuid) REFERENCES PlayTime_Users(uuid) ON DELETE CASCADE)");
            }
        }
    }

    public boolean isEnabled() {
        return dataSource != null && !dataSource.isClosed();
    }

    public boolean isSQLite() {
        return "sqlite".equals(dbType);
    }

    public Connection getConnection() throws SQLException {
        if (!isEnabled()) {
            throw new SQLException("Database is not connected");
        }
        return dataSource.getConnection();
    }

    public void close() {
        if (dataSource != null) {
            dataSource.close();
            dataSource = null;
        }
        driverLoader.close();
    }
}

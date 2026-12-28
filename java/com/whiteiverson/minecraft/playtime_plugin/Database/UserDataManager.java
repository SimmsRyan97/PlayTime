package com.whiteiverson.minecraft.playtime_plugin.Database;

import java.sql.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;

@SuppressWarnings("SqlNoDataSourceInspection")
public class UserDataManager {
    private final DatabaseManager databaseManager;
    private static final DateTimeFormatter JOIN_DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    public UserDataManager(DatabaseManager databaseManager) {
        this.databaseManager = databaseManager;
    }

    // Adds or updates a user by UUID
    public void saveUser(String uuid, String username, String joinedDate, double playtime, double afkTime) throws SQLException {
        String query = "INSERT INTO PlayTime_Users (uuid, username, joined, playtime, afk_time) " +
                "VALUES (?, ?, ?, ?, ?) " +
                "ON DUPLICATE KEY UPDATE username = ?, playtime = ?, afk_time = ?";

        // For SQLite, use different syntax
        if (isSQLite()) {
            query = "INSERT INTO PlayTime_Users (uuid, username, joined, playtime, afk_time) " +
                    "VALUES (?, ?, ?, ?, ?) " +
                    "ON CONFLICT(uuid) DO UPDATE SET username = ?, playtime = ?, afk_time = ?";
        }

        try (Connection connection = databaseManager.getConnection();
             PreparedStatement stmt = connection.prepareStatement(query)) {
            stmt.setString(1, uuid);
            stmt.setString(2, username);
            if (isSQLite()) {
                stmt.setString(3, joinedDate);
            } else {
                try {
                    stmt.setDate(3, Date.valueOf(LocalDate.parse(joinedDate, JOIN_DATE_FORMAT)));
                } catch (DateTimeParseException e) {
                    throw new SQLException("Invalid player join date: " + joinedDate, e);
                }
            }
            stmt.setDouble(4, playtime);
            stmt.setDouble(5, afkTime);

            // Update values
            stmt.setString(6, username);
            stmt.setDouble(7, playtime);
            stmt.setDouble(8, afkTime);

            stmt.executeUpdate();
        }
    }

    // Load user data
    public Map<String, Object> loadUser(String uuid) throws SQLException {
        String query = "SELECT username, joined, playtime, afk_time FROM PlayTime_Users WHERE uuid = ?";
        Map<String, Object> userData = new HashMap<>();

        try (Connection connection = databaseManager.getConnection();
             PreparedStatement stmt = connection.prepareStatement(query)) {
            stmt.setString(1, uuid);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    userData.put("username", rs.getString("username"));
                    userData.put("joined", isSQLite() ? rs.getString("joined")
                            : rs.getDate("joined").toLocalDate().format(JOIN_DATE_FORMAT));
                    userData.put("playtime", rs.getDouble("playtime"));
                    userData.put("afk-time", rs.getDouble("afk_time"));
                }
            }
        }

        return userData;
    }

    // Retrieves playtime using UUID
    public double getPlaytime(String uuid) throws SQLException {
        String query = "SELECT playtime FROM PlayTime_Users WHERE uuid = ?";
        try (Connection connection = databaseManager.getConnection();
             PreparedStatement stmt = connection.prepareStatement(query)) {
            stmt.setString(1, uuid);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getDouble("playtime") : 0.0;
            }
        }
    }

    // Retrieves AFK time using UUID
    public double getAfkTime(String uuid) throws SQLException {
        String query = "SELECT afk_time FROM PlayTime_Users WHERE uuid = ?";
        try (Connection connection = databaseManager.getConnection();
             PreparedStatement stmt = connection.prepareStatement(query)) {
            stmt.setString(1, uuid);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getDouble("afk_time") : 0.0;
            }
        }
    }

    // Retrieves rewards based on UUID
    public Map<String, Boolean> getRewards(String uuid) throws SQLException {
        String query = "SELECT reward_name, claimed FROM PlayTime_Rewards WHERE uuid = ?";
        Map<String, Boolean> rewards = new HashMap<>();

        try (Connection connection = databaseManager.getConnection();
             PreparedStatement stmt = connection.prepareStatement(query)) {
            stmt.setString(1, uuid);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    boolean claimed = isSQLite() ? rs.getInt("claimed") == 1 : rs.getBoolean("claimed");
                    rewards.put(rs.getString("reward_name"), claimed);
                }
            }
        }

        return rewards;
    }

    // Updates a reward for a specific user
    public void updateReward(String uuid, String rewardName, boolean claimed) throws SQLException {
        String query = "INSERT INTO PlayTime_Rewards (uuid, reward_name, claimed) " +
                "VALUES (?, ?, ?) " +
                "ON DUPLICATE KEY UPDATE claimed = ?";

        if (isSQLite()) {
            query = "INSERT INTO PlayTime_Rewards (uuid, reward_name, claimed) " +
                    "VALUES (?, ?, ?) " +
                    "ON CONFLICT(uuid, reward_name) DO UPDATE SET claimed = ?";
        }

        try (Connection connection = databaseManager.getConnection();
             PreparedStatement stmt = connection.prepareStatement(query)) {
            stmt.setString(1, uuid);
            stmt.setString(2, rewardName);

            if (isSQLite()) {
                stmt.setInt(3, claimed ? 1 : 0);
                stmt.setInt(4, claimed ? 1 : 0);
            } else {
                stmt.setBoolean(3, claimed);
                stmt.setBoolean(4, claimed);
            }

            stmt.executeUpdate();
        }
    }

    public void updateUserField(String uuid, String key, Object value) throws SQLException {
        String column;
        if ("playtime".equals(key)) {
            column = "playtime";
        } else if ("afk-time".equals(key)) {
            column = "afk_time";
        } else if ("username".equals(key)) {
            column = "username";
        } else {
            throw new IllegalArgumentException("Unsupported user field: " + key);
        }
        try (Connection connection = databaseManager.getConnection();
             PreparedStatement stmt = connection.prepareStatement("UPDATE PlayTime_Users SET " + column + " = ? WHERE uuid = ?")) {
            stmt.setObject(1, value);
            stmt.setString(2, uuid);
            if (stmt.executeUpdate() == 0) {
                throw new SQLException("Player not found in database: " + uuid);
            }
        }
    }

    // Get all user UUIDs (for /pttop command)
    public java.util.List<String> getAllUserUUIDs() throws SQLException {
        String query = "SELECT uuid FROM PlayTime_Users WHERE playtime > 0 ORDER BY playtime DESC";
        java.util.List<String> uuids = new java.util.ArrayList<>();

        try (Connection connection = databaseManager.getConnection();
             PreparedStatement stmt = connection.prepareStatement(query);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                uuids.add(rs.getString("uuid"));
            }
        }

        return uuids;
    }

    private boolean isSQLite() {
        return databaseManager.isSQLite();
    }
}
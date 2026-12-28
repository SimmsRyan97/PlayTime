package com.whiteiverson.minecraft.playtime_plugin.Database;

import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Enumeration;

public final class JdbcDriverCleanup {
    private JdbcDriverCleanup() {
    }

    public static void deregister() throws SQLException {
        Enumeration<Driver> drivers = DriverManager.getDrivers();
        while (drivers.hasMoreElements()) {
            Driver driver = drivers.nextElement();
            if (driver.getClass().getClassLoader() == JdbcDriverCleanup.class.getClassLoader()) {
                DriverManager.deregisterDriver(driver);
            }
        }
    }
}

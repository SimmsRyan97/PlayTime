package com.whiteiverson.minecraft.playtime_plugin.Database;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

final class JdbcDriverLoader implements AutoCloseable {
    private static final String CENTRAL = "https://repo.maven.apache.org/maven2/";
    private static final long MAX_JAR_SIZE = 32L * 1024 * 1024;
    private final Path libraryFolder;
    private final Logger logger;
    private final ClassLoader parent;
    private DriverClassLoader ownedLoader;
    private String ownedType;

    JdbcDriverLoader(Path dataFolder, Logger logger) {
        this(dataFolder, logger, JdbcDriverLoader.class.getClassLoader());
    }

    JdbcDriverLoader(Path dataFolder, Logger logger, ClassLoader parent) {
        this.libraryFolder = dataFolder.resolve("lib");
        this.logger = logger;
        this.parent = parent;
    }

    Driver load(String type) throws SQLException {
        DriverArtifact artifact = DriverArtifact.forType(type);
        Class<?> driverClass;
        try {
            driverClass = Class.forName(artifact.className, false, parent);
            logger.info("Using available " + type + " JDBC driver.");
        } catch (ClassNotFoundException e) {
            Path jar = getDriverJar(artifact);
            try {
                ownedLoader = new DriverClassLoader(jar.toUri().toURL(), parent);
                ownedType = type;
                driverClass = Class.forName(artifact.className, false, ownedLoader);
            } catch (IOException | ClassNotFoundException | LinkageError ex) {
                close();
                throw new SQLException("Could not load " + type + " JDBC driver from " + jar, ex);
            }
        } catch (LinkageError e) {
            throw new SQLException("Could not link the available " + type + " JDBC driver", e);
        }
        try {
            return driverClass.asSubclass(Driver.class).getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException | ClassCastException | LinkageError e) {
            close();
            throw new SQLException("Could not initialize " + type + " JDBC driver", e);
        }
    }

    private Path getDriverJar(DriverArtifact artifact) throws SQLException {
        try {
            Files.createDirectories(libraryFolder);
            Path target = libraryFolder.resolve(artifact.fileName);
            if (Files.isRegularFile(target)) {
                if (Files.size(target) <= MAX_JAR_SIZE && artifact.sha256.equals(checksum(target))) {
                    logger.info("Using cached JDBC driver: " + artifact.fileName);
                    return target;
                }
                logger.warning("Cached JDBC driver checksum does not match; downloading a replacement: " + artifact.fileName);
            }
            logger.info("Downloading JDBC driver from Maven Central: " + artifact.fileName);
            Path temporary = Files.createTempFile(libraryFolder, artifact.fileName, ".part");
            try {
                HttpURLConnection connection = (HttpURLConnection) URI.create(CENTRAL + artifact.path).toURL().openConnection();
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(30000);
                connection.setInstanceFollowRedirects(false);
                try {
                    if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                        throw new IOException("Maven Central returned HTTP " + connection.getResponseCode());
                    }
                    try (InputStream input = connection.getInputStream();
                         OutputStream output = Files.newOutputStream(temporary)) {
                        byte[] buffer = new byte[8192];
                        long total = 0;
                        int count;
                        while ((count = input.read(buffer)) != -1) {
                            total += count;
                            if (total > MAX_JAR_SIZE) {
                                throw new IOException("JDBC driver download exceeds size limit");
                            }
                            output.write(buffer, 0, count);
                        }
                    }
                } finally {
                    connection.disconnect();
                }
                if (!artifact.sha256.equals(checksum(temporary))) {
                    throw new IOException("Downloaded JDBC driver checksum does not match");
                }
                try {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
                }
                return target;
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            throw new SQLException("Could not obtain JDBC driver " + artifact.fileName, e);
        }
    }

    private static String checksum(Path file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 is unavailable", e);
        }
        try (InputStream input = new DigestInputStream(Files.newInputStream(file), digest)) {
            byte[] buffer = new byte[8192];
            long total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > MAX_JAR_SIZE) {
                    throw new IOException("Cached JDBC driver exceeds size limit");
                }
            }
        }
        StringBuilder result = new StringBuilder(64);
        for (byte value : digest.digest()) {
            result.append(String.format("%02x", value & 0xff));
        }
        return result.toString();
    }

    @Override
    public void close() {
        if (ownedLoader == null) {
            return;
        }
        try {
            Class<?> cleanup = ownedLoader.loadClass(JdbcDriverCleanup.class.getName());
            cleanup.getMethod("deregister").invoke(null);
            if ("mysql".equals(ownedType)) {
                Class<?> mysqlCleanup = ownedLoader.loadClass("com.mysql.cj.jdbc.AbandonedConnectionCleanupThread");
                mysqlCleanup.getMethod("uncheckedShutdown").invoke(null);
            }
        } catch (ReflectiveOperationException | LinkageError e) {
            logger.log(Level.WARNING, "Could not clean up the downloaded JDBC driver", e);
        } finally {
            try {
                ownedLoader.close();
            } catch (IOException e) {
                logger.log(Level.WARNING, "Could not close the JDBC driver class loader", e);
            }
            ownedLoader = null;
            ownedType = null;
        }
    }

    private static final class DriverClassLoader extends URLClassLoader {
        DriverClassLoader(URL jar, ClassLoader parent) {
            super(new URL[]{jar}, parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.equals(JdbcDriverCleanup.class.getName())) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    String resource = name.replace('.', '/') + ".class";
                    try (InputStream input = getParent().getResourceAsStream(resource)) {
                        if (input == null) {
                            throw new ClassNotFoundException(name);
                        }
                        byte[] bytes = input.readAllBytes();
                        loaded = defineClass(name, bytes, 0, bytes.length);
                    } catch (IOException e) {
                        throw new ClassNotFoundException(name, e);
                    }
                }
                if (resolve) {
                    resolveClass(loaded);
                }
                return loaded;
            }
        }
    }

    private enum DriverArtifact {
        MYSQL("mysql", "com.mysql.cj.jdbc.Driver",
                "com/mysql/mysql-connector-j/8.0.33/mysql-connector-j-8.0.33.jar",
                "e2a3b2fc726a1ac64e998585db86b30fa8bf3f706195b78bb77c5f99bf877bd9"),
        SQLITE("sqlite", "org.sqlite.JDBC",
                "org/xerial/sqlite-jdbc/3.42.0.0/sqlite-jdbc-3.42.0.0.jar",
                "53174d76087bb73cc29db9c02766fb921fd7fc652f7952f3609e0018e3dd5ded");

        final String type;
        final String className;
        final String path;
        final String fileName;
        final String sha256;

        DriverArtifact(String type, String className, String path, String sha256) {
            this.type = type;
            this.className = className;
            this.path = path;
            this.fileName = path.substring(path.lastIndexOf('/') + 1);
            this.sha256 = sha256;
        }

        static DriverArtifact forType(String type) throws SQLException {
            for (DriverArtifact artifact : values()) {
                if (artifact.type.equals(type)) {
                    return artifact;
                }
            }
            throw new SQLException("Unsupported database type: " + type);
        }
    }
}

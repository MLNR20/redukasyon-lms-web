package com.mycompany.lms_redukasyon;

import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * For SQL Server URLs, creates the database named in the JDBC URL (databaseName=...) when it
 * does not exist yet, so a fresh machine only needs a running SQL Server instance.
 *
 * <p>The URL comes from {@code LMS_DB_URL} (environment variable or -D property) if set,
 * otherwise from the {@code jakarta.persistence.jdbc.url} property in persistence.xml.
 * {@code LMS_DB_USER} / {@code LMS_DB_PASSWORD} are used for SQL authentication; without
 * them the URL's own settings (e.g. integratedSecurity=true) apply.
 *
 * <p>This runs before the JPA factory is built. If the server cannot be reached or the
 * login may not create databases, it only logs a warning and lets JPA report the
 * real connection error.
 */
public final class DatabaseInitializer {

    private static final Logger LOG = Logger.getLogger(DatabaseInitializer.class.getName());
    private static final String URL_PROPERTY = "jakarta.persistence.jdbc.url";
    private static final String DRIVER = "com.microsoft.sqlserver.jdbc.SQLServerDriver";
    /** Letters, digits and underscore only, so the name is safe inside [brackets]. */
    private static final Pattern SAFE_NAME = Pattern.compile("[A-Za-z0-9_]{1,128}");

    private DatabaseInitializer() {
    }

    /** Settings that override persistence.xml, to pass to createEntityManagerFactory. */
    public static Map<String, Object> connectionOverrides() {
        Map<String, Object> map = new HashMap<>();
        putIfSet(map, URL_PROPERTY, effectiveUrl());
        putIfSet(map, "jakarta.persistence.jdbc.user", setting("LMS_DB_USER"));
        putIfSet(map, "jakarta.persistence.jdbc.password", setting("LMS_DB_PASSWORD"));
        return map;
    }

    public static void ensureDatabaseExists() {
        String url = effectiveUrl();
        if (url == null) {
            LOG.warning("No JDBC URL found; skipping the database existence check.");
            return;
        }
        if (!isSqlServer(url)) {
            return; // e.g. PostgreSQL/Neon: the database already exists; JPA creates the tables
        }

        String database = null;
        StringBuilder serverUrl = new StringBuilder();
        for (String part : url.split(";")) {
            String lower = part.trim().toLowerCase();
            if (lower.startsWith("databasename=") || lower.startsWith("database=")) {
                database = part.substring(part.indexOf('=') + 1).trim();
            } else if (!part.trim().isEmpty()) {
                serverUrl.append(part.trim()).append(';');
            }
        }
        if (database == null || database.isEmpty()) {
            return; // URL targets the login's default database; nothing to create
        }
        if (!SAFE_NAME.matcher(database).matches()) {
            throw new IllegalStateException("Unsupported database name '" + database
                    + "': use only letters, digits and underscore.");
        }

        try {
            Class.forName(DRIVER);
            String user = setting("LMS_DB_USER");
            String password = setting("LMS_DB_PASSWORD");
            try (Connection conn = (user != null)
                    ? DriverManager.getConnection(serverUrl.toString(), user, password)
                    : DriverManager.getConnection(serverUrl.toString())) {
                if (!exists(conn, database)) {
                    try (Statement st = conn.createStatement()) {
                        st.executeUpdate("CREATE DATABASE [" + database + "]");
                    }
                    LOG.log(Level.INFO, "Created database {0}", database);
                }
            }
        } catch (ClassNotFoundException | SQLException e) {
            LOG.log(Level.WARNING, "Could not check or create database '" + database + "': " + e.getMessage(), e);
        }
    }

    /**
     * The JDBC URL to use: LMS_DB_URL if set, else the one in persistence.xml. When a SQL
     * login is configured (LMS_DB_USER), integratedSecurity is removed, because it would
     * otherwise override the user name and password.
     */
    private static String effectiveUrl() {
        String url = setting("LMS_DB_URL");
        if (url == null) {
            url = urlFromPersistenceXml();
        }
        if (url != null && isSqlServer(url) && setting("LMS_DB_USER") != null) {
            StringBuilder kept = new StringBuilder();
            for (String part : url.split(";")) {
                String p = part.trim();
                if (!p.isEmpty() && !p.toLowerCase().startsWith("integratedsecurity=")) {
                    kept.append(p).append(';');
                }
            }
            url = kept.toString();
        }
        return url;
    }

    private static boolean isSqlServer(String url) {
        return url.toLowerCase().startsWith("jdbc:sqlserver:");
    }

    private static boolean exists(Connection conn, String database) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT DB_ID(?)")) {
            ps.setString(1, database);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getObject(1) != null;
            }
        }
    }

    private static String urlFromPersistenceXml() {
        try (InputStream in = DatabaseInitializer.class.getClassLoader().getResourceAsStream("META-INF/persistence.xml")) {
            if (in == null) {
                return null;
            }
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true); // needed for getElementsByTagNameNS
            NodeList props = factory.newDocumentBuilder().parse(in).getElementsByTagNameNS("*", "property");
            for (int i = 0; i < props.getLength(); i++) {
                Element p = (Element) props.item(i);
                if (URL_PROPERTY.equals(p.getAttribute("name"))) {
                    return p.getAttribute("value");
                }
            }
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Could not read persistence.xml: " + e.getMessage(), e);
        }
        return null;
    }

    private static void putIfSet(Map<String, Object> map, String key, String value) {
        if (value != null) {
            map.put(key, value);
        }
    }

    private static String setting(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isEmpty()) {
            value = System.getenv(name);
        }
        return (value == null || value.isEmpty()) ? null : value;
    }
}

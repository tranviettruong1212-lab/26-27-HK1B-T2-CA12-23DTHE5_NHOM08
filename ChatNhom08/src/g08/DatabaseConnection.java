package g08;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.Properties;

/** Server only. Each caller owns one connection and must close it. */
public final class DatabaseConnection {
    private DatabaseConnection() {}

    private static final String SESSION =
        "SET QUOTED_IDENTIFIER ON; SET ANSI_NULLS ON; SET ANSI_PADDING ON; " +
        "SET ANSI_WARNINGS ON; SET ARITHABORT ON; SET CONCAT_NULL_YIELDS_NULL ON; " +
        "SET NUMERIC_ROUNDABORT OFF; SET LOCK_TIMEOUT 5000;";

    public static Connection open() throws SQLException {
        return open(System.getenv());
    }

    private static String required(Map<String, String> env, String key) {
        String value = env.get(key);
        if (value == null || value.trim().isEmpty())
            throw new IllegalArgumentException("Missing " + key);
        return value;
    }

    static Connection open(Map<String, String> env) throws SQLException {
        String host = env.getOrDefault("CHAT_DB_SERVER", "localhost");
        String port = env.getOrDefault("CHAT_DB_PORT", "1433");
        String db = required(env, "CHAT_DB_NAME");
        String auth = env.getOrDefault("CHAT_DB_AUTH", "windows");
        String trust = env.getOrDefault("CHAT_DB_TRUST_CERT", "false");
        if (!host.matches("[A-Za-z0-9._-]+"))
            throw new IllegalArgumentException("Invalid CHAT_DB_SERVER");
        if (!port.matches("[1-9][0-9]{0,4}") || Integer.parseInt(port) > 65535)
            throw new IllegalArgumentException("Invalid CHAT_DB_PORT");
        if (!"false".equalsIgnoreCase(trust) && !"true".equalsIgnoreCase(trust))
            throw new IllegalArgumentException("Invalid CHAT_DB_TRUST_CERT");

        Properties options = new Properties();
        options.setProperty("serverName", host);
        options.setProperty("portNumber", port);
        options.setProperty("databaseName", db);
        options.setProperty("applicationName", "GroupChatServer");
        options.setProperty("encrypt", "true");
        options.setProperty("trustServerCertificate", trust);
        options.setProperty("loginTimeout", "5");
        options.setProperty("queryTimeout", "10");
        options.setProperty("socketTimeout", "15000");
        options.setProperty("connectRetryCount", "0");
        if ("windows".equalsIgnoreCase(auth)) {
            options.setProperty("integratedSecurity", "true");
            options.setProperty("authenticationScheme", "NativeAuthentication");
        } else if ("sql".equalsIgnoreCase(auth)) {
            options.setProperty("user", required(env, "CHAT_DB_USER"));
            options.setProperty("password", required(env, "CHAT_DB_PASSWORD"));
        } else {
            throw new IllegalArgumentException("Invalid CHAT_DB_AUTH");
        }

        Connection connection = DriverManager.getConnection("jdbc:sqlserver://", options);
        try {
            try (Statement statement = connection.createStatement()) {
                statement.execute(SESSION);
            }
            return connection;
        } catch (SQLException | RuntimeException failure) {
            try {
                connection.close();
            } catch (SQLException closing) {
                failure.addSuppressed(closing);
            }
            throw failure;
        }
    }
}

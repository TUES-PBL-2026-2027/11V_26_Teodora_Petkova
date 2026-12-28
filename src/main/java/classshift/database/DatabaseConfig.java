package classshift.database;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public class DatabaseConfig {
    private final String host;
    private final int port;
    private final String databaseName;
    private final String username;
    private final String password;

    public DatabaseConfig(String host, int port, String databaseName, String username, String password) {
        this.host = required(host, "POSTGRES_HOST");
        if (!host.matches("[A-Za-z0-9._-]+|\\[[0-9a-fA-F:]+\\]")) {
            throw new IllegalArgumentException("POSTGRES_HOST must be a host without a scheme or port");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("POSTGRES_PORT must be between 1 and 65535");
        }
        this.port = port;
        this.databaseName = required(databaseName, "POSTGRES_DB");
        this.username = required(username, "POSTGRES_USER");
        this.password = required(password, "POSTGRES_PASSWORD");
    }

    public static DatabaseConfig fromEnvironment() {
        return fromEnvironment(System.getenv());
    }

    static DatabaseConfig fromEnvironment(Map<String, String> env) {
        String port = required(env.get("POSTGRES_PORT"), "POSTGRES_PORT");
        if (!port.matches("[0-9]{1,5}")) {
            throw new IllegalArgumentException("POSTGRES_PORT must be a numeric TCP port");
        }
        return new DatabaseConfig(env.getOrDefault("POSTGRES_HOST", "127.0.0.1"),
                Integer.parseInt(port), env.getOrDefault("POSTGRES_DB", "classshift"),
                env.get("POSTGRES_USER"), env.get("POSTGRES_PASSWORD"));
    }

    private static String required(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
        return value;
    }

    public String getDatabaseName() {
        return databaseName;
    }

    public String getJdbcUrl() {
        return "jdbc:postgresql://" + host + ":" + port + "/"
                + URLEncoder.encode(databaseName, StandardCharsets.UTF_8);
    }

    String getUsername() {
        return username;
    }

    String getPassword() {
        return password;
    }
}

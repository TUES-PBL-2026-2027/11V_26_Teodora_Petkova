package classshift.database;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseConfigTest {
    private Map<String, String> environment() {
        Map<String, String> env = new HashMap<>();
        env.put("POSTGRES_PORT", "5433");
        env.put("POSTGRES_USER", "example");
        env.put("POSTGRES_PASSWORD", "test-only-value");
        return env;
    }

    private void assertInvalid(Map<String, String> env, String field) {
        try {
            DatabaseConfig.fromEnvironment(env);
            fail("Expected invalid " + field);
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains(field));
            assertFalse(expected.getMessage().contains("test-only-value"));
        }
    }

    @Test
    void existingComposeVariablesUsePublishedPortWithoutCredentialsInUrl() {
        DatabaseConfig config = DatabaseConfig.fromEnvironment(environment());
        assertEquals("jdbc:postgresql://127.0.0.1:5433/classshift", config.getJdbcUrl());
        assertEquals("classshift", config.getDatabaseName());
        assertEquals("example", config.getUsername());
        assertFalse(config.toString().contains("test-only-value"));
    }

    @Test
    void customHostPortAndDatabaseAreSupported() {
        Map<String, String> env = environment();
        env.put("POSTGRES_HOST", "db.example.invalid");
        env.put("POSTGRES_PORT", "6543");
        env.put("POSTGRES_DB", "classshift_test");
        DatabaseConfig config = DatabaseConfig.fromEnvironment(env);
        assertEquals("jdbc:postgresql://db.example.invalid:6543/classshift_test", config.getJdbcUrl());
    }

    @Test
    void missingRequiredVariablesAreRejected() {
        for (String key : new String[]{"POSTGRES_PORT", "POSTGRES_USER", "POSTGRES_PASSWORD"}) {
            Map<String, String> env = environment();
            env.remove(key);
            assertInvalid(env, key);
        }
    }

    @Test
    void blankValuesAreRejectedEvenForOptionalOverrides() {
        for (String key : new String[]{"POSTGRES_HOST", "POSTGRES_DB", "POSTGRES_PORT",
                "POSTGRES_USER", "POSTGRES_PASSWORD"}) {
            Map<String, String> env = environment();
            env.put(key, "  ");
            assertInvalid(env, key);
        }
    }

    @Test
    void rejectsMalformedAndOutOfRangePorts() {
        for (String value : new String[]{"port", "-1", "0", "65536", "999999999999"}) {
            Map<String, String> env = environment();
            env.put("POSTGRES_PORT", value);
            assertInvalid(env, "POSTGRES_PORT");
        }
    }

    @Test
    void hostCannotSupplyJdbcOptions() {
        Map<String, String> env = environment();
        env.put("POSTGRES_HOST", "localhost/db?password=test-only-value");
        assertInvalid(env, "POSTGRES_HOST");
    }
}

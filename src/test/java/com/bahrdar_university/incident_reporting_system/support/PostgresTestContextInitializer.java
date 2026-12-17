package com.bahrdar_university.incident_reporting_system.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * Provides an isolated PostgreSQL database for all @SpringBootTest runs:
 * uses Testcontainers PostgreSQL whenever Testcontainers and Docker are available,
 * and falls back to an isolated local database (incident_reporting_test_db) otherwise.
 */
public class PostgresTestContextInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final Logger log = LoggerFactory.getLogger(PostgresTestContextInitializer.class);
    private static final String TEST_DB_NAME = "incident_reporting_test_db";
    private static volatile Object container;
    private static volatile boolean localTestDbPrepared = false;

    @Override
    public void initialize(ConfigurableApplicationContext ctx) {
        Environment env = ctx.getEnvironment();
        if ("true".equals(env.getProperty("org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTestContextBootstrapper"))) {
            return;
        }
        if (tryConfigureTestcontainers(ctx)) {
            return;
        }

        String adminUrl = env.getProperty("DB_URL", "jdbc:postgresql://localhost:5432/postgres");
        String baseAdminUrl = adminUrl.replaceFirst("/[^/?]+(\\?.*)?$", "/postgres$1");
        String user = env.getProperty("spring.datasource.username", env.getProperty("DB_USERNAME", "postgres"));
        String pass = env.getProperty("spring.datasource.password");
        if (pass == null || pass.isBlank()) {
            pass = env.getProperty("DB_PASSWORD", "kassa");
        }
        if (pass.isBlank()) {
            pass = "kassa";
        }
        ensureLocalTestDatabase(baseAdminUrl, user, pass);

        String testUrl = baseAdminUrl.replaceFirst("/postgres(\\?.*)?$", "/" + TEST_DB_NAME + "$1");
        TestPropertyValues.of(
                "spring.datasource.url=" + testUrl,
                "spring.datasource.username=" + user,
                "spring.datasource.password=" + pass
        ).applyTo(ctx.getEnvironment());
    }

    private static synchronized boolean tryConfigureTestcontainers(ConfigurableApplicationContext ctx) {
        try {
            Class<?> dockerFactoryClass = Class.forName("org.testcontainers.DockerClientFactory");
            Object instance = dockerFactoryClass.getMethod("instance").invoke(null);
            boolean available = (boolean) dockerFactoryClass.getMethod("isDockerAvailable").invoke(instance);
            if (!available) {
                return false;
            }
            Class<?> pgClass = Class.forName("org.testcontainers.containers.PostgreSQLContainer");
            if (container == null) {
                Object pg = pgClass.getConstructor(String.class).newInstance("postgres:17-alpine");
                pgClass.getMethod("withDatabaseName", String.class).invoke(pg, TEST_DB_NAME);
                pgClass.getMethod("withUsername", String.class).invoke(pg, "test");
                pgClass.getMethod("withPassword", String.class).invoke(pg, "test");
                pgClass.getMethod("start").invoke(pg);
                container = pg;
                log.info("Started Testcontainers PostgreSQL at {}", pgClass.getMethod("getJdbcUrl").invoke(pg));
            }
            String jdbcUrl = (String) pgClass.getMethod("getJdbcUrl").invoke(container);
            String username = (String) pgClass.getMethod("getUsername").invoke(container);
            String password = (String) pgClass.getMethod("getPassword").invoke(container);
            TestPropertyValues.of(
                    "spring.datasource.url=" + jdbcUrl,
                    "spring.datasource.username=" + username,
                    "spring.datasource.password=" + password
            ).applyTo(ctx.getEnvironment());
            return true;
        } catch (Throwable ex) {
            return false;
        }
    }

    private static synchronized void ensureLocalTestDatabase(String adminUrl, String user, String pass) {
        if (localTestDbPrepared) {
            return;
        }
        String testUrl = adminUrl.replaceFirst("/postgres(\\?.*)?$", "/" + TEST_DB_NAME + "$1");
        try (Connection conn = DriverManager.getConnection(adminUrl, user, pass);
             ResultSet rs = conn.getMetaData().getCatalogs()) {
            boolean exists = false;
            while (rs.next()) {
                if (TEST_DB_NAME.equalsIgnoreCase(rs.getString("TABLE_CAT"))) {
                    exists = true;
                    break;
                }
            }
            if (exists && hasStaleFlywayHistory(testUrl, user, pass)) {
                try (Statement st = conn.createStatement()) {
                    st.execute("SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '"
                            + TEST_DB_NAME + "' AND pid <> pg_backend_pid()");
                    st.execute("DROP DATABASE IF EXISTS " + TEST_DB_NAME);
                    exists = false;
                    log.info("Dropped stale isolated test database {} due to outdated Flyway history", TEST_DB_NAME);
                }
            }
            if (!exists) {
                try (Statement st = conn.createStatement()) {
                    st.execute("CREATE DATABASE " + TEST_DB_NAME);
                    log.info("Created isolated local test database {}", TEST_DB_NAME);
                }
            }
            localTestDbPrepared = true;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to prepare isolated test database " + TEST_DB_NAME, ex);
        }
    }

    private static boolean hasStaleFlywayHistory(String testUrl, String user, String pass) {
        try (Connection testConn = DriverManager.getConnection(testUrl, user, pass);
             Statement st = testConn.createStatement();
             ResultSet existsRs = st.executeQuery(
                     "SELECT EXISTS (SELECT 1 FROM information_schema.tables "
                             + "WHERE table_schema = 'public' AND table_name = 'flyway_schema_history')")) {
            if (!existsRs.next() || !existsRs.getBoolean(1)) {
                return false;
            }
            try (ResultSet staleRs = st.executeQuery(
                    "SELECT COUNT(*) FROM flyway_schema_history WHERE (version IS NOT NULL AND version NOT IN ('1', '2')) OR success = false")) {
                return staleRs.next() && staleRs.getInt(1) > 0;
            }
        } catch (Exception ex) {
            log.warn("Could not inspect Flyway history in {}: {}", TEST_DB_NAME, ex.getMessage());
            return false;
        }
    }
}

package com.nure.rehabequipment;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.*;
import java.util.*;

abstract class PostgresSupport {
    private static final PostgreSQLContainer CONTAINER;
    static final String rootUrl, user, password, url;
    static final String bootstrapPassword = UUID.randomUUID().toString();

    static {
        String configured = System.getenv("REHAB_TEST_URL");
        if (configured == null || configured.isBlank()) {
            CONTAINER = new PostgreSQLContainer("postgres:17-alpine");
            CONTAINER.start();
            rootUrl = CONTAINER.getJdbcUrl();
            user = CONTAINER.getUsername();
            password = CONTAINER.getPassword();
        } else {
            CONTAINER = null;
            rootUrl = configured;
            user = System.getenv("REHAB_TEST_USER");
            password = System.getenv("REHAB_TEST_PASSWORD");
        }
        url = newSchema();
    }

    static String newSchema() {
        String schema = "verify_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = DriverManager.getConnection(rootUrl, user, password);
                var sql = connection.createStatement()) {
            sql.execute("create extension if not exists btree_gist with schema public");
            sql.execute("create schema " + schema);
        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Cannot initialize the isolated PostgreSQL test schema.", e);
        }
        return rootUrl
                + (rootUrl.contains("?") ? "&" : "?")
                + "currentSchema="
                + schema
                + ",public";
    }

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry props) {
        props.add("spring.datasource.url", () -> url);
        props.add("spring.datasource.username", () -> user);
        props.add("spring.datasource.password", () -> password);
        props.add("spring.flyway.url", () -> url);
        props.add("spring.flyway.user", () -> user);
        props.add("spring.flyway.password", () -> password);
        props.add("rehab.bootstrap.username", () -> "integration-admin");
        props.add("rehab.bootstrap.password", () -> bootstrapPassword);
        props.add("rehab.readiness.cache-enabled", () -> false);
    }
}

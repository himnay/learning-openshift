package com.org.openshift.support;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * One Postgres container per JVM, shared by every subclass. It is started by hand on purpose:
 * with {@code @Testcontainers} and {@code @Container}, JUnit would stop it after each test class,
 * while Spring keeps its cached context, whose connections then lead nowhere.
 * Testcontainers removes the container when the JVM ends.
 */
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("openshift_db")
            .withUsername("openshift")
            .withPassword("openshift");

    static {
        POSTGRES.start();
    }
}

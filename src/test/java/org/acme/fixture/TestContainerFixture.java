package org.acme.fixture;

import java.util.HashMap;
import java.util.Map;

import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;

/**
 * Тестовая фикстура: поднимает PostgreSQL в Testcontainers и настраивает
 * datasource (JDBC + reactive) для тестов Quarkus.
 *
 * <p>Контейнер статический и переиспользуется между тестами в рамках JVM —
 * Testcontainers не поднимает БД заново на каждый тестовый класс.
 *
 * <p>Схема {@code geomap} и таблицы создаются через Flyway при старте
 * приложения (миграции V1..V3), поэтому {@code withInitScript} не нужен.
 *
 * <p>Аннотацию {@code @WithTestResource(TestContainerFixture.class)} следует
 * ставить на каждый {@code @QuarkusTest}-класс.
 */
public class TestContainerFixture implements QuarkusTestResourceLifecycleManager {

    /** Образ PostgreSQL; синхронизирован с продакшен-версией. */
    private static final String POSTGRES_IMAGE = "postgres:15.15";

    /** Имя базы. */
    private static final String DB_NAME = "geomap";

    /** Пользователь (суперпользователь в контейнере). */
    private static final String DB_USER = "test";

    /** Пароль. */
    private static final String DB_PASSWORD = "test";

    private static PostgreSQLContainer<?> postgres;

    private static boolean started = false;

    static {
        System.setProperty("testcontainers.pull.timeout", "120000");

        // Shutdown hook на случай, если Quarkus не вызовет stop() (например, kill -9)
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (postgres != null && postgres.isRunning()) {
                postgres.stop();
            }
        }));
    }

    @Override
    public Map<String, String> start() {
        synchronized (TestContainerFixture.class) {
            if (!started) {
                postgres = new PostgreSQLContainer<>(
                        DockerImageName.parse(POSTGRES_IMAGE)
                                .asCompatibleSubstituteFor("postgres"))
                        .withDatabaseName(DB_NAME)
                        .withUsername(DB_USER)
                        .withPassword(DB_PASSWORD);
                // Без withInitScript: схему geomap и таблицы создаёт Flyway
                postgres.start();
                started = true;
            }
        }
        return buildConfiguration();
    }

    private Map<String, String> buildConfiguration() {
        Map<String, String> conf = new HashMap<>();

        // --- Datasource: общие параметры ---
        conf.put("quarkus.datasource.db-kind", "postgresql");
        conf.put("quarkus.datasource.username", postgres.getUsername());
        conf.put("quarkus.datasource.password", postgres.getPassword());

        // --- JDBC: используется Flyway ---
        String jdbcUrl = postgres.getJdbcUrl();   // jdbc:postgresql://host:port/db
        conf.put("quarkus.datasource.jdbc.url", jdbcUrl);

        // --- Reactive: используется Hibernate Reactive (без jdbc: префикса) ---
        String reactiveUrl = jdbcUrl.replaceFirst("^jdbc:", "");
        conf.put("quarkus.datasource.reactive.url", reactiveUrl);

        // --- Hibernate: схемой управляет Flyway ---
        // В Quarkus 4 свойство переехало в schema-management.strategy
        conf.put("quarkus.hibernate-orm.schema-management.strategy", "none");

        return conf;
    }

    @Override
    public void stop() {
        // Контейнер переиспользуется между тестами — останавливаем только через shutdown hook.
    }
}
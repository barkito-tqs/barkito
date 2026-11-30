package pt.ua.tqs.barkito;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * The one PostgreSQL container every Spring-context test shares. It is a static field, not a bean,
 * so the cached contexts (slices, MockMvc, full application) reuse the same container per JVM.
 * Tests opt in with {@code @ImportTestcontainers(PostgresTestcontainer.class)}.
 */
public interface PostgresTestcontainer {

  @Container @ServiceConnection
  PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");
}

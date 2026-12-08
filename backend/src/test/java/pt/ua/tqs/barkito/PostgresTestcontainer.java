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

  /**
   * Room for the pool of every cached context: each keeps up to 10 connections open, and with the
   * contexts the integration tests now cache, PostgreSQL's default of 100 runs out when the
   * Cucumber suite starts last (as with {@code -Dfailsafe.runOrder=reversealphabetical}).
   */
  int MAX_CONNECTIONS = 300;

  @Container @ServiceConnection
  PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:18-alpine")
          .withCommand("postgres", "-c", "max_connections=" + MAX_CONNECTIONS);
}

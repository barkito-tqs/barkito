package pt.ua.tqs.barkito;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;

@SpringBootTest
@ImportTestcontainers(PostgresTestcontainer.class)
class BarkitoBackendApplicationIT {

  @Test
  void contextLoads() {}
}

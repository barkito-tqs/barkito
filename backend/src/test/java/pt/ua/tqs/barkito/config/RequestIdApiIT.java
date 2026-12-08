package pt.ua.tqs.barkito.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import pt.ua.tqs.barkito.ApiIntegrationTest;
import pt.ua.tqs.barkito.accounts.models.Role;

/** BRK-1267: over HTTP, every response carries its request id, and the logs are ECS JSON. */
@ExtendWith(OutputCaptureExtension.class)
class RequestIdApiIT extends ApiIntegrationTest {

  @Test
  void everyResponseCarriesItsRequestIdEvenWhenRefused() {
    as(Role.OPERATOR)
        .header(RequestIdFilter.HEADER, "api-it-1267")
        .get("/api/v1/boats")
        .then()
        .statusCode(200)
        .header(RequestIdFilter.HEADER, equalTo("api-it-1267"));

    anonymous()
        .get("/api/v1/boats")
        .then()
        .statusCode(401)
        .header(RequestIdFilter.HEADER, not(emptyOrNullString()));
  }

  @Test
  void aLogLineOfARequestIsOneJsonObjectWithItsRequestId(CapturedOutput output) {
    MDC.put(RequestIdFilter.MDC_KEY, "api-it-json");
    try {
      LoggerFactory.getLogger(RequestIdApiIT.class).info("Handling a request");
    } finally {
      MDC.remove(RequestIdFilter.MDC_KEY);
    }

    assertThat(output.getOut().lines().filter(line -> line.contains("Handling a request")))
        .singleElement()
        .satisfies(
            line ->
                assertThat(line)
                    .startsWith("{")
                    .endsWith("}")
                    .contains("\"requestId\":\"api-it-json\"")
                    .contains("\"service\":{\"name\":\"barkito-backend\"}"));
  }
}

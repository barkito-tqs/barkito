package pt.ua.tqs.barkito.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** BRK-1267: every request gets an id, in its log lines and in the response. */
class RequestIdFilterTest {

  private final RequestIdFilter filter = new RequestIdFilter();

  private final AtomicReference<String> loggedId = new AtomicReference<>();

  /** Runs the filter and returns the response; {@link #loggedId} is the id while it ran. */
  private MockHttpServletResponse handle(String sentId) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/boats");
    if (sentId != null) {
      request.addHeader(RequestIdFilter.HEADER, sentId);
    }
    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(
        request, response, (req, res) -> loggedId.set(MDC.get(RequestIdFilter.MDC_KEY)));
    return response;
  }

  @Test
  void aRequestWithoutAnIdGetsANewOneInItsLogsAndItsResponse() throws Exception {
    MockHttpServletResponse response = handle(null);

    String id = response.getHeader(RequestIdFilter.HEADER);
    assertThat(UUID.fromString(id)).isNotNull();
    assertThat(loggedId.get()).isEqualTo(id);
    assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
  }

  /** The id of a proxy is kept; one that could inject text into the logs is replaced. */
  @Test
  void aWellFormedIdIsKeptAndAnyOtherIsReplaced() throws Exception {
    assertThat(handle("edge-42").getHeader(RequestIdFilter.HEADER)).isEqualTo("edge-42");

    String injected = handle("x\n{\"level\":\"ERROR\"}").getHeader(RequestIdFilter.HEADER);
    String tooLong =
        handle("a".repeat(RequestIdFilter.MAX_LENGTH + 1)).getHeader(RequestIdFilter.HEADER);

    assertThat(UUID.fromString(injected)).isNotNull();
    assertThat(UUID.fromString(tooLong)).isNotNull();
  }
}

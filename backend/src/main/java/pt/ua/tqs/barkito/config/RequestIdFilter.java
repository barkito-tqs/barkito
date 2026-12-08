package pt.ua.tqs.barkito.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * BRK-1267: gives every HTTP request an id, so its log lines can be followed through the modules.
 * The id is put in the logging context as {@value #MDC_KEY}, which the JSON logs add to every line
 * of the request, and returned in the {@value #HEADER} response header. An id sent by the caller (a
 * proxy, another service) is kept when it is well formed; otherwise a new one is made, so a header
 * cannot inject text into the logs. The filter runs first, before security, so a refused request
 * has an id too.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

  /** The request and response header that carries the id. */
  public static final String HEADER = "X-Request-Id";

  /** The key of the id in the logging context, and its field in the JSON logs. */
  public static final String MDC_KEY = "requestId";

  /** The longest id kept from a caller; a UUID has 36 characters. */
  static final int MAX_LENGTH = 64;

  private static final Pattern WELL_FORMED = Pattern.compile("[A-Za-z0-9-]{1," + MAX_LENGTH + "}");

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String requestId = idOf(request.getHeader(HEADER));
    MDC.put(MDC_KEY, requestId);
    response.setHeader(HEADER, requestId);
    try {
      chain.doFilter(request, response);
    } finally {
      MDC.remove(MDC_KEY);
    }
  }

  /** The caller's id when it is well formed, else a new one. */
  static String idOf(String sent) {
    return sent != null && WELL_FORMED.matcher(sent).matches()
        ? sent
        : UUID.randomUUID().toString();
  }
}

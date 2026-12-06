package pt.ua.tqs.barkito.accounts.adapter.security;

import java.time.DateTimeException;
import java.time.LocalDate;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import pt.ua.tqs.barkito.accounts.application.CustomerService;
import pt.ua.tqs.barkito.accounts.models.EndUserProfile;
import pt.ua.tqs.barkito.accounts.models.IncompleteProfileException;

/**
 * The only place that reads an end user's token. It turns the claims {@code sub}, {@code name},
 * {@code email} and {@code birthdate} into an {@link EndUserProfile} and makes sure the account
 * exists, so the account is born on the first authenticated request. Only end-user endpoints take
 * an {@code EndUserProfile}, and they are already limited to the END_USER role.
 */
@Component
class EndUserProfileResolver implements HandlerMethodArgumentResolver {

  private static final String NAME = "name";
  private static final String EMAIL = "email";
  private static final String BIRTHDATE = "birthdate";
  private static final String INVALID_BIRTHDATE =
      "The token has no valid birthdate claim (yyyy-MM-dd).";

  private final CustomerService customers;

  // Lazy: web slice tests of other modules scan this resolver and have no CustomerService.
  EndUserProfileResolver(@Lazy CustomerService customers) {
    this.customers = customers;
  }

  @Override
  public boolean supportsParameter(MethodParameter parameter) {
    return EndUserProfile.class.equals(parameter.getParameterType());
  }

  @Override
  public Object resolveArgument(
      MethodParameter parameter,
      ModelAndViewContainer mavContainer,
      NativeWebRequest webRequest,
      WebDataBinderFactory binderFactory) {
    Jwt token = (Jwt) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    EndUserProfile profile =
        new EndUserProfile(
            token.getSubject(), required(token, NAME), required(token, EMAIL), birthDate(token));
    customers.findOrRegister(profile);
    return profile;
  }

  private static String required(Jwt token, String claim) {
    String value = token.getClaimAsString(claim);
    if (value == null || value.isBlank()) {
      throw new IncompleteProfileException("The token has no " + claim + " claim.");
    }
    return value;
  }

  private static LocalDate birthDate(Jwt token) {
    String value = token.getClaimAsString(BIRTHDATE);
    try {
      if (value == null || value.isBlank()) {
        throw new IncompleteProfileException(INVALID_BIRTHDATE);
      }
      return LocalDate.parse(value);
    } catch (DateTimeException e) {
      throw new IncompleteProfileException(INVALID_BIRTHDATE);
    }
  }
}

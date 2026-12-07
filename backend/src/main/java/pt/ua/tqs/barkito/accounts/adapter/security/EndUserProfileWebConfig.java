package pt.ua.tqs.barkito.accounts.adapter.security;

import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Lets controllers take the end user's {@code EndUserProfile} as a method argument. */
@Configuration
class EndUserProfileWebConfig implements WebMvcConfigurer {

  private final EndUserProfileResolver resolver;

  EndUserProfileWebConfig(EndUserProfileResolver resolver) {
    this.resolver = resolver;
  }

  @Override
  public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
    resolvers.add(resolver);
  }
}

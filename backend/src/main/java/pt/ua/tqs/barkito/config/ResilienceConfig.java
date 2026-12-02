package pt.ua.tqs.barkito.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.resilience.annotation.EnableResilientMethods;

/** Switches on {@code @Retryable} (used for telemetry readings that collide with another write). */
@Configuration
@EnableResilientMethods
public class ResilienceConfig {}

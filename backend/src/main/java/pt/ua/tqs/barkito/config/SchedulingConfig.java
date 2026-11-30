package pt.ua.tqs.barkito.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on scheduled jobs, such as the expiry of reservations (BR8). */
@Configuration
@EnableScheduling
public class SchedulingConfig {}

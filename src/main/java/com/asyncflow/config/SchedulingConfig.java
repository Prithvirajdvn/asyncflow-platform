package com.asyncflow.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on @Scheduled methods (used to purge expired revoked tokens). */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}

package com.asyncflow.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** The application must refuse to start with a missing or weak signing secret. */
class JwtPropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class);

    @EnableConfigurationProperties(JwtProperties.class)
    static class Config { }

    @Test
    void validSettingsAreBound() {
        runner.withPropertyValues("app.jwt.secret=" + "x".repeat(32), "app.jwt.issuer=asyncflow",
                        "app.jwt.access-token-ttl=15m")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    JwtProperties properties = context.getBean(JwtProperties.class);
                    assertThat(properties.issuer()).isEqualTo("asyncflow");
                    assertThat(properties.accessTokenTtl()).isEqualTo(Duration.ofMinutes(15));
                });
    }

    @Test
    void aSecretShorterThan32CharactersStopsStartup() {
        runner.withPropertyValues("app.jwt.secret=too-short", "app.jwt.issuer=asyncflow", "app.jwt.access-token-ttl=15m")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasStackTraceContaining("app.jwt");
                });
    }

    @Test
    void aMissingSecretStopsStartup() {
        runner.withPropertyValues("app.jwt.issuer=asyncflow", "app.jwt.access-token-ttl=15m")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void theSecretIsNeverPrintedByToString() {
        JwtProperties properties = new JwtProperties("super-secret-value-0123456789abcdef", "asyncflow", Duration.ofMinutes(15));

        assertThat(properties.toString()).doesNotContain("super-secret-value").contains("***");
    }
}

package com.asyncflow.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.asyncflow.auth.entity.RevokedToken;
import com.asyncflow.auth.repository.RevokedTokenRepository;
import com.asyncflow.auth.service.RevokedTokenCleanup;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

@Import(RevokedTokenCleanup.class)
class RevokedTokenRepositoryTest extends RepositoryTestBase {

    @Autowired
    private RevokedTokenRepository revokedTokens;
    @Autowired
    private RevokedTokenCleanup cleanup;

    @Test
    void aRevokedTokenCanBeLookedUpByItsId() {
        em.persistAndFlush(new RevokedToken("token-1", Instant.now().plusSeconds(600)));

        assertThat(revokedTokens.existsById("token-1")).isTrue();
        assertThat(revokedTokens.existsById("never-revoked")).isFalse();
    }

    @Test
    void theCleanupJobDeletesOnlyTokensThatHaveExpiredAnyway() {
        em.persistAndFlush(new RevokedToken("expired", Instant.now().minusSeconds(3600)));
        em.persistAndFlush(new RevokedToken("still-valid", Instant.now().plusSeconds(3600)));

        cleanup.purgeExpired();
        em.clear();

        assertThat(revokedTokens.existsById("expired")).isFalse();
        assertThat(revokedTokens.existsById("still-valid")).isTrue();
    }
}

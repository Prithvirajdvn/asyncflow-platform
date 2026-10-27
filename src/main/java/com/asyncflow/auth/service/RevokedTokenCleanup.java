package com.asyncflow.auth.service;

import com.asyncflow.auth.repository.RevokedTokenRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Keeps the logout denylist small by deleting entries for tokens that have expired on their own. */
@Component
public class RevokedTokenCleanup {

    private static final Logger log = LoggerFactory.getLogger(RevokedTokenCleanup.class);

    private final RevokedTokenRepository revokedTokens;

    public RevokedTokenCleanup(RevokedTokenRepository revokedTokens) {
        this.revokedTokens = revokedTokens;
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1H")
    public void purgeExpired() {
        int deleted = revokedTokens.deleteExpired(Instant.now());
        if (deleted > 0) {
            log.info("Purged {} expired revoked tokens", deleted);
        }
    }
}

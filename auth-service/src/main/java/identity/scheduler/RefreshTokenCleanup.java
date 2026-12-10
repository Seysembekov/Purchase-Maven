package identity.scheduler;

import identity.persistence.RefreshTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Component
public class RefreshTokenCleanup {
    private static final Logger log = LoggerFactory.getLogger(RefreshTokenCleanup.class);
    private final RefreshTokenRepository repository;

    public RefreshTokenCleanup(RefreshTokenRepository repository) {
        this.repository = repository;
    }

    @Scheduled(cron = "${app.auth.cleanup-cron:0 15 3 * * *}", zone = "UTC")
    @Transactional
    public void removeExpiredAndRevokedTokens() {
        int deleted = repository.deleteRevokedOrExpired(OffsetDateTime.now(ZoneOffset.UTC));
        if (deleted > 0) {
            log.info("Removed {} expired or revoked refresh-token records", deleted);
        }
    }
}

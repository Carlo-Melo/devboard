package com.devboard.scheduler;

import com.devboard.service.github.GithubHookCleanupService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "app.github.cleanup-enabled", havingValue = "true", matchIfMissing = true)
public class GithubHookCleanupScheduler {
    private final JdbcTemplate jdbc;
    private final GithubHookCleanupService cleanup;
    @Scheduled(fixedDelay = 60000)
    public void retry() {
        for (Long id : jdbc.queryForList("SELECT id FROM github_hook_cleanups WHERE status='PENDING' AND created_at + (attempts * attempts * interval '1 minute') <= now() ORDER BY id LIMIT 100", Long.class)) {
            try { cleanup.process(id); }
            catch (Exception ex) { log.warn("Falha ao processar limpeza de webhook: id={}", id); }
        }
    }
}

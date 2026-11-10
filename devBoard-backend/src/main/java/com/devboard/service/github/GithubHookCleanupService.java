package com.devboard.service.github;

import com.devboard.entity.Board;
import com.devboard.event.GithubHookCleanupEvent;
import com.devboard.exception.ExternalServiceException;
import com.devboard.exception.RateLimitExceededException;
import com.devboard.util.CryptoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class GithubHookCleanupService {
    private final JdbcTemplate jdbc;
    private final CryptoService crypto;
    private final GithubRepositoryClient client;
    private final ApplicationEventPublisher events;
    @Value("${github.webhook-url:http://localhost:8080/webhook/github}") private String webhookUrl;
    @Value("${github.webhook-auto-register:true}") private boolean webhookAutoRegister = true;

    /** Called while the affected board is locked by the disconnect transaction. */
    public void queue(Board board, String token) {
        // The CLI owns its temporary hook. Still clean up previously registered application hooks.
        if (!webhookAutoRegister && board.getGithubHookId() == null) return;
        Long id = jdbc.queryForObject("INSERT INTO github_hook_cleanups(board_id,repository_id,hook_id,encrypted_token,status) VALUES (?,?,?,?,?) RETURNING id",
                Long.class, board.getId(), board.getGithubRepoId(), board.getGithubHookId(),
                token == null ? null : crypto.encrypt(token), token == null ? "FAILED" : "PENDING");
        if (token != null) events.publishEvent(new GithubHookCleanupEvent(id));
    }

    @Transactional
    public void process(long id) {
        var rows = jdbc.queryForList("SELECT * FROM github_hook_cleanups WHERE id=? FOR UPDATE", id);
        if (rows.isEmpty() || !"PENDING".equals(rows.get(0).get("status"))) return;
        var row = rows.get(0);
        long repoId = ((Number) row.get("repository_id")).longValue();
        jdbc.queryForList("SELECT pg_advisory_xact_lock(?)", repoId);
        Boolean active = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM boards b JOIN projects p ON p.id=b.project_id WHERE b.github_repo_id=? AND b.archived=false AND p.archived=false AND b.github_reauth_required=false)", Boolean.class, repoId);
        if (Boolean.TRUE.equals(active)) {
            jdbc.update("UPDATE github_hook_cleanups SET status='SKIPPED', encrypted_token=NULL WHERE id=?", id);
            return;
        }
        try {
            Long hookId = row.get("hook_id") == null ? null : ((Number) row.get("hook_id")).longValue();
            client.removeHook(crypto.decrypt((String) row.get("encrypted_token")), repoId, hookId, webhookUrl);
            jdbc.update("UPDATE github_hook_cleanups SET status='DONE', encrypted_token=NULL WHERE id=?", id);
        } catch (ExternalServiceException | RateLimitExceededException ex) {
            jdbc.update("UPDATE github_hook_cleanups SET attempts=attempts+1, status=CASE WHEN attempts+1>=3 THEN 'FAILED' ELSE 'PENDING' END, encrypted_token=CASE WHEN attempts+1>=3 THEN NULL ELSE encrypted_token END WHERE id=?", id);
            log.warn("Falha ao remover webhook GitHub: limpeza={}, tipo={}", id, ex.getClass().getSimpleName());
        } catch (Exception ex) {
            jdbc.update("UPDATE github_hook_cleanups SET attempts=attempts+1, status='FAILED', encrypted_token=NULL WHERE id=?", id);
            log.warn("Falha definitiva ao remover webhook GitHub: limpeza={}, tipo={}", id, ex.getClass().getSimpleName());
        }
    }
}

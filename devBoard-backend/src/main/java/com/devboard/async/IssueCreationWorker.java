package com.devboard.async;

import com.devboard.entity.enums.IssueCreationStatus;
import com.devboard.event.IssueCreationEvent;
import com.devboard.repository.GithubIssueCreationRepository;
import com.devboard.service.github.GithubRepositoryClient;
import com.devboard.service.github.IssueCreationService;
import com.devboard.exception.*;
import org.springframework.security.access.AccessDeniedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import java.time.LocalDateTime;

@Component @RequiredArgsConstructor @Slf4j
public class IssueCreationWorker {
    private final IssueCreationService service;
    private final GithubIssueCreationRepository operations;
    private final GithubRepositoryClient client;

    @Async("githubExecutor") @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onScheduled(IssueCreationEvent event) { run(event.id()); }

    @Async("githubExecutor") @Scheduled(fixedDelayString = "${github.issue-creation.poll-ms:60000}")
    public void recover() {
        try {
            operations.findReady(LocalDateTime.now(), org.springframework.data.domain.PageRequest.of(0, 100)).forEach(this::run);
            operations.findTop100ByStatusOrderByUpdatedAtAsc(IssueCreationStatus.IN_PROGRESS).stream()
                    .filter(op -> op.getUpdatedAt().isBefore(LocalDateTime.now().minusMinutes(10)))
                    .forEach(op -> service.uncertain(op.getId()));
            operations.findTop100ByStatusOrderByUpdatedAtAsc(IssueCreationStatus.RECONCILIATION_REQUIRED).forEach(op -> search(op.getId()));
        } catch (Exception e) { log.error("Falha ao recuperar operações de issue: tipo={}", e.getClass().getSimpleName()); }
    }

    private void search(Long id) {
        try {
            var request = service.search(id);
            if (request == null) return;
            String marker = "<!-- devboard-issue:" + request.marker() + " -->";
            var matches = client.issues(request.token(), request.repositoryId()).stream()
                    .filter(issue -> issue.path("body").asText("").contains(marker))
                    .toList();
            if (matches.size() == 1) service.reconcileSearch(id, matches.get(0));
        } catch (Exception e) { log.warn("Conciliação de issue indisponível: operação={}", id); }
        finally {
            try { service.finishSearch(id); }
            catch (Exception e) { log.warn("Falha ao registrar tentativa de conciliação: operação={}", id); }
        }
    }

    private void run(Long id) {
        try {
            var request = service.claim(id);
            if (request == null) return;
            com.fasterxml.jackson.databind.JsonNode issue;
            try {
                issue = client.createIssue(request.token(), request.repositoryId(), request.title(), request.body());
            } catch (RateLimitExceededException e) {
                service.rateLimited(id, e.getRetryAfterSeconds());
                log.warn("Limite GitHub atingido para criação de issue: operação={}", id);
                return;
            } catch (GithubAuthenticationException e) {
                service.authenticationFailed(id);
                log.warn("GitHub requer reconexão para criação de issue: operação={}", id);
                return;
            } catch (AccessDeniedException | InvalidRequestException | ConflictException e) {
                service.failed(id);
                log.warn("GitHub recusou a criação de issue: operação={}", id);
                return;
            } catch (Exception e) {
                service.uncertain(id);
                log.warn("Criação de issue requer conciliação: operação={}", id);
                return;
            }
            try { service.complete(id, issue); }
            catch (Exception e) {
                service.uncertain(id);
                log.warn("Vínculo de issue requer conciliação: operação={}", id);
            }
        } catch (Exception e) {
            // A operação continua pendente ou em andamento e será recuperada pelo agendador.
            log.error("Falha ao processar criação de issue: operação={}, tipo={}", id, e.getClass().getSimpleName());
        }
    }
}
